package com.kadirjeager.pixelunbound.xposed

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class OnDeviceSpeechSupportTest {

    @Test
    fun `matchesLocale accepts exact language and country regardless of case`() {
        val tr = Locale.forLanguageTag("tr-TR")
        assertTrue(OnDeviceSpeechSupport.matchesLocale("tr-TR", tr))
        assertTrue(OnDeviceSpeechSupport.matchesLocale("tr-tr", tr))
        assertTrue(OnDeviceSpeechSupport.matchesLocale("tr", tr))
    }

    @Test
    fun `matchesLocale rejects mismatched language or country`() {
        val tr = Locale.forLanguageTag("tr-TR")
        assertFalse(OnDeviceSpeechSupport.matchesLocale("en-US", tr))
        assertFalse(OnDeviceSpeechSupport.matchesLocale("tr-CY", tr))
        assertFalse(OnDeviceSpeechSupport.matchesLocale("", tr))
    }

}
