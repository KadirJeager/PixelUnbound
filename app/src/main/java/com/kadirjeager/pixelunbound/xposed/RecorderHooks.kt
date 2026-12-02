package com.kadirjeager.pixelunbound.xposed

import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_RECORDER
import com.kadirjeager.pixelunbound.recorder.RecorderFlags
import com.kadirjeager.pixelunbound.recorder.RecorderSummaryMap
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.RECORDER_CLEAR_VOICE
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.RECORDER_SPEAKER_LABELS
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.RECORDER_SUMMARIZATION
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.RECORDER_TRANSCRIPTION
import com.kadirjeager.pixelunbound.utils.DexKitSession
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_getBoolean
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Member
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.Locale

/**
 * Xposed hooks for Google Pixel Recorder (`com.google.android.apps.recorder`).
 *
 * All hooks are installed directly during `handleLoadPackage` (rather than waiting for
 * `Application.onCreate`) because Recorder's Dagger components eagerly initialize and cache
 * Stable Phenotype flags and summarization language maps inside `Application.onCreate`.
 *
 * When all four `persist.pu.recorder.*` properties are disabled, [hook] returns immediately
 * with zero DexKit overhead.
 */
object RecorderHooks : XposedHooks {

    override val tag = "RecorderHooks"

    private const val SUMMARIZATION_DISABLED_LOG =
        "Feature unavailable: summarization is disabled by experiment flag"
    private const val SUMMARIZATION_MANAGER_ANCHOR =
        "com/google/android/apps/recorder/summarization/modelmanager/SummarizationModelManagerImpl"
    private const val SPEAKER_LABELS_DATA_MANAGER_ANCHOR =
        "com/google/android/apps/recorder/diarization/speakerlabels/data/SpeakerLabelsDataManager"
    private const val DIARIZATION_PREF_ANCHOR = "diarization_enabled:"

    private val logged = Collections.synchronizedSet(HashSet<String>())

    override fun hook(loadPackageParam: LoadPackageParam) {
        if (loadPackageParam.packageName != PACKAGE_NAME_RECORDER) return

        val config = RecorderFlags.FeatureConfig(
            transcription = SystemProperties_getBoolean(RECORDER_TRANSCRIPTION, false),
            summarization = SystemProperties_getBoolean(RECORDER_SUMMARIZATION, false),
            speakerLabels = SystemProperties_getBoolean(RECORDER_SPEAKER_LABELS, false),
            clearVoice = SystemProperties_getBoolean(RECORDER_CLEAR_VOICE, false)
        )
        if (!config.anyEnabled) return

        val sourceDir = loadPackageParam.appInfo?.sourceDir ?: run {
            log("Missing appInfo.sourceDir for $PACKAGE_NAME_RECORDER")
            return
        }
        val classLoader = loadPackageParam.classLoader ?: run {
            log("Missing classLoader for $PACKAGE_NAME_RECORDER")
            return
        }

        try {
            DexKitSession.withDexKit(sourceDir) { dexKit ->
                try {
                    StablePhenotypeFlagHooks.install(
                        dexKit = dexKit,
                        classLoader = classLoader,
                        mendelPackage = RecorderFlags.PACKAGE,
                        config = config,
                        owner = this
                    )
                } catch (error: Throwable) {
                    log("Stable Phenotype hooks unavailable: $error")
                }

                if (config.summarization && RecorderSummaryMap.targetLanguage(Locale.getDefault()) != null) {
                    try {
                        hookSummarizationModelManager(dexKit, classLoader)
                    } catch (error: Throwable) {
                        log("SummarizationModelManagerImpl hook unavailable: $error")
                    }
                }

                if (config.speakerLabels) {
                    try {
                        hookSpeakerLabelsDataManager(dexKit, classLoader)
                    } catch (error: Throwable) {
                        log("SpeakerLabelsDataManager hook unavailable: $error")
                    }
                }
            }
        } catch (error: Throwable) {
            log("Recorder hooks initialization failed: $error")
        }
    }

