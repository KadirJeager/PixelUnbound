package com.kadirjeager.pixelunbound.phonestrings

import com.google.gson.Gson
import java.io.InputStream
import java.io.Reader
import java.util.Locale

/**
 * Translations of Phone strings Google ships in English only (Direct My Call, Call Screen, Hold
 * for Me and spam screens), shipped with Pixel Unbound as `assets/phonestrings/<language>.json`
 * and keyed by Phone's resource names. A value may contain `<b>` for bold formatting.
 */
class PhoneStrings private constructor(val locale: Locale, val strings: Map<String, String>) {

    class InvalidException(message: String) : Exception(message)

    private class Data(val version: Int?, val locale: String?, val strings: Map<String, String>?)

    companion object {
        const val ASSET_DIRECTORY = "phonestrings"
        private const val FORMAT_VERSION = 1

        /** Parses and validates a `phonestrings` JSON translation payload. */
        fun parse(reader: Reader): PhoneStrings {
            val data = try {
                Gson().fromJson(reader, Data::class.java)
            } catch (e: Exception) {
                throw InvalidException("Invalid translation JSON: ${e.message}")
            } ?: throw InvalidException("Empty translation")
            if (data.version != FORMAT_VERSION) {
                throw InvalidException("Unsupported version ${data.version}")
            }
            val locale = data.locale?.let { Locale.forLanguageTag(it) }?.takeIf { it.language.isNotEmpty() }
                ?: throw InvalidException("Missing locale")
            val strings = data.strings.orEmpty()
            if (strings.isEmpty()) throw InvalidException("No strings")
            strings.entries.firstOrNull { it.value.isBlank() }?.let {
                throw InvalidException("Blank ${it.key}")
            }
            return PhoneStrings(locale, strings)
        }

        /**
         * Returns the translation for [locale]'s language, read with [open] (a path relative to
         * the assets directory mapped to its stream, or null if absent).
         *
         * Returns null for English, since `en.json` is the English source reference used for
         * collapsed-name lookup rather than an override translation.
         */
        fun forLocale(locale: Locale, open: (String) -> InputStream?): PhoneStrings? {
            if (locale.language == Locale.ENGLISH.language) return null
            val candidates = listOf("${locale.toLanguageTag()}.json", "${locale.language}.json")
            for (name in candidates) {
                val stream = open("$ASSET_DIRECTORY/$name") ?: continue
                val strings = stream.reader(Charsets.UTF_8).use(::parse)
                return strings.takeIf { it.locale.language == locale.language }
            }
            return null
        }

        /**
         * Returns the bundled English source strings (`assets/phonestrings/en.json`) used to match
         * collapsed `resources.arsc` entries back to resource names, or null if absent.
         */
        fun englishSource(open: (String) -> InputStream?): PhoneStrings? {
            val stream = open("$ASSET_DIRECTORY/en.json") ?: return null
            val strings = stream.reader(Charsets.UTF_8).use(::parse)
            return strings.takeIf { it.locale.language == Locale.ENGLISH.language }
        }
    }

}
