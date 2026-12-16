package com.kadirjeager.pixelunbound.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermometerBtsTest {

    @Test
    fun shouldForceBtsEnabledMatchesOnlyBtsDeviceConfigFlag() {
        assertTrue(
            ThermometerBts.shouldForceBtsEnabled(
                "device_personalization_services",
                "Thermometer__bts_enabled"
            )
        )
        assertFalse(
            ThermometerBts.shouldForceBtsEnabled(
                "device_personalization_services",
                "Thermometer__otsv2_enabled"
            )
        )
        assertFalse(
            ThermometerBts.shouldForceBtsEnabled(
                "other_namespace",
                "Thermometer__bts_enabled"
            )
        )
        assertFalse(ThermometerBts.shouldForceBtsEnabled(null, null))
    }

    @Test
    fun patchThermometerPrefsCreatesValidXmlWhenMissing() {
        val xml = ThermometerBts.patchThermometerPrefsXml(null, true)
        assertTrue(xml.contains("""<boolean name="is_bts_activated" value="true" />"""))
        assertTrue(xml.contains("<map>"))
        assertTrue(xml.contains("</map>"))
    }

    @Test
    fun patchThermometerPrefsReplacesExistingValueAndPreservesOtherKeys() {
        val original = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
                <boolean name="is_bts_activated" value="false" />
                <int name="other_pref" value="3" />
            </map>
        """.trimIndent()

        val enabled = ThermometerBts.patchThermometerPrefsXml(original, true)
        assertTrue(enabled.contains("""<boolean name="is_bts_activated" value="true" />"""))
        assertFalse(enabled.contains("""value="false""""))
        assertTrue(enabled.contains("""<int name="other_pref" value="3" />"""))

        val disabled = ThermometerBts.patchThermometerPrefsXml(enabled, false)
        assertTrue(disabled.contains("""<boolean name="is_bts_activated" value="false" />"""))
        assertTrue(disabled.contains("""<int name="other_pref" value="3" />"""))
    }

    @Test
    fun patchThermometerPrefsHandlesEmptySelfClosingMap() {
        val original = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map />"
        val updated = ThermometerBts.patchThermometerPrefsXml(original, true)
        assertEquals(
            "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <boolean name=\"is_bts_activated\" value=\"true\" />\n</map>\n",
            updated
        )
    }

}
