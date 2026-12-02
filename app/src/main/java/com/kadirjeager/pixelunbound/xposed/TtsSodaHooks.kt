package com.kadirjeager.pixelunbound.xposed

import android.system.Os
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_TTS
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.DEBUG_PROPERTY_NAME
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.RECORDER_SPEAKER_LABELS
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.RECORDER_TRANSCRIPTION
import com.kadirjeager.pixelunbound.utils.DexKitSession
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_getBoolean
import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Xposed hooks for Google Speech Services (`com.google.android.tts`).
 *
 * Google Pixel Recorder (`com.google.android.apps.recorder`) queries `com.google.android.tts`
 * for installed/supported SODA language packs matching application domain `10` (Recorder).
 * Google's `tr-TR` (and other non-flagship) SODA packs omit domain `10` from their
 * `LanguagePackDescriptor.applicationDomains` and `featuresForDomains` fields even though the
 * SODA pack itself transcribes the language on-device.
 *
 * Hooking `LanguagePackDescriptor` inside `com.google.android.tts` (which has no
 * `libpairipcore.so`) exposes the device's system language to Recorder without injecting
 * Xposed into `com.google.android.apps.recorder`.
 */
object TtsSodaHooks : XposedHooks {

    override val tag = "TtsSodaHooks"

    private const val DESCRIPTOR_ANCHOR = "LanguagePackDescriptor{locale="
    private const val GROUP_NAME_ANCHOR = "langpack-domain_"
    private const val SODA_CLASS = "com.google.android.libraries.assistant.soda.Soda"
    private const val SODA_FIELD_RECOGNITION_CONFIG = 3
    private const val RECOG_FIELD_LP_DIR = 13
    private const val RECOG_FIELD_LANG_ID_CONFIG = 19
    private const val RECOG_FIELD_DIARIZATION_CONFIG = 22
    private const val RECOG_FIELD_MULTILANG_CONFIG = 27
    private const val META_FIELD_LOCALE = 1
    private const val META_FIELD_CAPABILITIES = 16
    private const val SHADOW_LP_DIR_NAME = "pixelunbound_diar_lp"
    private val DIARIZATION_CONFIG_FILES = arrayOf(
        "ONDEVICE_SPEAKER_DIARIZATION.config",
        "ONDEVICE_SPEAKER_TURN_DETECTION.config"
    )
    private val DIARIZATION_ACOUSTIC_FILES = arrayOf(
        "SODA_DICTATION_EP_UNIFIED_FRONTEND.endpointer_portable_lstm_model",
        "SODA_DICTATION_EP_UNIFIED_FRONTEND.endpointer_portable_lstm_mean_stddev"
    )
    private val DIARIZATION_METADATA_CAPABILITIES = longArrayOf(30L, 32L)
    private const val DOMAIN_DEFAULT = 1
    private const val DOMAIN_RECORDER = 10
    private const val MIN_TPU_OFFLOAD_VERSION = 7000
    /** Feature enum wire numbers present on en-US for SPEAKER_LABEL / SCD diarization. */
    private val SPEAKER_LABEL_FEATURE_IDS = intArrayOf(1, 7, 11, 12)

    private val loggedOnce = AtomicBoolean(false)
    private val loggedGroupRewrite = AtomicBoolean(false)
    /** Maps `"<languageTag>_<promotedVersion>"` (e.g. `"tr-TR_7059"`) back to the real MDD version (`3059`). */
    private val promotedToRealVersion = ConcurrentHashMap<String, Int>()

