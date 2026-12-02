package com.kadirjeager.pixelunbound.recorder

import com.kadirjeager.pixelunbound.recorder.RecorderFlags.FeatureConfig
import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.Field
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.VARINT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RecorderFlagsTest {

    private fun stringListProto(vararg entries: String): ByteArray = ProtoWire.encode(
        entries.map { Field(RecorderFlags.STRING_LIST_FIELD, LENGTH_DELIMITED, it.toByteArray(Charsets.UTF_8)) }
    )

    private fun stringListEntries(bytes: ByteArray, fieldNumber: Int = RecorderFlags.STRING_LIST_FIELD): List<String> =
        ProtoWire.parse(bytes)
            .filter { it.number == fieldNumber && it.wireType == LENGTH_DELIMITED }
            .map { String(it.bytes, Charsets.UTF_8) }

    @Test
    fun `feature config tracks whether any feature is enabled`() {
        assertFalse(FeatureConfig().anyEnabled)
        assertTrue(FeatureConfig(transcription = true).anyEnabled)
        assertTrue(FeatureConfig(summarization = true).anyEnabled)
        assertTrue(FeatureConfig(speakerLabels = true).anyEnabled)
        assertTrue(FeatureConfig(clearVoice = true).anyEnabled)
    }

    @Test
    fun `locale formatters strip extensions and reject undetermined locales`() {
        assertEquals("tr-TR", RecorderFlags.formatLanguageTag(Locale.forLanguageTag("tr-TR")))
        assertEquals("pl-PL", RecorderFlags.formatLanguageTag(Locale.forLanguageTag("pl-PL-u-fw-mon")))
        assertEquals("tr", RecorderFlags.formatLanguageCode(Locale.forLanguageTag("tr-TR")))
        assertEquals("pl", RecorderFlags.formatLanguageCode(Locale.forLanguageTag("pl-PL-u-fw-mon")))
        assertNull(RecorderFlags.formatLanguageTag(Locale.ROOT))
        assertNull(RecorderFlags.formatLanguageCode(Locale.ROOT))
    }

    @Test
    fun `transcription flags resolve SODA entries without touching other feature groups`() {
        val config = FeatureConfig(transcription = true)
        val tr = Locale.forLanguageTag("tr-TR")

        assertEquals(listOf("tr-TR:7000"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SODA_TPU_OFFLOAD, config, tr))
        assertEquals(listOf("tr-TR:5000"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SODA_LARGE_PLUS_MEDIUM, config, tr))
        assertEquals(listOf("tr-TR:3000"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SODA_MEDIUM, config, tr))
        assertEquals(listOf("tr-TR"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SODA_ALLOWED_LANGUAGE_RANGES, config, tr))
        assertEquals(listOf("tr-TR"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_EXPANDED_LANG_ID_LANGUAGES, config, tr))
        assertTrue(RecorderFlags.shouldRewriteProto45725480(RecorderFlags.PROTO_45725480, config))

        assertNull(RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SUMMARIZATION, config))
        assertNull(RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SPEAKER_LABELS, config))
        assertNull(RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_CLEAR_VOICE, config))
        assertEquals(emptyList<String>(), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SPEAKER_LABELS_TPU_OFFLOAD, config, tr))
    }

    @Test
    fun `summarization flags resolve booleans, language codes, and Google lauguages typo`() {
        val config = FeatureConfig(summarization = true)
        val tr = Locale.forLanguageTag("tr-TR")

        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SUMMARIZATION, config))
        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SUMMARIZATION_V2, config))
        assertEquals(listOf("tr"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SPSM_LANGUAGES, config, tr))
        assertEquals(
            "Experiment__spsm_lauguages_configuration",
            RecorderFlags.FLAG_SPSM_LANGUAGES_CONFIGURATION
        )
        assertEquals(
            listOf("tr:50:2147483647"),
            RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SPSM_LANGUAGES_CONFIGURATION, config, tr)
        )
        assertEquals(listOf("tr:10:3600"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SUMMARIZATION_V2_LANGUAGES, config, tr))
        assertEquals(listOf("tr:10:3600"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_ARATEA_LANGUAGES, config, tr))

        assertNull(RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SPEAKER_LABELS, config))
        assertFalse(RecorderFlags.shouldRewriteProto45725480(RecorderFlags.PROTO_45725480, config))
    }

    @Test
    fun `speaker labels flags resolve all five booleans and SODA diarization ranges`() {
        val config = FeatureConfig(speakerLabels = true)
        val tr = Locale.forLanguageTag("tr-TR")

        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SPEAKER_LABELS, config))
        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SPEAKER_LABEL_V2, config))
        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SPEAKER_LABELS_EDITING, config))
        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SPEAKER_LABELS_EDITING_IN_PLAYBACK, config))
        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_ALLOW_SPEAKER_LABELS_WITH_TTS, config))

        assertEquals(listOf("tr-TR:7000:8999"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SPEAKER_LABELS_TPU_OFFLOAD, config, tr))
        assertEquals(listOf("tr-TR:3000"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SCD_MEDIUM, config, tr))
        assertEquals(listOf("tr-TR:7000"), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SCD_TPU_OFFLOAD, config, tr))

        assertNull(RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_CLEAR_VOICE, config))
    }

    @Test
    fun `clear voice flags resolve 45631137 and 45665989 booleans only`() {
        val config = FeatureConfig(clearVoice = true)
        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_CLEAR_VOICE, config))
        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_AUTO_CLEAR_VOICE, config))
        assertNull(RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SUMMARIZATION, config))
        assertEquals(emptyList<String>(), RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SODA_TPU_OFFLOAD, config, Locale.forLanguageTag("tr-TR")))
    }

    @Test
    fun `addStringListEntries is idempotent and avoids tag-version prefix collisions`() {
        val served = stringListProto("en-US:7017", "de-DE:7008")
        val updated = RecorderFlags.addStringListEntries(served, listOf("tr-TR:7000"))
        assertNotNull(updated)
        assertEquals(listOf("en-US:7017", "de-DE:7008", "tr-TR:7000"), stringListEntries(updated!!))

        // Idempotent when called again on updated payload.
        assertNull(RecorderFlags.addStringListEntries(updated, listOf("tr-TR:7000")))

        // Does not collide with existing higher server version or bare tag.
        assertNull(RecorderFlags.addStringListEntries(stringListProto("tr-TR:7055"), listOf("tr-TR:7000")))
        assertNull(RecorderFlags.addStringListEntries(stringListProto("tr-TR"), listOf("tr-TR:7000")))
        assertNull(RecorderFlags.addStringListEntries(stringListProto("tr-TR:7000"), listOf("tr-TR")))

        // "en:10:3600" must NOT be blocked by "en-US:10:3600", but MUST be blocked by "en:200:2230".
        val enUsOnly = stringListProto("en-US:10:3600")
        val withEn = RecorderFlags.addStringListEntries(enUsOnly, listOf("en:10:3600"))
        assertEquals(listOf("en-US:10:3600", "en:10:3600"), stringListEntries(withEn!!))
        assertNull(RecorderFlags.addStringListEntries(stringListProto("en:200:2230"), listOf("en:50:2147483647")))
    }

    @Test
    fun `addStringListEntries handles empty and malformed payloads safely while keeping other fields`() {
        val withExtraField = ProtoWire.encode(
            listOf(
                Field(RecorderFlags.STRING_LIST_FIELD, LENGTH_DELIMITED, "en-US:7017".toByteArray()),
                Field(2, VARINT, 42L)
            )
        )
        val updated = RecorderFlags.addStringListEntries(withExtraField, listOf("tr-TR:7000"))!!
        val parsed = ProtoWire.parse(updated)
        assertEquals(42L, parsed.single { it.number == 2 }.value)
        assertEquals(listOf("en-US:7017", "tr-TR:7000"), stringListEntries(updated))

        assertEquals(listOf("tr:10:3600"), stringListEntries(RecorderFlags.addStringListEntries(ByteArray(0), listOf("tr:10:3600"))!!))
        assertNull(RecorderFlags.addStringListEntries(byteArrayOf(0x00), listOf("tr:10:3600")))
        assertNull(RecorderFlags.addStringListEntries(withExtraField, emptyList()))
    }

    @Test
    fun `rewriteProto45725480 adds field 6 tag and preserves all other fields byte-for-byte`() {
        val originalFields = listOf(
            Field(2, VARINT, 210585503L),
            Field(5, VARINT, 288L),
            Field(6, LENGTH_DELIMITED, "en-US".toByteArray(Charsets.UTF_8)),
            Field(6, LENGTH_DELIMITED, "en-IN".toByteArray(Charsets.UTF_8))
        )
        val originalBytes = ProtoWire.encode(originalFields)

        val rewritten = RecorderFlags.rewriteProto45725480(originalBytes, "tr-TR")
        assertNotNull(rewritten)
        val parsed = ProtoWire.parse(rewritten!!)
        assertEquals(210585503L, parsed.single { it.number == 2 }.value)
        assertEquals(288L, parsed.single { it.number == 5 }.value)
        assertEquals(listOf("en-US", "en-IN", "tr-TR"), stringListEntries(rewritten, RecorderFlags.PROTO_45725480_LANGUAGES_FIELD))

        // Idempotency and existing tag checks
        assertNull(RecorderFlags.rewriteProto45725480(rewritten, "tr-TR"))
        assertNull(RecorderFlags.rewriteProto45725480(originalBytes, "en-US"))
        assertNull(RecorderFlags.rewriteProto45725480(originalBytes, "und"))
        assertNull(RecorderFlags.rewriteProto45725480(originalBytes, ""))
        assertNull(RecorderFlags.rewriteProto45725480(byteArrayOf(0x00), "tr-TR"))
    }

    @Test
    fun `turkish vs english behavior preserves existing English defaults while enabling Turkish`() {
        val allEnabled = FeatureConfig(
            transcription = true,
            summarization = true,
            speakerLabels = true,
            clearVoice = true
        )
        val tr = Locale.forLanguageTag("tr-TR")
        val enUs = Locale.US

        val defaultTpu = stringListProto("en-US:7017", "de-DE:7008")
        val defaultSpsmConfig = stringListProto("en:200:2230")
        val defaultV2 = stringListProto("en:10:3600")
        val emptyAratea = ByteArray(0)
        val defaultSpeakerTpu = stringListProto("en-US:7030:8999")
        val default45725480 = ProtoWire.encode(
            listOf(
                Field(2, VARINT, 210585503L),
                Field(5, VARINT, 288L),
                Field(6, LENGTH_DELIMITED, "en-US".toByteArray()),
                Field(6, LENGTH_DELIMITED, "en-IN".toByteArray())
            )
        )

        // Turkish adds entries to every list flag and 45725480.
        assertNotNull(RecorderFlags.addStringListEntries(defaultTpu, RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SODA_TPU_OFFLOAD, allEnabled, tr)))
        assertNotNull(RecorderFlags.addStringListEntries(defaultSpsmConfig, RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SPSM_LANGUAGES_CONFIGURATION, allEnabled, tr)))
        assertNotNull(RecorderFlags.addStringListEntries(defaultV2, RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SUMMARIZATION_V2_LANGUAGES, allEnabled, tr)))
        assertNotNull(RecorderFlags.addStringListEntries(emptyAratea, RecorderFlags.listEntriesFor(RecorderFlags.FLAG_ARATEA_LANGUAGES, allEnabled, tr)))
        assertNotNull(RecorderFlags.addStringListEntries(defaultSpeakerTpu, RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SPEAKER_LABELS_TPU_OFFLOAD, allEnabled, tr)))
        assertNotNull(RecorderFlags.rewriteProto45725480(default45725480, RecorderFlags.formatLanguageTag(tr)!!))

        // English leaves server defaults containing en-US / en untouched, while boolean gates and empty Aratea still activate.
        assertNull(RecorderFlags.addStringListEntries(defaultTpu, RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SODA_TPU_OFFLOAD, allEnabled, enUs)))
        assertNull(RecorderFlags.addStringListEntries(defaultSpsmConfig, RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SPSM_LANGUAGES_CONFIGURATION, allEnabled, enUs)))
        assertNull(RecorderFlags.addStringListEntries(defaultV2, RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SUMMARIZATION_V2_LANGUAGES, allEnabled, enUs)))
        assertNull(RecorderFlags.addStringListEntries(defaultSpeakerTpu, RecorderFlags.listEntriesFor(RecorderFlags.FLAG_SPEAKER_LABELS_TPU_OFFLOAD, allEnabled, enUs)))
        assertNull(RecorderFlags.rewriteProto45725480(default45725480, RecorderFlags.formatLanguageTag(enUs)!!))
        assertEquals(
            listOf("en:10:3600"),
            stringListEntries(RecorderFlags.addStringListEntries(emptyAratea, RecorderFlags.listEntriesFor(RecorderFlags.FLAG_ARATEA_LANGUAGES, allEnabled, enUs))!!)
        )
        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_SUMMARIZATION, allEnabled))
        assertEquals(true, RecorderFlags.booleanOverride(RecorderFlags.FLAG_ENABLE_CLEAR_VOICE, allEnabled))
    }

}
