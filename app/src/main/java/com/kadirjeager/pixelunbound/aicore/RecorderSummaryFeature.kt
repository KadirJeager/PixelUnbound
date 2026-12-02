package com.kadirjeager.pixelunbound.aicore

import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.VARINT
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Locale

/**
 *  Makes AICore's Pixel Recorder summary features ([FEATURE_ID_V1] = 102 and [FEATURE_ID_V2] = 202)
 *  write in the transcript's language.
 *
 *  Based on live Pixel 10 Pro `filegroupstore.pb` evidence:
 *  - Nano v4 `feature_102` and `feature_202` do not necessarily include a LoRA adapter (`model.10.3`).
 *    When an adapter file is present alongside a base model (`model.10.4`), it is removed; when no
 *    adapter is present, the `model` field is left completely untouched.
 *  - `config.1` holds the Gemma prompt template (`<ctrl99>system...<ctrl100>...%1$s...%2$d...`).
 *    The existing `%1$s` (transcript) and `%2$d` (bullet count) placeholders and `<ctrl99>...<ctrl100>`
 *    turn structure are preserved, and language instructions are appended after
 *    `Begin each bullet point with a "-".` (or before the user turn's `<ctrl100>`). Empty or
 *    unrecognized templates fall back to a complete Recorder Nano v4 system+user prompt template.
 */
object RecorderSummaryFeature {

    const val FEATURE_ID_V1 = 102L
    const val FEATURE_ID_V2 = 202L
    val TARGET_FEATURE_IDS = setOf(FEATURE_ID_V1, FEATURE_ID_V2)

    private const val REWRITE_MARKER = "Write the summary in"
    private const val BULLET_ANCHOR = "Begin each bullet point with a \"-\"."
    private const val PLACEHOLDER_TRANSCRIPT = "%1\$s"
    private const val PLACEHOLDER_BULLETS = "%2\$d"
    private const val USER_TURN = "<ctrl99>user"
    private const val TURN_END = "<ctrl100>"

    /**
     *  English display name of [locale]'s language for prompt instructions, or null when [locale]
     *  is English, undetermined, or has no distinct English display name.
     */
    fun languageName(locale: Locale): String? {
        if (locale.language.isEmpty() || locale.language == "en") return null
        return locale.getDisplayLanguage(Locale.ENGLISH).takeIf {
            it.isNotBlank() && it != locale.language
        }
    }

