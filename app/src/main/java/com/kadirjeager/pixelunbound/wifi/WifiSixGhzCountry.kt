package com.kadirjeager.pixelunbound.wifi

import java.util.Locale

/**
 * Resolves and validates the Wi-Fi regulatory country code override used to unlock
 * 6 GHz Wi-Fi and 6 GHz SoftAP (Hotspot) channels in countries where the firmware
 * regulatory database leaves the 6 GHz channel list empty (e.g., TR).
 */
object WifiSixGhzCountry {

    const val DEFAULT_COUNTRY_CODE = "DE"

    /**
     * Normalizes [raw] to a valid two-letter uppercase ASCII ISO country code,
     * rejecting blank values, `"00"` world mode, and non-alphabetic codes.
     */
    fun normalizeCountryCode(raw: String?): String? {
        val candidate = raw?.trim()?.uppercase(Locale.ROOT) ?: return null
        if (candidate.length != 2) return null
        if (!candidate.all { it in 'A'..'Z' }) return null
        return candidate
    }

    /**
     * Returns the country code that should override `WifiCountryCode` when [enabled] is true,
     * falling back to [DEFAULT_COUNTRY_CODE] if [rawCountryCode] is empty or invalid.
     * Returns null when [enabled] is false.
     */
    fun effectiveCountryCode(enabled: Boolean, rawCountryCode: String?): String? {
        if (!enabled) return null
        return normalizeCountryCode(rawCountryCode) ?: DEFAULT_COUNTRY_CODE
    }

    /**
     * Builds the root `cmd wifi force-country-code` shell command to apply or clear
     * the country override immediately without requiring a reboot.
     */
    fun shellCommand(enabled: Boolean, rawCountryCode: String?): String {
        val effective = effectiveCountryCode(enabled, rawCountryCode)
        return if (effective != null) {
            "/system/bin/cmd wifi force-country-code enabled $effective </dev/null 2>&1"
        } else {
            "/system/bin/cmd wifi force-country-code disabled </dev/null 2>&1"
        }
    }

}
