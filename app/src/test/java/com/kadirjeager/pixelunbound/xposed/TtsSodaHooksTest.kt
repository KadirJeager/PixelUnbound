package com.kadirjeager.pixelunbound.xposed

import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class TtsSodaHooksTest {

    private fun buildSodaCoreConfig(
        lpDir: String,
        includeDiarization: Boolean = true,
        includeLangId: Boolean = true,
        includeMultilang: Boolean = true
    ): ByteArray {
        val recFields = mutableListOf(
            ProtoWire.Field(10, ProtoWire.VARINT, 1L),
            ProtoWire.Field(13, ProtoWire.LENGTH_DELIMITED, lpDir.toByteArray(Charsets.UTF_8))
        )
        if (includeLangId) {
            recFields.add(ProtoWire.Field(19, ProtoWire.LENGTH_DELIMITED, byteArrayOf(8, 1)))
        }
        if (includeDiarization) {
            recFields.add(ProtoWire.Field(22, ProtoWire.LENGTH_DELIMITED, byteArrayOf(8, 1, 16, 1)))
        }
        if (includeMultilang) {
            recFields.add(ProtoWire.Field(27, ProtoWire.LENGTH_DELIMITED, byteArrayOf(8, 2)))
        }
        val topFields = listOf(
            ProtoWire.Field(1, ProtoWire.LENGTH_DELIMITED, byteArrayOf(8, 16)),
            ProtoWire.Field(3, ProtoWire.LENGTH_DELIMITED, ProtoWire.encode(recFields))
        )
        return ProtoWire.encode(topFields)
    }

    @Test
    fun `prepareDiarizationConfig strips langId and multilang and redirects lpDir for Turkish`() {
        val raw = buildSodaCoreConfig(lpDir = "/data/tts/lp_tr")
        val rewritten = TtsSodaHooks.prepareDiarizationConfig(
            configBytes = raw,
            locale = Locale.forLanguageTag("tr-TR"),
            shadowLpProvider = { "/data/tts/no_backup/pixelunbound_diar_lp/lp_tr" }
        )

        assertNotNull(rewritten)
        val top = ProtoWire.parseOrNull(rewritten!!)!!
        val rec = ProtoWire.parseOrNull(top.first { it.number == 3 }.bytes)!!
        assertFalse(rec.any { it.number == 19 })
        assertFalse(rec.any { it.number == 27 })
        assertTrue(rec.any { it.number == 22 })
        assertEquals(
            "/data/tts/no_backup/pixelunbound_diar_lp/lp_tr",
            String(rec.first { it.number == 13 }.bytes, Charsets.UTF_8)
        )
    }

    @Test
    fun `prepareDiarizationConfig redirects lpDir even when langId and multilang are absent`() {
        val raw = buildSodaCoreConfig(
            lpDir = "/data/tts/lp_tr",
            includeDiarization = true,
            includeLangId = false,
            includeMultilang = false
        )
        val rewritten = TtsSodaHooks.prepareDiarizationConfig(
            configBytes = raw,
            locale = Locale.forLanguageTag("tr-TR"),
            shadowLpProvider = { "/data/tts/shadow/lp_tr" }
        )

        assertNotNull(rewritten)
        val rec = ProtoWire.parseOrNull(
            ProtoWire.parseOrNull(rewritten!!)!!.first { it.number == 3 }.bytes
        )!!
        assertEquals("/data/tts/shadow/lp_tr", String(rec.first { it.number == 13 }.bytes, Charsets.UTF_8))
    }

    @Test
    fun `prepareDiarizationConfig skips English locale and configs without diarization`() {
        val rawWithDiar = buildSodaCoreConfig(lpDir = "/data/tts/lp_en")
        assertNull(
            TtsSodaHooks.prepareDiarizationConfig(
                configBytes = rawWithDiar,
                locale = Locale.US,
                shadowLpProvider = { "/data/tts/shadow" }
            )
        )

        val rawNoDiar = buildSodaCoreConfig(lpDir = "/data/tts/lp_tr", includeDiarization = false)
        assertNull(
            TtsSodaHooks.prepareDiarizationConfig(
                configBytes = rawNoDiar,
                locale = Locale.forLanguageTag("tr-TR"),
                shadowLpProvider = { "/data/tts/shadow" }
            )
        )
    }

    @Test
    fun `rewriteMetadataForDiarization replaces locale with en-US and adds diarization capabilities`() {
        val original = ProtoWire.encode(
            listOf(
                ProtoWire.Field(1, ProtoWire.LENGTH_DELIMITED, "tr-TR".toByteArray(Charsets.UTF_8)),
                ProtoWire.Field(4, ProtoWire.VARINT, 3059L),
                ProtoWire.Field(16, ProtoWire.VARINT, 22L),
                ProtoWire.Field(16, ProtoWire.VARINT, 27L),
                ProtoWire.Field(16, ProtoWire.VARINT, 30L)
            )
        )

        val patched = TtsSodaHooks.rewriteMetadataForDiarization(original)
        assertNotNull(patched)
        val fields = ProtoWire.parseOrNull(patched!!)!!
        assertEquals("en-US", String(fields.first { it.number == 1 }.bytes, Charsets.UTF_8))
        assertEquals(3059L, fields.first { it.number == 4 }.value)
        val caps = fields.filter { it.number == 16 }.map { it.value as Long }
        assertEquals(listOf(22L, 27L, 30L, 32L), caps)
    }
}
