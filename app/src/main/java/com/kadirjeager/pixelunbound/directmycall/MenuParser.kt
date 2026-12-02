package com.kadirjeager.pixelunbound.directmycall

import java.util.Locale

/**
 * Finds keypad options in an automated phone menu's transcript for languages Direct My Call's
 * built-in English parser does not recognize.
 */
interface MenuParser {

    /**
     * Parsed IVR option: [key] is the DTMF key ("0"-"9", "*" or "#"), [action] is the button label
     * prefix, and [start]..[end] is the span in the full transcript.
     */
    data class Option(val key: String, val action: String, val start: Int, val end: Int)

    /**
     * Returns options ending after [rangeStart] in [text], reading up to [rangeEnd] (the portion
     * Phone has not turned into options yet). Offsets are relative to [text].
     */
    fun parse(text: String, rangeStart: Int, rangeEnd: Int): List<Option>

    companion object {
        /** Returns the parser for [locale]'s language, or null if unsupported. */
        fun forLocale(locale: Locale): MenuParser? = when (locale.language) {
            "tr" -> TurkishMenuParser
            else -> null
        }
    }

}
