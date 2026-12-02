package com.kadirjeager.pixelunbound.model.phone

import com.kadirjeager.pixelunbound.repositories.SettingsRepository.CallScreenMode
import com.kadirjeager.pixelunbound.repositories.SettingsRepository.SharpieCountryMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneSettingsTest {

    private val settings = PhoneSettings()

    @Test
    fun defaultsKeepClassicCallScreenAndAllowUnsupportedCountries() {
        assertEquals(CallScreenMode.DUPLEX, settings.callScreenMode)
        assertEquals(CallScreenMode.DUPLEX, settings.effectiveCallScreenMode)
        assertEquals(true, settings.getSharpieCountryOverride("CN"))
        assertEquals(true, settings.getSharpieCountryOverride("US"))
        assertTrue(settings.disclaimerCountryFallback)
        assertTrue(settings.callRecordingBeep)
        assertTrue(settings.extraFeatureGates)
        assertTrue(settings.fermatModeFix)
        assertTrue(settings.xatuAllowMetered)
        assertFalse(settings.dobbyPhoneLanguage)
    }

    @Test
    fun dobbyPhoneLanguageForcesAgenticCallScreenMode() {
        assertEquals(
            CallScreenMode.FORCE_AGENTIC,
            settings.copy(callScreenMode = CallScreenMode.DUPLEX, dobbyPhoneLanguage = true)
                .effectiveCallScreenMode
        )
        assertEquals(
            CallScreenMode.FORCE_AGENTIC,
            settings.copy(callScreenMode = CallScreenMode.DIALER_DEFAULT, dobbyPhoneLanguage = true)
                .effectiveCallScreenMode
        )
        assertEquals(
            CallScreenMode.DIALER_DEFAULT,
            settings.copy(callScreenMode = CallScreenMode.DIALER_DEFAULT, dobbyPhoneLanguage = false)
                .effectiveCallScreenMode
        )
    }

    @Test
    fun dialerDefaultLeavesBothAllowedAndUnsupportedCountriesAlone() {
        val defaults = settings.copy(sharpieCountryMode = SharpieCountryMode.DIALER_DEFAULT)
        assertNull(defaults.getSharpieCountryOverride("US"))
        assertNull(defaults.getSharpieCountryOverride("CN"))
    }

    @Test
    fun selectedCountryMatchesTheRequestedCountryCaseInsensitively() {
        val selected = settings.copy(
            sharpieCountryMode = SharpieCountryMode.FORCE_COUNTRY,
            sharpieCountry = "GB"
        )
        assertEquals(true, selected.getSharpieCountryOverride("GB"))
        assertEquals(true, selected.getSharpieCountryOverride("gb"))
        assertEquals(false, selected.getSharpieCountryOverride("US"))
        assertEquals(false, selected.getSharpieCountryOverride("CN"))
        assertEquals(false, selected.getSharpieCountryOverride(""))
    }

}