    /**
     *  Language instruction appended to the Recorder prompt, adding a fluency directive for
     *  non-English [languageName].
     */
    fun languageInstruction(languageName: String?): String {
        val target = languageName?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals("English", ignoreCase = true)
        }
        val base = "Write the summary in the same language as the transcript."
        return if (target != null) {
            "$base If the transcript is in $target, write natural, fluent and grammatical $target."
        } else {
            base
        }
    }

    /**
     *  Produces the updated prompt template from [existing] for [languageName], or null when
     *  [existing] already contains [REWRITE_MARKER] (idempotent).
     */
    fun template(existing: String, languageName: String?): String? {
        if (existing.contains(REWRITE_MARKER)) return null
        val instruction = languageInstruction(languageName)
        if (existing.contains(BULLET_ANCHOR) && existing.contains(PLACEHOLDER_TRANSCRIPT)) {
            val anchorEnd = existing.indexOf(BULLET_ANCHOR) + BULLET_ANCHOR.length
            val prefix = existing.substring(0, anchorEnd)
            val suffix = existing.substring(anchorEnd)
            val spaceAfter = if (suffix.isNotEmpty() && !suffix.startsWith('<') && !suffix[0].isWhitespace()) {
                " "
            } else {
                ""
            }
            return "$prefix $instruction$spaceAfter$suffix"
        }
        if (existing.contains(TURN_END) &&
            existing.contains(PLACEHOLDER_TRANSCRIPT) &&
            existing.contains(PLACEHOLDER_BULLETS)
        ) {
            val userStart = existing.lastIndexOf(USER_TURN)
            val closeIndex = if (userStart >= 0) {
                existing.indexOf(TURN_END, userStart)
            } else {
                existing.lastIndexOf(TURN_END)
            }
            if (closeIndex >= 0) {
                val prefix = existing.substring(0, closeIndex)
                val suffix = existing.substring(closeIndex)
                val spaceBefore = if (prefix.isNotEmpty() && !prefix.last().isWhitespace()) " " else ""
                return "$prefix$spaceBefore$instruction$suffix"
            }
        }
        return fallbackTemplate(instruction)
    }

    private fun fallbackTemplate(instruction: String): String {
        return "<ctrl99>system\n" +
            "You are an expert in audio transcript summarization. When summarizing, adhere to" +
            " these guidelines:\n\n" +
            "- Language: $instruction\n" +
            "- Prioritize useful details: main topics, decisions, plans, requests, dates," +
            " times, places, amounts and names.\n" +
            "- Maintain accuracy: Do not add information that is not explicitly stated in the" +
            " transcript. Speech recognition may contain errors; do not repeat words that make" +
            " no sense in context.\n" +
            "- No repetition: Every bullet point must state a different point.\n" +
            "- Plain text format: No headers, bold text, markdown or other additional" +
            " information.<ctrl100>\n" +
            "<ctrl99>user\n%1\$s\n\n" +
            "Summarize the transcript above in at most %2\$d bullet points. Use fewer bullet" +
            " points for a short transcript. Begin each bullet point with a \"-\". $instruction" +
            "<ctrl100>\n" +
            "<ctrl99>model\n"
    }

    /**
     *  [experiment] (`FeatureExperiment`: field 1 control `Feature`, field 2 treatment `Feature`s)
     *  with features in [TARGET_FEATURE_IDS] rewritten for [languageName], or null when no target
     *  feature is present, already rewritten, or malformed.
     */
    fun rewrite(experiment: ByteArray, languageName: String?): ByteArray? {
        val fields = ProtoWire.parseOrNull(experiment) ?: return null
        var changed = false
        val rewritten = fields.map { field ->
            if ((field.number == 1 || field.number == 2) && field.wireType == LENGTH_DELIMITED) {
                rewriteFeature(field.bytes, languageName)?.let { changed = true; field.withBytes(it) } ?: field
            } else field
        }
        return if (changed) ProtoWire.encode(rewritten) else null
    }

    private fun rewriteFeature(feature: ByteArray, languageName: String?): ByteArray? {
        val fields = ProtoWire.parseOrNull(feature) ?: return null
        val id = fields.firstOrNull { it.number == 1 && it.wireType == VARINT }?.value as? Long
        if (id == null || id !in TARGET_FEATURE_IDS) return null
        val config = fields.firstOrNull { it.number == 8 && it.wireType == LENGTH_DELIMITED } ?: return null
        val newConfig = withTemplate(config.bytes, languageName) ?: return null
        val model = fields.firstOrNull { it.number == 3 && it.wireType == LENGTH_DELIMITED }
        val newModel = model?.let { withoutOptionalAdapter(it.bytes) ?: return null }
        val modelChanged = model != null && newModel != null && !newModel.contentEquals(model.bytes)
        if (!modelChanged && newConfig.contentEquals(config.bytes)) return null
        return ProtoWire.encode(fields.map {
            when {
                modelChanged && it === model -> it.withBytes(newModel)
                it === config -> it.withBytes(newConfig)
                else -> it
            }
        })
    }

    /**
     *  Removes LoRA adapter entries (`model.10.3`) when present alongside a base model (`model.10.4`),
     *  returning [model] untouched when no `model.10.3` exists, or null on malformed bytes / an
     *  adapter-only `model.10` with no base model.
     */
    private fun withoutOptionalAdapter(model: ByteArray): ByteArray? {
        val fields = ProtoWire.parseOrNull(model) ?: return null
        var changed = false
        val rewritten = fields.map { field ->
            if (field.number != 10 || field.wireType != LENGTH_DELIMITED) return@map field
            val files = ProtoWire.parseOrNull(field.bytes) ?: return null
            if (files.none { it.number == 3 }) return@map field
            if (files.none { it.number == 4 && it.wireType == LENGTH_DELIMITED }) return null
            changed = true
            field.withBytes(ProtoWire.encode(files.filterNot { it.number == 3 }))
        }
        return if (changed) ProtoWire.encode(rewritten) else model
    }

    /** Updates `config.1` with [template], returning null if missing, invalid UTF-8, or unchanged. */
    private fun withTemplate(config: ByteArray, languageName: String?): ByteArray? {
        val fields = ProtoWire.parseOrNull(config) ?: return null
        val index = fields.indexOfFirst { it.number == 1 && it.wireType == LENGTH_DELIMITED }
        if (index < 0) return null
        val existing = decodeUtf8(fields[index].bytes) ?: return null
        val updated = template(existing, languageName) ?: return null
        if (updated == existing) return null
        return ProtoWire.encode(fields.toMutableList().apply {
            this[index] = this[index].withBytes(updated.toByteArray(Charsets.UTF_8))
        })
    }

    private fun decodeUtf8(bytes: ByteArray): String? {
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

}
