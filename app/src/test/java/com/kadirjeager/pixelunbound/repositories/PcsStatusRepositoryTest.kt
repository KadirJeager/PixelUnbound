package com.kadirjeager.pixelunbound.repositories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcsStatusRepositoryTest {

    @Test
    fun `parses enabled phone features and synced manifests`() {
        val xml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
                <boolean name="phone_dobby_enabled" value="true" />
                <boolean name="phone_atlas_enabled" value="true" />
                <boolean name="phone_xatu_enabled" value="false" />
                <boolean name="phone_fermat_enabled" value="true" />
                <string name="phone_dobby_url">aHR0cHM6Ly9leGFtcGxlLmNvbQ==</string>
                <string name="phone_dobby_duplex_files">Cg==</string>
                <string name="phone_atlas_models">   </string>
                <string name="phone_xatu_models"></string>
                <string name="unrelated_key">abc</string>
            </map>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val parsed = PcsPreferencesParser.parse(xml)

        assertEquals(
            setOf(PcsPhoneFeature.DOBBY, PcsPhoneFeature.ATLAS, PcsPhoneFeature.FERMAT),
            parsed.enabledPhoneFeatures
        )
        assertEquals(
            setOf("phone_dobby_url", "phone_dobby_duplex_files"),
            parsed.syncedPhoneManifests
        )
    }

    @Test
    fun `empty preferences return empty sets`() {
        val parsed = PcsPreferencesParser.parse(ByteArray(0))
        assertTrue(parsed.enabledPhoneFeatures.isEmpty())
        assertTrue(parsed.syncedPhoneManifests.isEmpty())
    }

    @Test
    fun `handles all supported phone feature keys`() {
        val entries = PcsPhoneFeature.entries.joinToString("\n") {
            """<boolean name="${it.prefKey}" value="true" />"""
        }
        val xml = "<map>\n$entries\n</map>".toByteArray(Charsets.UTF_8)
        val parsed = PcsPreferencesParser.parse(xml)
        assertEquals(PcsPhoneFeature.entries.toSet(), parsed.enabledPhoneFeatures)
    }

    @Test
    fun `setBoolean updates existing flag and preserves unrelated entries`() {
        val original = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
                <boolean name="phone_dobby_enabled" value="false" />
                <boolean name="phone_atlas_enabled" value="true" />
                <string name="phone_dobby_url">aHR0cHM6Ly9leGFtcGxlLmNvbQ==</string>
            </map>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val enabledXml = PcsPreferencesParser.setBoolean(original, PcsPhoneFeature.DOBBY.prefKey, true)
        val afterEnable = PcsPreferencesParser.parse(enabledXml)
        assertEquals(
            setOf(PcsPhoneFeature.DOBBY, PcsPhoneFeature.ATLAS),
            afterEnable.enabledPhoneFeatures
        )
        assertEquals(setOf("phone_dobby_url"), afterEnable.syncedPhoneManifests)

        val disabledXml = PcsPreferencesParser.setBoolean(enabledXml, PcsPhoneFeature.ATLAS.prefKey, false)
        val afterDisable = PcsPreferencesParser.parse(disabledXml)
        assertEquals(setOf(PcsPhoneFeature.DOBBY), afterDisable.enabledPhoneFeatures)
        assertEquals(setOf("phone_dobby_url"), afterDisable.syncedPhoneManifests)
    }

    @Test
    fun `setBoolean creates valid map from empty bytes and appends new key`() {
        val created = PcsPreferencesParser.setBoolean(ByteArray(0), PcsPhoneFeature.FERMAT.prefKey, true)
        val firstParse = PcsPreferencesParser.parse(created)
        assertEquals(setOf(PcsPhoneFeature.FERMAT), firstParse.enabledPhoneFeatures)

        val appended = PcsPreferencesParser.setBoolean(created, PcsPhoneFeature.SHARPIE.prefKey, true)
        val secondParse = PcsPreferencesParser.parse(appended)
        assertEquals(
            setOf(PcsPhoneFeature.FERMAT, PcsPhoneFeature.SHARPIE),
            secondParse.enabledPhoneFeatures
        )
    }

}
