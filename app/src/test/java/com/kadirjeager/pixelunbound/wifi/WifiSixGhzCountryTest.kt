package com.kadirjeager.pixelunbound.wifi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiSixGhzCountryTest {

    @Test
    fun normalizeAcceptsAndUppercasesValidTwoLetterIsoCodes() {
        assertEquals("DE", WifiSixGhzCountry.normalizeCountryCode("de"))
        assertEquals("US", WifiSixGhzCountry.normalizeCountryCode(" us "))
        assertEquals("GB", WifiSixGhzCountry.normalizeCountryCode("Gb"))
    }

    @Test
    fun normalizeRejectsBlankWorldModeAndInvalidCodes() {
        assertNull(WifiSixGhzCountry.normalizeCountryCode(null))
        assertNull(WifiSixGhzCountry.normalizeCountryCode(""))
        assertNull(WifiSixGhzCountry.normalizeCountryCode("   "))
        assertNull(WifiSixGhzCountry.normalizeCountryCode("00"))
        assertNull(WifiSixGhzCountry.normalizeCountryCode("D"))
        assertNull(WifiSixGhzCountry.normalizeCountryCode("DEU"))
        assertNull(WifiSixGhzCountry.normalizeCountryCode("D1"))
    }

    @Test
    fun effectiveCountryCodeRespectsEnabledFlagAndDefaultFallback() {
        assertNull(WifiSixGhzCountry.effectiveCountryCode(false, "DE"))
        assertEquals("DE", WifiSixGhzCountry.effectiveCountryCode(true, null))
        assertEquals("DE", WifiSixGhzCountry.effectiveCountryCode(true, ""))
        assertEquals("DE", WifiSixGhzCountry.effectiveCountryCode(true, "00"))
        assertEquals("US", WifiSixGhzCountry.effectiveCountryCode(true, "us"))
    }

    @Test
    fun shellCommandGeneratesEnableAndDisableCommands() {
        assertEquals(
            "/system/bin/cmd wifi force-country-code enabled DE </dev/null 2>&1",
            WifiSixGhzCountry.shellCommand(true, null)
        )
        assertEquals(
            "/system/bin/cmd wifi force-country-code enabled US </dev/null 2>&1",
            WifiSixGhzCountry.shellCommand(true, "us")
        )
        assertEquals(
            "/system/bin/cmd wifi force-country-code disabled </dev/null 2>&1",
            WifiSixGhzCountry.shellCommand(false, "DE")
        )
    }

}