    /**
     * Enriches `SummarizationModelManagerImpl`'s hardcoded `Map<String, Integer>` feature ID map
     * (`{"en": 202, "ja": 215, "de": 250, "fr": 251}`) right after construction so the device's
     * language maps to the English AICore summarization feature ID (`202` or `102`).
     */
    private fun hookSummarizationModelManager(dexKit: DexKitBridge, classLoader: ClassLoader) {
        val managerClass = dexKit.findMethod {
            matcher { usingStrings(SUMMARIZATION_DISABLED_LOG) }
        }.mapNotNull { runCatching { it.getMethodInstance(classLoader).declaringClass }.getOrNull() }
            .distinct()
            .singleOrNull()
            ?: dexKit.findClass {
                matcher { usingStrings(SUMMARIZATION_MANAGER_ANCHOR) }
            }.mapNotNull { runCatching { it.getInstance(classLoader) }.getOrNull() }
                .distinct()
                .singleOrNull()
            ?: error("SummarizationModelManagerImpl not found")

        val constructors = managerClass.declaredConstructors
        check(constructors.isNotEmpty()) { "No constructors on ${managerClass.name}" }

        val hook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val instance = param.thisObject ?: return
                val locale = Locale.getDefault()
                val targetLang = RecorderSummaryMap.targetLanguage(locale) ?: return

                managerClass.declaredFields
                    .filter { !Modifier.isStatic(it.modifiers) && Map::class.java.isAssignableFrom(it.type) }
                    .forEach { field ->
                        try {
                            field.isAccessible = true
                            val current = field.get(instance) as? Map<*, *> ?: return@forEach
                            if (current[RecorderSummaryMap.ENGLISH] !is Int) return@forEach
                            val enriched = RecorderSummaryMap.enrich(
                                map = current,
                                targetLanguage = targetLang,
                                classLoader = classLoader,
                                expectedType = field.type
                            ) ?: return@forEach
                            field.set(instance, enriched)
                            logOnce(
                                "Added '$targetLang' -> ${current[RecorderSummaryMap.ENGLISH]} to ${managerClass.name}.${field.name}"
                            )
                        } catch (error: Throwable) {
                            logOnce("Failed to enrich summary map on ${managerClass.name}.${field.name}: $error")
                        }
                    }
            }
        }

        constructors.forEach { ctor -> XposedBridge.hookMethod(ctor, hook) }
        log("Hooked ${constructors.size} constructor(s) on ${managerClass.name}")
    }

    /**
     * Hooks `SpeakerLabelsDataManager`'s `static boolean (Locale)` banner eligibility check
     * (`Locale.US.equals(locale)`) so the device's current [Locale] is also accepted.
     *
     * Callers are deoptimized because the helper is small enough for ART to inline.
     */
    private fun hookSpeakerLabelsDataManager(dexKit: DexKitBridge, classLoader: ClassLoader) {
        val managerClasses = dexKit.findClass {
            matcher { usingStrings(SPEAKER_LABELS_DATA_MANAGER_ANCHOR, DIARIZATION_PREF_ANCHOR) }
        }.ifEmpty {
            dexKit.findClass {
                matcher { usingStrings(SPEAKER_LABELS_DATA_MANAGER_ANCHOR) }
            }
        }
        check(managerClasses.isNotEmpty()) { "SpeakerLabelsDataManager not found" }

        val candidates = managerClasses.flatMap { classData ->
            classData.findMethod {
                matcher {
                    modifiers(Modifier.STATIC)
                    returnType(Boolean::class.javaPrimitiveType!!.name)
                    paramTypes(Locale::class.java.name)
                }
            }
        }.distinctBy { it.descriptor }

        val methodEntries = candidates.mapNotNull { methodData ->
            val method = runCatching { methodData.getMethodInstance(classLoader) }.getOrNull()
                ?.takeIf { !it.isBridge && !it.isSynthetic }
                ?: return@mapNotNull null
            methodData to method
        }
        check(methodEntries.isNotEmpty()) { "No static boolean(Locale) method found on SpeakerLabelsDataManager" }

        val hook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable() || param.result == true) return
                val locale = param.args.firstOrNull() as? Locale ?: return
                val phoneLocale = Locale.getDefault()
                if (matchesPhoneLocale(locale, phoneLocale)) {
                    param.result = true
                    logOnce("Allowed speaker labels banner locale ${locale.toLanguageTag()} (phone=${phoneLocale.toLanguageTag()})")
                }
            }
        }

        methodEntries.forEach { (methodData, method) ->
            XposedBridge.hookMethod(method, hook)
            methodData.callers.forEach { callerData ->
                val member: Member? = if (callerData.isConstructor) {
                    runCatching { callerData.getConstructorInstance(classLoader) }.getOrNull()
                } else {
                    runCatching { callerData.getMethodInstance(classLoader) }.getOrNull()
                }
                member?.let(::deoptimize)
            }
        }
        log("Hooked ${methodEntries.size} SpeakerLabelsDataManager locale check(s)")
    }

    private fun matchesPhoneLocale(candidate: Locale, phone: Locale): Boolean {
        if (candidate == phone) return true
        val candidateLang = candidate.language
        val phoneLang = phone.language
        if (candidateLang.isBlank() || !candidateLang.equals(phoneLang, ignoreCase = true)) return false
        return candidate.country.isEmpty() ||
            phone.country.isEmpty() ||
            candidate.country.equals(phone.country, ignoreCase = true)
    }

    private fun logOnce(message: String) {
        if (logged.add(message)) log(message)
    }

}
