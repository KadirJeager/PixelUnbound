package com.kadirjeager.pixelunbound.voicepack

import java.io.File
import java.util.Locale
import java.util.Properties

/**
 * Hold for Me's sentences spoken to the other party in the phone's language, shared between the
 * recorder repository and Phone's `HoldForMeLocalAudioAssetFetcher` hook.
 */
object HoldForMePrompts {

    const val ASSET_DIRECTORY = "holdforme"
    const val PACK_DIRECTORY = "pcs-hold-for-me"
    const val MARKER = "pcs_voice_pack.properties"
    const val SAMPLE_RATE = 24_000

    /** Prompt identifiers matching Phone's prompt enum names in lower case. */
    val PROMPTS = listOf("greeting_to_agent", "probing_prompt", "delayed_user_message", "recording_refusal_ack")

    private val CACHE_FILE = Regex("hfm-audio-([a-z_]+)-[A-Z]+(-.+)?")

    /** Returns the prompt identifier for a Phone cache file name, or null if unrelated. */
    fun promptOf(cacheFileName: String): String? =
        CACHE_FILE.matchEntire(cacheFileName)?.groupValues?.get(1)?.takeIf { it in PROMPTS }

    fun packRoot(filesDir: File): File = File(filesDir, PACK_DIRECTORY)

    fun packDirectory(filesDir: File, locale: Locale): File = File(packRoot(filesDir), locale.toLanguageTag())

    fun recording(directory: File, prompt: String): File = File(directory, "$prompt.wav")

    data class Marker(val locale: String, val translation: String, val voice: String) {

        fun write(): String = buildString {
            appendLine("$KEY_LOCALE=$locale")
            appendLine("$KEY_TRANSLATION=$translation")
            appendLine("$KEY_VOICE=$voice")
        }

        companion object {
            private const val KEY_LOCALE = "locale"
            private const val KEY_TRANSLATION = "translation"
            private const val KEY_VOICE = "voice"

            fun read(text: String): Marker? {
                val properties = Properties().apply { load(text.reader()) }
                return Marker(
                    properties.getProperty(KEY_LOCALE) ?: return null,
                    properties.getProperty(KEY_TRANSLATION) ?: return null,
                    properties.getProperty(KEY_VOICE) ?: return null
                )
            }
        }
    }

    /** Returns the ready recorded sentences directory matching [phoneLocale]'s language, or null. */
    fun findReady(filesDir: File, phoneLocale: Locale): File? =
        packRoot(filesDir).listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .filter { Locale.forLanguageTag(it.name).language == phoneLocale.language }
            .sortedByDescending { Locale.forLanguageTag(it.name).country == phoneLocale.country }
            .firstOrNull { directory ->
                val marker = File(directory, MARKER).takeIf { it.isFile }?.readText()?.let(Marker::read)
                marker?.locale == directory.name && PROMPTS.all { recording(directory, it).isFile }
            }

}
