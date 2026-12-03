package com.kadirjeager.pixelunbound.model.phone

import com.kadirjeager.pixelunbound.model.FlagPackage
import com.kadirjeager.pixelunbound.xposed.PhoneHooks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneFlagTest {

    @Test
    fun resolvesFermatConfidenceThresholdFlagsInDirectBootPackage() {
        assertEquals(
            PhoneFlag.FERMAT_SUMMARY_LOW_CONFIDENCE_THRESHOLD,
            PhoneFlag.getOrNull(FlagPackage.DIALER_DIRECTBOOT.packageName, "45741150")
        )
        assertEquals(
            PhoneFlag.FERMAT_LOW_CONFIDENCE_UTTERANCES_THRESHOLD,
            PhoneFlag.getOrNull(FlagPackage.DIALER_DIRECTBOOT.packageName, "45741151")
        )
        assertFalse(PhoneFlag.FERMAT_SUMMARY_LOW_CONFIDENCE_THRESHOLD.isPcsManaged)
        assertFalse(PhoneFlag.FERMAT_LOW_CONFIDENCE_UTTERANCES_THRESHOLD.isPcsManaged)
    }

    @Test
    fun numericFermatThresholdFlagsDoNotMatchOtherPackages() {
        assertNull(PhoneFlag.getOrNull(FlagPackage.DIALER.packageName, "45741150"))
        assertNull(PhoneFlag.getOrNull(FlagPackage.DIALER.packageName, "45741151"))
    }

    @Test
    fun fermatBypassThresholdExceedsUnitRatio() {
        assertTrue(PhoneHooks.FERMAT_BYPASS_CONFIDENCE_THRESHOLD > 1.0)
    }

    @Test
    fun resolvesDialer248GacsFlagsInDirectBootPackage() {
        assertEquals(
            PhoneFlag.DOBBY_GACS_MANUAL_PROMPT,
            PhoneFlag.getOrNull(FlagPackage.DIALER_DIRECTBOOT.packageName, "45839370")
        )
        assertEquals(
            PhoneFlag.DOBBY_GACS_FALLBACK_TO_NGCS,
            PhoneFlag.getOrNull(FlagPackage.DIALER_DIRECTBOOT.packageName, "45882673")
        )
        assertFalse(PhoneFlag.DOBBY_GACS_MANUAL_PROMPT.isPcsManaged)
        assertFalse(PhoneFlag.DOBBY_GACS_FALLBACK_TO_NGCS.isPcsManaged)
    }

}
