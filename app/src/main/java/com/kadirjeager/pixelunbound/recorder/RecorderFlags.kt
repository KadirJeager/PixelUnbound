package com.kadirjeager.pixelunbound.recorder

import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.Field
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import java.util.Locale

/**
 * Pure Kotlin flag constants, locale formatters, override resolvers, and wire-format
 * protobuf mutators for Google Pixel Recorder (`com.google.android.apps.recorder`).
 *
 * Recorder reads all experiment/feature flags via Google's Stable File-backed Phenotype
 * layer (`com.google.android.libraries.phenotype.client.stable`). List flags are encoded as
 * `StringListParam` protobufs (`repeated string = 1`), while `45725480` stores allowed
 * language tags in `field 6` alongside TTS version thresholds.
 */
object RecorderFlags {

    /** Bare Mendel package name used by Pixel Recorder's Stable Phenotype flags. */
    const val PACKAGE = "com.google.android.apps.recorder"

    /** Protobuf field number for `StringListParam` (`repeated string`). */
    const val STRING_LIST_FIELD = 1

    /** Protobuf flag `45725480` containing TTS threshold fields and field 6 language tags. */
    const val PROTO_45725480 = "45725480"

    /** Protobuf field number (`repeated string`) of supported language tags inside `45725480`. */
    const val PROTO_45725480_LANGUAGES_FIELD = 6

    // Live Transcription / SODA flags
    const val FLAG_SODA_TPU_OFFLOAD = "Experiment__soda_min_lp_versions_tpu_offload"
    const val FLAG_SODA_LARGE_PLUS_MEDIUM = "Experiment__soda_min_lp_versions_large_plus_medium"
    const val FLAG_SODA_MEDIUM = "Experiment__soda_min_lp_versions_medium"
    const val FLAG_SODA_ALLOWED_LANGUAGE_RANGES = "Experiment__soda_allowed_language_ranges"
    const val FLAG_EXPANDED_LANG_ID_LANGUAGES = "Experiment__expanded_lang_id_languages"

    // AI Summarization flags
    const val FLAG_ENABLE_SUMMARIZATION = "Experiment__enable_summarization"
    const val FLAG_ENABLE_SUMMARIZATION_V2 = "Experiment__enable_summarization_v2"
    const val FLAG_SPSM_LANGUAGES = "Experiment__spsm_languages"

    /** Note: Google's Phenotype flag intentionally spells `lauguages`. */
    const val FLAG_SPSM_LANGUAGES_CONFIGURATION = "Experiment__spsm_lauguages_configuration"
    const val FLAG_SUMMARIZATION_V2_LANGUAGES = "45632288"
    const val FLAG_ARATEA_LANGUAGES = "45684563"

    // Speaker Labels / Diarization flags
    const val FLAG_ENABLE_SPEAKER_LABELS = "Experiment__enable_speaker_labels"
    const val FLAG_ENABLE_SPEAKER_LABEL_V2 = "Experiment__enable_speaker_label_v2"
    const val FLAG_ENABLE_SPEAKER_LABELS_EDITING = "Experiment__enable_speaker_labels_editing"
    const val FLAG_ENABLE_SPEAKER_LABELS_EDITING_IN_PLAYBACK =
        "Experiment__enable_speaker_labels_editing_in_playback"
    const val FLAG_ALLOW_SPEAKER_LABELS_WITH_TTS = "Experiment__allow_speaker_labels_with_tts"
    const val FLAG_SPEAKER_LABELS_TPU_OFFLOAD =
        "Experiment__soda_speaker_labels_lp_versions_tpu_offload"
    const val FLAG_SCD_MEDIUM = "Experiment__soda_min_scd_lp_versions_medium"
    const val FLAG_SCD_TPU_OFFLOAD = "Experiment__soda_min_scd_lp_versions_tpu_offload"

    // Clear Voice / HdMic flags
    const val FLAG_ENABLE_CLEAR_VOICE = "45631137"
    const val FLAG_AUTO_CLEAR_VOICE = "45665989"