    override fun hook(loadPackageParam: LoadPackageParam) {
        if (loadPackageParam.packageName != PACKAGE_NAME_TTS) return
        val transcriptionEnabled = SystemProperties_getBoolean(RECORDER_TRANSCRIPTION, false)
        val speakerLabelsEnabled = SystemProperties_getBoolean(RECORDER_SPEAKER_LABELS, false)
        if (!transcriptionEnabled && !speakerLabelsEnabled) return

        val sourceDir = loadPackageParam.appInfo?.sourceDir ?: return
        val classLoader = loadPackageParam.classLoader ?: return

        try {
            var descriptorClass: Class<*>? = null
            var groupNameMethods: List<java.lang.reflect.Method> = emptyList()
            DexKitSession.withDexKit(sourceDir) { dexKit ->
                descriptorClass = dexKit.findClass {
                    matcher { usingStrings(DESCRIPTOR_ANCHOR) }
                }.mapNotNull { runCatching { it.getInstance(classLoader) }.getOrNull() }
                    .firstOrNull()

                groupNameMethods = dexKit.findMethod {
                    matcher { usingStrings(GROUP_NAME_ANCHOR) }
                }.mapNotNull { runCatching { it.getMethodInstance(classLoader) }.getOrNull() }
                    .filter { it.returnType == String::class.java }
                    .distinct()
            }
            val targetDescriptor = descriptorClass ?: run {
                log("LanguagePackDescriptor class not found")
                return
            }

            val fields = allInstanceFields(targetDescriptor)
            val localeField = fields.firstOrNull { it.type == Locale::class.java }
            val versionField = fields.firstOrNull { it.type == Int::class.javaPrimitiveType }
            val setField = fields.firstOrNull { Set::class.java.isAssignableFrom(it.type) }
            val mapField = fields.firstOrNull { Map::class.java.isAssignableFrom(it.type) }

            if (localeField == null || setField == null) {
                log("LanguagePackDescriptor fields not resolved (locale=$localeField, set=$setField)")
                return
            }

            localeField.isAccessible = true
            versionField?.isAccessible = true
            setField.isAccessible = true
            mapField?.isAccessible = true

            val hooks = XposedBridge.hookAllConstructors(
                targetDescriptor,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val instance = param.thisObject ?: return
                        val locale = localeField.get(instance) as? Locale ?: return
                        val systemLang = Locale.getDefault().language
                        if (systemLang.isBlank() || !locale.language.equals(systemLang, ignoreCase = true)) {
                            return
                        }

                        val domains = setField.get(instance) as? Set<*> ?: return
                        if (domains.isEmpty()) return

                        val sample = domains.firstOrNull() ?: return
                        val domain10: Any = resolveDomainValue(sample, DOMAIN_RECORDER) ?: return
                        val domain1: Any? = resolveDomainValue(sample, DOMAIN_DEFAULT)
                        if (domain10 in domains) return

                        val updatedDomains = LinkedHashSet<Any?>(domains).apply { add(domain10) }
                        setField.set(instance, wrapLike(setField.type, updatedDomains))

                        if (mapField != null) {
                            val featureMap = mapField.get(instance) as? Map<*, *>
                            val baseFeatures = (domain1?.let { featureMap?.get(it) })
                                ?: featureMap?.values?.firstOrNull()
                            if (featureMap != null && baseFeatures != null) {
                                val enrichedFeatures = if (speakerLabelsEnabled && baseFeatures is Collection<*>) {
                                    enrichFeatureCollection(baseFeatures)
                                } else {
                                    baseFeatures
                                }
                                val updatedMap = LinkedHashMap<Any?, Any?>()
                                for ((k, v) in featureMap) {
                                    updatedMap[k] = if (speakerLabelsEnabled && v is Collection<*>) {
                                        enrichFeatureCollection(v)
                                    } else {
                                        v
                                    }
                                }
                                updatedMap[domain10] = enrichedFeatures
                                mapField.set(instance, wrapMapLike(mapField.type, updatedMap))
                            }
                        }

                        if (versionField != null) {
                            val currentVersion = versionField.getInt(instance)
                            if (currentVersion in 3000 until MIN_TPU_OFFLOAD_VERSION) {
                                val promoted = MIN_TPU_OFFLOAD_VERSION + (currentVersion % 1000)
                                versionField.setInt(instance, promoted)
                                val tag = locale.toLanguageTag()
                                promotedToRealVersion["${tag}_$promoted"] = currentVersion
                                promotedToRealVersion["${locale}_$promoted"] = currentVersion
                            }
                        }

                        if (loggedOnce.compareAndSet(false, true)) {
                            val finalVer = versionField?.getInt(instance)
                            log("Added Recorder domain ($domain10) to SODA LanguagePackDescriptor for $locale (version=$finalVer)")
                        }
                    }
                }
            )
            log("Hooked ${hooks.size} constructor(s) on ${targetDescriptor.name}")

