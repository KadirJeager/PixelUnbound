package com.kadirjeager.pixelunbound.xposed

import android.content.res.Resources
import com.kadirjeager.pixelunbound.aicore.RecorderSummaryFeature
import com.kadirjeager.pixelunbound.callnotes.SmartNotesFeature
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AICORE_CALL_NOTES_LANGUAGE
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AICORE_RECORDER_SUMMARY_LANGUAGE
import com.kadirjeager.pixelunbound.utils.DexKitSession.withDexKit
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_getBoolean
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.Locale

/**
 *  Unified AICore hook entry point rewriting `FeatureExperiment` protobuf definitions as AICore
 *  parses them from model file groups:
 *  - Feature `208` ([SmartNotesFeature]) when [AICORE_CALL_NOTES_LANGUAGE] is enabled.
 *  - Features `102` and `202` ([RecorderSummaryFeature]) when [AICORE_RECORDER_SUMMARY_LANGUAGE]
 *    is enabled.
 *
 *  Uses a single [withDexKit] session to hook `GeneratedMessageLite.parseFrom(T, ByteString,
 *  ExtensionRegistryLite)` anchored by AICore's parse failure log string. Unrelated features are
 *  never touched.
 */
object AiCoreFeatureHooks : XposedHooks {

    override val tag = "AiCoreHooks"

    private const val PARSE_FAILED_LOG =
        "Failed to parse FeatureExperiment proto from Any value for file group %s"

    private val loggedTargets = Collections.synchronizedSet(HashSet<String>())

    override fun hook(loadPackageParam: LoadPackageParam) {
        val callNotes = SystemProperties_getBoolean(AICORE_CALL_NOTES_LANGUAGE, false)
        val recorderSummary = SystemProperties_getBoolean(AICORE_RECORDER_SUMMARY_LANGUAGE, false)
        if (!callNotes && !recorderSummary) return
        try {
            install(loadPackageParam, callNotes, recorderSummary)
        } catch (error: Throwable) {
            log("AICore feature hooks unavailable: $error")
        }
    }

    private fun install(
        loadPackageParam: LoadPackageParam,
        callNotes: Boolean,
        recorderSummary: Boolean
    ) {
        val classLoader = loadPackageParam.classLoader
        val (parse, messageTypes) = withDexKit(loadPackageParam.appInfo.sourceDir) { dexKit ->
            val caller = dexKit.findMethod { matcher { usingStrings(PARSE_FAILED_LOG) } }
                .single()
            // GeneratedMessageLite.parseFrom(T defaultInstance, ByteString, ExtensionRegistryLite): T
            val parseMethod = caller.invokes.filter { it.isMethod }
                .mapNotNull { runCatching { it.getMethodInstance(classLoader) }.getOrNull() }
                .filter { Modifier.isStatic(it.modifiers) }
                .single {
                    it.parameterCount == 3 && it.returnType == it.parameterTypes[0] &&
                        it.parameterTypes[1] != ByteArray::class.java && !it.parameterTypes[1].isPrimitive
                }
            // The message types whose default instance the caller reads (FeatureExperiment among them).
            val types = caller.usingFields
                .map { it.field }
                .filter { it.declaredClassName == it.typeName }
                .mapNotNull { runCatching { it.getFieldInstance(classLoader).type }.getOrNull() }
                .filter { parseMethod.parameterTypes[0].isAssignableFrom(it) }
                .toSet()
            check(types.isNotEmpty()) { "No message type read by ${caller.name}" }
            parseMethod to types
        }
        val byteString = parse.parameterTypes[1]
        val toBytes = toByteArray(byteString)
        val fromBytes = copyFrom(byteString)
        val locale = Resources.getSystem().configuration.locales.get(0) ?: Locale.getDefault()
        val smartNotesTemplate = if (callNotes) {
            SmartNotesFeature.template(
                SmartNotesFeature.LanguageHints.forLocale(locale) { path ->
                    AiCoreFeatureHooks::class.java.classLoader?.getResourceAsStream("assets/$path")
                }
            )
        } else {
            null
        }
        val recorderLanguageName = if (recorderSummary) {
            RecorderSummaryFeature.languageName(locale)
        } else {
            null
        }
        XposedBridge.hookMethod(parse, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val message = param.args[0] ?: return
                val data = param.args[1] ?: return
                if (message.javaClass !in messageTypes) return
                try {
                    val bytes = toBytes.invoke(data) as ByteArray
                    var rewritten: ByteArray? = null
                    var targetLabel: String? = null
                    if (smartNotesTemplate != null) {
                        val updated = SmartNotesFeature.rewrite(bytes, smartNotesTemplate)
                        if (updated != null) {
                            rewritten = updated
                            targetLabel = "Call Notes (feature ${SmartNotesFeature.FEATURE_ID})"
                        }
                    }
                    if (rewritten == null && recorderSummary) {
                        val updated = RecorderSummaryFeature.rewrite(bytes, recorderLanguageName)
                        if (updated != null) {
                            rewritten = updated
                            targetLabel = "Recorder summary (features 102/202)"
                        }
                    }
                    val finalBytes = rewritten ?: return
                    param.args[1] = fromBytes.invoke(null, finalBytes)
                    if (targetLabel != null && loggedTargets.add(targetLabel)) {
                        log("AICore rewrote $targetLabel for ${locale.toLanguageTag()}")
                    }
                } catch (error: Throwable) {
                    log("AICore FeatureExperiment definition left as it is: $error")
                }
            }
        })
        log(
            "AICore feature hook installed on ${parse.declaringClass.name}.${parse.name} " +
                "(callNotes=$callNotes, recorderSummary=$recorderSummary)"
        )
    }

    /** ByteString.toByteArray(): the one byte[]-returning instance method without parameters. */
    private fun toByteArray(type: Class<*>): Method = generateSequence(type) { it.superclass }
        .takeWhile { it != Any::class.java }
        .flatMap { it.declaredMethods.asSequence() }
        .filter {
            !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) &&
                it.parameterCount == 0 && it.returnType == ByteArray::class.java
        }
        .toList()
        .distinctBy { it.name }
        .single()
        .apply { isAccessible = true }

    /** ByteString.copyFrom(byte[]): the one public static byte[] to ByteString method. */
    private fun copyFrom(type: Class<*>): Method = type.declaredMethods.single {
        Modifier.isStatic(it.modifiers) && Modifier.isPublic(it.modifiers) &&
            it.parameterTypes.contentEquals(arrayOf(ByteArray::class.java)) &&
            type.isAssignableFrom(it.returnType)
    }.apply { isAccessible = true }

}