    private const val SODA_TPU_OFFLOAD_MIN_VERSION = "7000"
    private const val SODA_LARGE_PLUS_MEDIUM_MIN_VERSION = "5000"
    private const val SODA_MEDIUM_MIN_VERSION = "3000"
    private const val SPSM_MIN_MAX_WORDS = "50:2147483647"
    private const val SUMMARIZATION_MIN_MAX_SECONDS = "10:3600"
    private const val SPEAKER_LABELS_TPU_RANGE = "7000:8999"

    private val SUMMARIZATION_BOOLEAN_FLAGS = setOf(
        FLAG_ENABLE_SUMMARIZATION,
        FLAG_ENABLE_SUMMARIZATION_V2
    )

    private val SPEAKER_LABELS_BOOLEAN_FLAGS = setOf(
        FLAG_ENABLE_SPEAKER_LABELS,
        FLAG_ENABLE_SPEAKER_LABEL_V2,
        FLAG_ENABLE_SPEAKER_LABELS_EDITING,
        FLAG_ENABLE_SPEAKER_LABELS_EDITING_IN_PLAYBACK,
        FLAG_ALLOW_SPEAKER_LABELS_WITH_TTS
    )

    private val CLEAR_VOICE_BOOLEAN_FLAGS = setOf(
        FLAG_ENABLE_CLEAR_VOICE,
        FLAG_AUTO_CLEAR_VOICE
    )

    /**
     * Snapshot of Pixel Unbound's four Recorder feature toggles read from `persist.pu.recorder.*`.
     */
    data class FeatureConfig(
        val transcription: Boolean = false,
        val summarization: Boolean = false,
        val speakerLabels: Boolean = false,
        val clearVoice: Boolean = false
    ) {
        val anyEnabled: Boolean
            get() = transcription || summarization || speakerLabels || clearVoice
    }

    /**
     * Formats [locale] as a clean BCP-47 language tag without Unicode extensions (for example
     * `"tr-TR"`), or returns `null` if [locale] is empty or undetermined (`"und"`).
     */
    fun formatLanguageTag(locale: Locale): String? {
        return locale.stripExtensions()
            .toLanguageTag()
            .takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
    }

    /**
     * Formats [locale] as a lowercase ISO-639 language code (for example `"tr"`), or returns
     * `null` if [locale] has no language or is undetermined (`"und"`).
     */
    fun formatLanguageCode(locale: Locale): String? {
        return locale.language
            .lowercase(Locale.ROOT)
            .takeIf { it.isNotBlank() && it != "und" }
    }

    /**
     * Returns the forced boolean value for [flagName] under [config], or `null` if [flagName] is
     * not overridden as a boolean by any enabled feature.
     */
    fun booleanOverride(flagName: String, config: FeatureConfig): Boolean? {
        return when {
            config.summarization && flagName in SUMMARIZATION_BOOLEAN_FLAGS -> true
            config.speakerLabels && flagName in SPEAKER_LABELS_BOOLEAN_FLAGS -> true
            config.clearVoice && flagName in CLEAR_VOICE_BOOLEAN_FLAGS -> true
            else -> null
        }
    }