            if (groupNameMethods.isNotEmpty()) {
                groupNameMethods.forEach { method ->
                    XposedBridge.hookMethod(method, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val result = param.result as? String ?: return
                            if (!result.startsWith(GROUP_NAME_ANCHOR)) return
                            for ((promotedKey, realVersion) in promotedToRealVersion) {
                                val targetToken = "_${promotedKey}_"
                                if (result.contains(targetToken)) {
                                    val localePart = promotedKey.substringBeforeLast('_')
                                    val rewritten = result.replace(targetToken, "_${localePart}_${realVersion}_")
                                    param.result = rewritten
                                    if (loggedGroupRewrite.compareAndSet(false, true)) {
                                        log("Mapped MDD group name $result -> $rewritten")
                                    }
                                    return
                                }
                            }
                        }
                    })
                }
                log("Hooked ${groupNameMethods.size} MDD group-name builder(s)")
            }

            if (speakerLabelsEnabled) {
                hookSodaDiarizationConfig(classLoader, loadPackageParam.appInfo?.dataDir)
            }
        } catch (error: Throwable) {
            log("TTS SODA hooks unavailable: $error")
        }
    }

    /**
     * SODA's native diarization engine has two `en-US`-only gates:
     * 1. `diarization_processor` shuts down whenever `lang_id_processor` detects a non-`en-US`
     *    locale ("Shutting down diarization due to multilang detection of a non-en-US locale.").
     * 2. `diarization_utils` (`AddSpeakerLabelsToEvents`) drops all `RecognitionEvent`s whose
     *    `language_tag` (populated from `<lp_dir>/metadata` field 1) is non-empty and not `en-us`.
     *
     * Additionally, non-`en-US` language packs omit the language-independent (`und-ondevice`)
     * speaker diarization assets (`diarization/`, `voice_match/`, `ONDEVICE_SPEAKER_*.config`,
     * and the unified-frontend endpointer LSTM files).
     *
     * Without modifying MDD's managed language-pack directory on disk, we assemble a lightweight
     * symlinked shadow LP directory in `com.google.android.tts`'s `no_backup` storage that
     * combines the system-language ASR pack with the language-independent diarization assets
     * symlinked from the installed `en-US` pack, writes a shadow `metadata` with locale `en-US`,
     * strips `lang_id_config`/`multilang_config`, and redirects SODA's `lp_dir` to the shadow dir.
     */
    private fun hookSodaDiarizationConfig(classLoader: ClassLoader, dataDir: String?) {
        val debug = SystemProperties_getBoolean(DEBUG_PROPERTY_NAME, false)
        try {
            XposedHelpers.findAndHookMethod(
                SODA_CLASS,
                classLoader,
                "nativeInit",
                Long::class.javaPrimitiveType,
                ByteArray::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val raw = param.args[1] as? ByteArray ?: return
                        if (debug) {
                            logSodaConfigSummary("before", raw)
                        }
                        val rewritten = prepareDiarizationConfig(
                            configBytes = raw,
                            locale = Locale.getDefault(),
                            shadowLpProvider = { lpDir ->
                                if (dataDir.isNullOrBlank()) null
                                else ensureShadowDiarizationLp(
                                    sourceLpDir = File(lpDir),
                                    shadowRoot = File(dataDir, "no_backup/$SHADOW_LP_DIR_NAME")
                                )?.absolutePath
                            }
                        ) ?: return
                        param.args[1] = rewritten
                        if (debug) {
                            logSodaConfigSummary("after", rewritten)
                        }
                        log("Prepared SODA shadow diarization config for ${Locale.getDefault().toLanguageTag()}")
                    }
                }
            )
            log("Hooked Soda.nativeInit for diarization shadow LP and multilang guard")
        } catch (error: Throwable) {
            log("Unable to hook Soda.nativeInit: $error")
        }
    }

    private fun logSodaConfigSummary(phase: String, configBytes: ByteArray) {
        val top = ProtoWire.parseOrNull(configBytes) ?: return
        val rec = top.firstOrNull { it.number == SODA_FIELD_RECOGNITION_CONFIG && it.wireType == ProtoWire.LENGTH_DELIMITED }
            ?.let { ProtoWire.parseOrNull(it.bytes) } ?: return
        val lpDir = rec.firstOrNull { it.number == RECOG_FIELD_LP_DIR }?.let { String(it.bytes, Charsets.UTF_8) }
        val diar = rec.firstOrNull { it.number == RECOG_FIELD_DIARIZATION_CONFIG }?.let { f ->
            ProtoWire.parseOrNull(f.bytes)?.joinToString(",") { "${it.number}:${it.wireType}=${it.value}" }
        }
        val fields = rec.joinToString(",") { "${it.number}:${it.wireType}" }
        log("Soda.nativeInit[$phase] lp=$lpDir diar=[$diar] recFields=[$fields]")
    }

    internal fun prepareDiarizationConfig(
        configBytes: ByteArray,
        locale: Locale,
        shadowLpProvider: (String) -> String? = { null }
    ): ByteArray? {
        val systemLang = locale.language.lowercase(Locale.ROOT)
        if (systemLang.isBlank() || systemLang == "en") return null
        val topFields = ProtoWire.parseOrNull(configBytes) ?: return null
        var mutated = false
        val updatedTop = topFields.map { field ->
            if (field.number != SODA_FIELD_RECOGNITION_CONFIG || field.wireType != ProtoWire.LENGTH_DELIMITED) {
                return@map field
            }
            val recFields = ProtoWire.parseOrNull(field.bytes) ?: return@map field
            val hasDiarization = recFields.any {
                it.number == RECOG_FIELD_DIARIZATION_CONFIG && it.wireType == ProtoWire.LENGTH_DELIMITED
            }
            if (!hasDiarization) return@map field

            val lpDir = recFields.firstOrNull {
                it.number == RECOG_FIELD_LP_DIR && it.wireType == ProtoWire.LENGTH_DELIMITED
            }?.let { String(it.bytes, Charsets.UTF_8) }
            if (lpDir != null && isEnglishLanguagePackDir(lpDir)) return@map field

            val shadowLpDir = lpDir?.let { runCatching { shadowLpProvider(it) }.getOrNull() }
            val rebuilt = ArrayList<ProtoWire.Field>(recFields.size)
            var changedHere = false
            for (rf in recFields) {
                when (rf.number) {
                    RECOG_FIELD_LANG_ID_CONFIG, RECOG_FIELD_MULTILANG_CONFIG -> {
                        changedHere = true
                    }
                    RECOG_FIELD_LP_DIR -> {
                        if (shadowLpDir != null && shadowLpDir != lpDir) {
                            rebuilt.add(
                                ProtoWire.Field(
                                    rf.number,
                                    ProtoWire.LENGTH_DELIMITED,
                                    shadowLpDir.toByteArray(Charsets.UTF_8)
                                )
                            )
                            changedHere = true
                        } else {
                            rebuilt.add(rf)
                        }
                    }
                    else -> rebuilt.add(rf)
                }
            }
            if (!changedHere) return@map field
            mutated = true
            ProtoWire.Field(field.number, field.wireType, ProtoWire.encode(rebuilt))
        }
        return if (mutated) ProtoWire.encode(updatedTop) else null
    }

    internal fun rewriteMetadataForDiarization(metadataBytes: ByteArray): ByteArray? {
        val fields = ProtoWire.parseOrNull(metadataBytes) ?: return null
        val existingCaps = HashSet<Long>()
        val updated = ArrayList<ProtoWire.Field>(fields.size + DIARIZATION_METADATA_CAPABILITIES.size)
        var replacedLocale = false
        for (f in fields) {
            when {
                f.number == META_FIELD_LOCALE && f.wireType == ProtoWire.LENGTH_DELIMITED -> {
                    updated.add(
                        ProtoWire.Field(
                            META_FIELD_LOCALE,
                            ProtoWire.LENGTH_DELIMITED,
                            "en-US".toByteArray(Charsets.UTF_8)
                        )
                    )
                    replacedLocale = true
                }
                f.number == META_FIELD_CAPABILITIES && f.wireType == ProtoWire.VARINT -> {
                    existingCaps.add(f.value as Long)
                    updated.add(f)
                }
                else -> updated.add(f)
            }
        }
        if (!replacedLocale) return null
        for (cap in DIARIZATION_METADATA_CAPABILITIES) {
            if (cap !in existingCaps) {
                updated.add(ProtoWire.Field(META_FIELD_CAPABILITIES, ProtoWire.VARINT, cap))
            }
        }
        return ProtoWire.encode(updated)
    }

    private fun ensureShadowDiarizationLp(sourceLpDir: File, shadowRoot: File): File? {
        if (!sourceLpDir.isDirectory) return null
        val sourceMetadata = File(sourceLpDir, "metadata")
        if (!sourceMetadata.isFile) return null
        val diarSourceDir = findDiarizationAssetSourceDir(sourceLpDir) ?: run {
            log("No en-US diarization asset pack found alongside ${sourceLpDir.name}")
            return null
        }

        val shadowDir = File(shadowRoot, sourceLpDir.name)
        if (!shadowDir.exists() && !shadowDir.mkdirs()) return null

        val mergedDirs = setOf("configs", "acousticmodel", "diarization", "voice_match")
        val sourceEntries = sourceLpDir.listFiles().orEmpty()
        for (entry in sourceEntries) {
            val name = entry.name
            if (name == "metadata" || name in mergedDirs) continue
            ensureSymlink(entry, File(shadowDir, name))
        }

        // Merge configs/ (all source ASR configs + en-US diarization configs)
        val shadowConfigs = File(shadowDir, "configs").apply { mkdirs() }
        File(sourceLpDir, "configs").listFiles().orEmpty().forEach { f ->
            ensureSymlink(f, File(shadowConfigs, f.name))
        }
        for (cfgName in DIARIZATION_CONFIG_FILES) {
            val target = File(shadowConfigs, cfgName)
            if (!target.exists()) {
                val src = File(File(diarSourceDir, "configs"), cfgName)
                if (src.isFile) ensureSymlink(src, target)
            }
        }

        // Merge acousticmodel/ (all source ASR acoustic files + unified frontend endpointer files)
        val shadowAcoustic = File(shadowDir, "acousticmodel").apply { mkdirs() }
        File(sourceLpDir, "acousticmodel").listFiles().orEmpty().forEach { f ->
            ensureSymlink(f, File(shadowAcoustic, f.name))
        }
        for (acName in DIARIZATION_ACOUSTIC_FILES) {
            val target = File(shadowAcoustic, acName)
            if (!target.exists()) {
                val src = File(File(diarSourceDir, "acousticmodel"), acName)
                if (src.isFile) ensureSymlink(src, target)
            }
        }

        // Link diarization/ and voice_match/ from source if present, else from diarSourceDir
        for (dirName in arrayOf("diarization", "voice_match")) {
            val preferred = File(sourceLpDir, dirName).takeIf { it.isDirectory }
                ?: File(diarSourceDir, dirName).takeIf { it.isDirectory }
                ?: return null
            ensureSymlink(preferred, File(shadowDir, dirName))
        }

        // Write shadow metadata with locale="en-US" so SODA's diarization_utils accepts events
        val patchedMeta = rewriteMetadataForDiarization(sourceMetadata.readBytes()) ?: return null
        val shadowMeta = File(shadowDir, "metadata")
        if (!shadowMeta.isFile || !shadowMeta.readBytes().contentEquals(patchedMeta)) {
            val tmp = File(shadowDir, "metadata.tmp")
            tmp.writeBytes(patchedMeta)
            if (!tmp.renameTo(shadowMeta)) {
                shadowMeta.writeBytes(patchedMeta)
                tmp.delete()
            }
        }
        return shadowDir
    }

    private fun findDiarizationAssetSourceDir(sourceLpDir: File): File? {
        val parent = sourceLpDir.parentFile ?: return null
        val candidates = parent.listFiles { f -> f.isDirectory && f != sourceLpDir }.orEmpty()
        return candidates.firstOrNull { dir ->
            File(dir, "configs/ONDEVICE_SPEAKER_DIARIZATION.config").isFile &&
                File(dir, "diarization").isDirectory &&
                File(dir, "voice_match/DIARIZATION_speakerid.tflite").isFile &&
                File(dir, "acousticmodel/${DIARIZATION_ACOUSTIC_FILES[0]}").isFile
        }
    }

    private fun ensureSymlink(target: File, link: File) {
        val existingTarget = runCatching { Os.readlink(link.absolutePath) }.getOrNull()
        if (existingTarget == target.absolutePath) return
        if (existingTarget != null || link.exists()) {
            if (link.isDirectory && existingTarget == null) {
                link.deleteRecursively()
            } else {
                link.delete()
            }
        }
        Os.symlink(target.absolutePath, link.absolutePath)
    }

    private fun isEnglishLanguagePackDir(lpDir: String): Boolean {
        return runCatching {
            val metaFile = File(lpDir, "metadata")
            if (!metaFile.isFile) return false
            val header = metaFile.inputStream().use { input ->
                val buf = ByteArray(64)
                val n = input.read(buf)
                if (n <= 0) "" else String(buf, 0, n, Charsets.UTF_8)
            }
            header.contains("en-US") || header.contains("en_US")
        }.getOrDefault(false)
    }

    private fun enrichFeatureCollection(base: Collection<*>): Any {
        val sample = base.firstOrNull() ?: return base
        val enriched = LinkedHashSet<Any?>(base)
        for (id in SPEAKER_LABEL_FEATURE_IDS) {
            resolveDomainValue(sample, id)?.let { enriched.add(it) }
        }
        return wrapCollectionLike(base.javaClass, enriched, base is List<*>)
    }

    private fun wrapCollectionLike(targetType: Class<*>, elements: Set<Any?>, asList: Boolean): Any {
        val fallback: Collection<Any?> = if (asList) ArrayList(elements) else elements
        if (targetType.isInstance(fallback)) return fallback
        var current: Class<*>? = targetType
        while (current != null && current != Any::class.java) {
            val copyOf = current.declaredMethods.firstOrNull {
                Modifier.isStatic(it.modifiers) &&
                    current.isAssignableFrom(it.returnType) &&
                    it.parameterCount == 1 &&
                    Collection::class.java.isAssignableFrom(it.parameterTypes[0])
            }?.apply { isAccessible = true }
            if (copyOf != null) return copyOf.invoke(null, fallback) ?: fallback
            current = current.superclass
        }
        return fallback
    }

    private fun resolveDomainValue(sample: Any, targetNumber: Int): Any? {
        if (sample is Int) return targetNumber
        val cls = sample.javaClass
        if (cls.isEnum) {
            val constants = cls.enumConstants ?: return null
            val targetStr = targetNumber.toString()
            val byToString = constants.firstOrNull { it.toString() == targetStr }
            if (byToString != null) return byToString
            // Protobuf Lite enum: int field holding wire number
            val intField = cls.declaredFields.firstOrNull {
                !Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType
            }?.apply { isAccessible = true }
            if (intField != null) {
                return constants.firstOrNull { intField.getInt(it) == targetNumber }
            }
        }
        return null
    }

    private fun allInstanceFields(clazz: Class<*>): List<Field> {
        val result = ArrayList<Field>()
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            current.declaredFields
                .filterNot { Modifier.isStatic(it.modifiers) }
                .forEach { result.add(it) }
            current = current.superclass
        }
        return result
    }

    private fun wrapLike(targetType: Class<*>, elements: Set<Any?>): Any {
        if (targetType.isInstance(elements)) return elements
        var current: Class<*>? = targetType
        while (current != null && current != Any::class.java) {
            val copyOf = current.declaredMethods.firstOrNull {
                Modifier.isStatic(it.modifiers) &&
                    current.isAssignableFrom(it.returnType) &&
                    it.parameterCount == 1 &&
                    Collection::class.java.isAssignableFrom(it.parameterTypes[0])
            }?.apply { isAccessible = true }
            if (copyOf != null) return copyOf.invoke(null, elements) ?: elements
            current = current.superclass
        }
        return elements
    }

    private fun wrapMapLike(targetType: Class<*>, entries: Map<Any?, Any?>): Any {
        if (targetType.isInstance(entries)) return entries
        val copyOf = targetType.declaredMethods.firstOrNull {
            Modifier.isStatic(it.modifiers) &&
                it.returnType == targetType &&
                it.parameterCount == 1 &&
                Map::class.java.isAssignableFrom(it.parameterTypes[0])
        }?.apply { isAccessible = true }
        return copyOf?.invoke(null, entries) ?: entries
    }

}
