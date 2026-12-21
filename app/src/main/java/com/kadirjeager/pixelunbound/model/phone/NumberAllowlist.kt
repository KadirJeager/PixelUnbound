package com.kadirjeager.pixelunbound.model.phone

import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.Field
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import java.util.Locale

/**
 * Hold for Me and Direct My Call are offered on toll-free numbers of their countries, on numbers
 * Google's business list has, and on numbers matching a client-side allowlist of
 * `<COUNTRY>_<prefix>` entries (`AtlasBusinessFinderImpl`, `XatuSupportedNumbers`): a number
 * matches when its parsed region equals `<COUNTRY>` and its normalized number starts with
 * `<prefix>`.
 *
 * Adding `<COUNTRY>_` matches every valid E.164 number in the country, and adding `_` (empty
 * region and empty prefix) matches local short codes (e.g. `186`, `182`, `153`) for which
 * `DialerPhoneNumberUtil.parse` leaves the parsed region empty. Emergency numbers remain blocked
 * separately by Dialer's emergency-call preconditions.
 */
object NumberAllowlist {

    /** StringList.value */
    private const val VALUE = 1

    /** Entry matching short codes whose parsed region is empty (`""`). */
    const val SHORT_CODES = "_"

    /** The entry that matches every E.164 number of [country] (an ISO 3166 code). */
    fun everyNumber(country: String): String = "${country.uppercase(Locale.ROOT)}_"

    /**
     * The allowlist (a serialised StringList) with every E.164 number of [country] and local
     * short codes added.
     */
    fun withEveryNumber(allowlist: ByteArray, country: String): ByteArray {
        val fields = ProtoWire.parse(allowlist)
        val existing = fields
            .asSequence()
            .filter { it.number == VALUE && it.wireType == LENGTH_DELIMITED }
            .map { String(it.bytes, Charsets.UTF_8) }
            .toSet()
        val missing = listOf(everyNumber(country), SHORT_CODES).filterNot { it in existing }
        if (missing.isEmpty()) {
            return allowlist
        }
        return ProtoWire.encode(
            fields + missing.map { Field(VALUE, LENGTH_DELIMITED, it.toByteArray(Charsets.UTF_8)) }
        )
    }

}