    /**
     * Returns the missing list-flag entries required by [flagName] for [config] and [locale],
     * or an empty list when [flagName] should be left untouched.
     */
    fun listEntriesFor(flagName: String, config: FeatureConfig, locale: Locale): List<String> {
        val tag = formatLanguageTag(locale)
        val lang = formatLanguageCode(locale)
        return when (flagName) {
            FLAG_SODA_TPU_OFFLOAD ->
                if (config.transcription && tag != null) listOf("$tag:$SODA_TPU_OFFLOAD_MIN_VERSION") else emptyList()
            FLAG_SODA_LARGE_PLUS_MEDIUM ->
                if (config.transcription && tag != null) listOf("$tag:$SODA_LARGE_PLUS_MEDIUM_MIN_VERSION") else emptyList()
            FLAG_SODA_MEDIUM ->
                if (config.transcription && tag != null) listOf("$tag:$SODA_MEDIUM_MIN_VERSION") else emptyList()
            FLAG_SODA_ALLOWED_LANGUAGE_RANGES,
            FLAG_EXPANDED_LANG_ID_LANGUAGES ->
                if (config.transcription && tag != null) listOf(tag) else emptyList()

            FLAG_SPSM_LANGUAGES ->
                if (config.summarization && lang != null) listOf(lang) else emptyList()
            FLAG_SPSM_LANGUAGES_CONFIGURATION ->
                if (config.summarization && lang != null) listOf("$lang:$SPSM_MIN_MAX_WORDS") else emptyList()
            FLAG_SUMMARIZATION_V2_LANGUAGES,
            FLAG_ARATEA_LANGUAGES ->
                if (config.summarization && lang != null) listOf("$lang:$SUMMARIZATION_MIN_MAX_SECONDS") else emptyList()

            FLAG_SPEAKER_LABELS_TPU_OFFLOAD ->
                if (config.speakerLabels && tag != null) listOf("$tag:$SPEAKER_LABELS_TPU_RANGE") else emptyList()
            FLAG_SCD_MEDIUM ->
                if (config.speakerLabels && tag != null) listOf("$tag:$SODA_MEDIUM_MIN_VERSION") else emptyList()
            FLAG_SCD_TPU_OFFLOAD ->
                if (config.speakerLabels && tag != null) listOf("$tag:$SODA_TPU_OFFLOAD_MIN_VERSION") else emptyList()

            else -> emptyList()
        }
    }

    /**
     * Returns `true` when [flagName] is `45725480` and transcription overrides are enabled.
     */
    fun shouldRewriteProto45725480(flagName: String, config: FeatureConfig): Boolean {
        return config.transcription && flagName == PROTO_45725480
    }

    /**
     * Appends each missing entry in [entries] to the `repeated string` protobuf field [fieldNumber]
     * in [bytes], preserving all existing entries and unrelated fields byte-for-byte.
     *
     * Matching checks both exact entries and `<key>:` prefixes (e.g. `"tr-TR:7000"` will not be
     * added if `"tr-TR"` or `"tr-TR:7055"` is already present, while `"en:10:3600"` does not
     * collide with `"en-US:10:3600"`).
     *
     * Returns `null` if [entries] is empty, all entries are already satisfied, or [bytes] is
     * malformed protobuf wire data.
     */
    fun addStringListEntries(
        bytes: ByteArray,
        entries: List<String>,
        fieldNumber: Int = STRING_LIST_FIELD
    ): ByteArray? {
        if (entries.isEmpty()) return null
        val fields = ProtoWire.parseOrNull(bytes) ?: return null
        val existing = fields
            .filter { it.number == fieldNumber && it.wireType == LENGTH_DELIMITED }
            .map { String(it.bytes, Charsets.UTF_8) }

        val toAdd = entries
            .asSequence()
            .filter { it.isNotBlank() }
            .distinctBy { entryPrefix(it).lowercase(Locale.ROOT) }
            .filterNot { candidate -> hasMatchingEntry(existing, candidate) }
            .toList()

        if (toAdd.isEmpty()) return null
        return ProtoWire.encode(
            fields + toAdd.map { Field(fieldNumber, LENGTH_DELIMITED, it.toByteArray(Charsets.UTF_8)) }
        )
    }

    /**
     * Rewrites the `45725480` (`Lljg`) protobuf payload by appending [languageTag] to `field 6`
     * (`repeated string`) if not already present, preserving all other fields byte-for-byte.
     *
     * Returns `null` if [languageTag] is blank/`"und"`, already listed, or [bytes] is malformed.
     */
    fun rewriteProto45725480(bytes: ByteArray, languageTag: String): ByteArray? {
        val trimmed = languageTag.trim()
        if (trimmed.isBlank() || trimmed.equals("und", ignoreCase = true)) return null
        return addStringListEntries(bytes, listOf(trimmed), PROTO_45725480_LANGUAGES_FIELD)
    }

    private fun entryPrefix(entry: String): String = entry.substringBefore(':')

    private fun hasMatchingEntry(existing: List<String>, candidate: String): Boolean {
        val prefix = entryPrefix(candidate)
        if (prefix.isBlank()) return true
        val colonPrefix = "$prefix:"
        return existing.any { item ->
            item.equals(prefix, ignoreCase = true) ||
                item.startsWith(colonPrefix, ignoreCase = true)
        }
    }

}
