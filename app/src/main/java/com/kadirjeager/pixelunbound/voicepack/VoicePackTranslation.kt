package com.kadirjeager.pixelunbound.voicepack

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import java.io.Reader
import java.util.Locale

/**
 * Translation of a voice pack's spoken and displayed text shipped as
 * `assets/<feature>/<language>.json`.
 */
class VoicePackTranslation private constructor(
    val locale: Locale,
    val speechRate: Float,
    /** Audio path in the pack (without `.wav`) to the sentence spoken and shown for it. */
    val prompts: Map<String, String>,
    private val texts: Map<String, String>,
    val chips: Map<String, String>,
    val voiceTriggers: Map<String, List<String>>
) {

    class InvalidException(message: String) : Exception(message)

    private val normalised = texts.mapKeys { normalise(it.key) }
    private val loose = texts.mapKeys { loose(it.key) }

    /** Every distinct sentence that needs to be synthesized. */
    val sentences: List<String> = prompts.values.distinct().sorted()

    /** Returns the translated text for [audioPath] or matching [english] text. */
    fun translate(audioPath: String?, english: String): String? {
        if (audioPath != null) prompts[audioPath]?.let { return it }
        return normalised[normalise(english)] ?: loose[loose(english)]
    }

    companion object {
        private const val FORMAT_VERSION = 1

        /** Parses and validates a voice pack JSON asset from [reader]. */
        fun parse(reader: Reader): VoicePackTranslation {
            val data = try {
                Gson().fromJson(reader, Data::class.java)
            } catch (e: Exception) {
                throw InvalidException("Invalid translation JSON: ${e.message}")
            } ?: throw InvalidException("Empty translation")
            if (data.version != FORMAT_VERSION) {
                throw InvalidException("Unsupported translation version ${data.version}")
            }
            val locale = data.locale?.let { Locale.forLanguageTag(it) }
                ?.takeIf { it.language.isNotEmpty() }
                ?: throw InvalidException("Missing locale")
            val prompts = data.prompts.orEmpty()
            val texts = data.texts.orEmpty()
            if (prompts.isEmpty()) throw InvalidException("No prompts")
            (prompts.values + texts.values + data.chips.orEmpty().values).firstOrNull { it.isBlank() }
                ?.let { throw InvalidException("Blank translation") }
            return VoicePackTranslation(
                locale = locale,
                speechRate = data.tts?.rate?.takeIf { it in 0.5f..2f } ?: 1f,
                prompts = prompts,
                texts = texts,
                chips = data.chips.orEmpty(),
                voiceTriggers = data.voiceTriggers.orEmpty()
            )
        }

        internal fun normalise(text: String): String {
            val replaced = text
                .replace('’', '\'').replace('‘', '\'')
                .replace('“', '"').replace('”', '"')
                .replace('—', '-').replace('\u00A0', ' ')
                .replace(';', ',')
            return replaced.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        }

        internal fun loose(text: String): String =
            normalise(text).lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
    }

    private class Data(
        val version: Int = 0,
        val locale: String? = null,
        val tts: Tts? = null,
        val prompts: Map<String, String>? = null,
        val texts: Map<String, String>? = null,
        val chips: Map<String, String>? = null,
        @SerializedName("voiceTriggers") val voiceTriggers: Map<String, List<String>>? = null
    )

    private class Tts(val rate: Float? = null)

}
