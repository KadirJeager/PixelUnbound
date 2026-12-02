package com.kadirjeager.pixelunbound.aicore

import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.Field
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.VARINT
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RecorderSummaryFeatureTest {

    private val nanoV4Template = "<ctrl99>system\n" +
        "Summarize the transcript into concise bullet points.<ctrl100>\n" +
        "<ctrl99>user\n%1\$s\n\n" +
        "Summarize the transcript in %2\$d bullet points. Begin each bullet point with a \"-\"." +
        "<ctrl100>\n" +
        "<ctrl99>model\n"

    private fun bytes(text: String) = text.toByteArray(Charsets.UTF_8)
    private fun message(vararg fields: Field) = ProtoWire.encode(fields.toList())
    private fun child(number: Int, vararg fields: Field) = Field(number, LENGTH_DELIMITED, message(*fields))
    private fun string(number: Int, text: String) = Field(number, LENGTH_DELIMITED, bytes(text))

    private fun feature(
        id: Long,
        template: String = nanoV4Template,
        adapter: Boolean = false,
        includeBaseModel: Boolean = true,
        includeModelField: Boolean = true
    ): ByteArray {
        val modelFiles = listOfNotNull(
            string(2, "v4"),
            if (adapter) string(3, "recorder_lora.binarypb") else null,
            if (includeBaseModel) string(4, "nano-v4-full") else null
        ).toTypedArray()
        return message(
            *listOfNotNull(
                Field(1, VARINT, id),
                string(2, "Recorder Summarization"),
                if (includeModelField) child(3, child(10, *modelFiles), Field(11, VARINT, 9L)) else null,
                child(8, string(1, template), Field(2, VARINT, 3L)),
                string(9, "com.google.android.apps.recorder")
            ).toTypedArray()
        )
    }

    private fun experiment(vararg features: ByteArray) =
        ProtoWire.encode(features.mapIndexed { index, it -> Field(if (index == 0) 1 else 2, LENGTH_DELIMITED, it) })

    private fun fields(bytes: ByteArray) = ProtoWire.parse(bytes)
    private fun sub(bytes: ByteArray, number: Int) = fields(bytes).first { it.number == number }.bytes
    private fun templateOf(featureBytes: ByteArray) = String(sub(sub(featureBytes, 8), 1), Charsets.UTF_8)

    @Test
    fun `nano v4 feature without lora adapter keeps model untouched and updates prompt`() {
        val originalV2 = feature(RecorderSummaryFeature.FEATURE_ID_V2, adapter = false, includeBaseModel = false)
        val rewritten = RecorderSummaryFeature.rewrite(experiment(originalV2), "Turkish")!!
        val updatedFeature = sub(rewritten, 1)

        // Exact model bytes preserved (no model.10.3 and no model.10.4 required)
        assertArrayEquals(sub(originalV2, 3), sub(updatedFeature, 3))
        assertEquals("com.google.android.apps.recorder", String(sub(updatedFeature, 9), Charsets.UTF_8))
        assertEquals(3L, fields(sub(updatedFeature, 8)).first { it.number == 2 }.value)

        val updatedPrompt = templateOf(updatedFeature)
        assertEquals(1, Regex("%1\\\$s").findAll(updatedPrompt).count())
        assertEquals(1, Regex("%2\\\$d").findAll(updatedPrompt).count())
        assertTrue(updatedPrompt.startsWith("<ctrl99>system\n"))
        assertTrue(updatedPrompt.endsWith("<ctrl100>\n<ctrl99>model\n"))
        assertTrue(
            updatedPrompt.contains(
                "Begin each bullet point with a \"-\". " +
                    "Write the summary in the same language as the transcript. " +
                    "If the transcript is in Turkish, write natural, fluent and grammatical Turkish." +
                    "<ctrl100>"
            )
        )
    }

    @Test
    fun `feature with lora adapter strips model_10_3 and preserves model_10_4`() {
        val originalV1 = feature(RecorderSummaryFeature.FEATURE_ID_V1, adapter = true, includeBaseModel = true)
        val rewritten = RecorderSummaryFeature.rewrite(experiment(originalV1), "Turkish")!!
        val updatedFeature = sub(rewritten, 1)
        val files = fields(sub(sub(updatedFeature, 3), 10))
        assertEquals(listOf(2, 4), files.map { it.number })
        assertEquals("nano-v4-full", String(files.last().bytes, Charsets.UTF_8))
        assertEquals(9L, fields(sub(updatedFeature, 3)).first { it.number == 11 }.value)
        assertTrue(templateOf(updatedFeature).contains("Write the summary in the same language as the transcript."))
    }

    @Test
    fun `both feature 102 and 202 are rewritten while unrelated features stay untouched`() {
        val f215 = feature(215L)
        val f250 = feature(250L)
        val f208 = feature(208L)
        val f102 = feature(RecorderSummaryFeature.FEATURE_ID_V1, adapter = false)
        val f202 = feature(RecorderSummaryFeature.FEATURE_ID_V2, adapter = false)

        val rewritten = RecorderSummaryFeature.rewrite(experiment(f215, f102, f250, f202, f208), "German")!!
        val parsed = fields(rewritten)
        assertArrayEquals(f215, parsed[0].bytes)
        assertTrue(templateOf(parsed[1].bytes).contains("German"))
        assertArrayEquals(f250, parsed[2].bytes)
        assertTrue(templateOf(parsed[3].bytes).contains("German"))
        assertArrayEquals(f208, parsed[4].bytes)

        assertNull(RecorderSummaryFeature.rewrite(experiment(f215, f250, f208), "German"))
    }

    @Test
    fun `idempotent on rewritten proto and pre-tagged templates`() {
        val proto = experiment(feature(RecorderSummaryFeature.FEATURE_ID_V2, adapter = false))
        val once = RecorderSummaryFeature.rewrite(proto, "Turkish")!!
        assertNull(RecorderSummaryFeature.rewrite(once, "Turkish"))
        assertNull(RecorderSummaryFeature.rewrite(once, "German"))

        val preTagged = feature(
            RecorderSummaryFeature.FEATURE_ID_V1,
            template = "<ctrl99>user\n%1\$s\nSummarize in %2\$d bullets. Write the summary in French.<ctrl100>\n<ctrl99>model\n"
        )
        assertNull(RecorderSummaryFeature.rewrite(experiment(preTagged), "Turkish"))
    }

    @Test
    fun `inserts before ctrl100 when bullet anchor is absent and keeps placeholders`() {
        val templateNoAnchor = "<ctrl99>system\nBe concise.<ctrl100>\n" +
            "<ctrl99>user\n%1\$s\nProvide %2\$d bullet points.<ctrl100>\n<ctrl99>model\n"
        val rewritten = RecorderSummaryFeature.rewrite(
            experiment(feature(RecorderSummaryFeature.FEATURE_ID_V2, template = templateNoAnchor)),
            null
        )!!
        val updatedPrompt = templateOf(sub(rewritten, 1))
        assertEquals(1, Regex("%1\\\$s").findAll(updatedPrompt).count())
        assertEquals(1, Regex("%2\\\$d").findAll(updatedPrompt).count())
        assertTrue(updatedPrompt.contains("<ctrl99>system\nBe concise.<ctrl100>"))
        assertTrue(
            updatedPrompt.contains(
                "Provide %2\$d bullet points. Write the summary in the same language as the transcript.<ctrl100>\n<ctrl99>model\n"
            )
        )
        assertFalse(updatedPrompt.contains("If the transcript is in"))
    }

    @Test
    fun `empty or unrecognized template falls back to full Nano v4 system and user prompt`() {
        for (raw in listOf("", "Summarize this audio")) {
            val proto = experiment(feature(RecorderSummaryFeature.FEATURE_ID_V2, template = raw, includeModelField = false))
            val rewritten = RecorderSummaryFeature.rewrite(proto, "Turkish")!!
            val updatedPrompt = templateOf(sub(rewritten, 1))
            assertTrue(updatedPrompt.startsWith("<ctrl99>system\n"))
            assertTrue(updatedPrompt.contains("<ctrl100>\n<ctrl99>user\n%1\$s\n"))
            assertTrue(updatedPrompt.contains("%2\$d"))
            assertTrue(updatedPrompt.contains("Begin each bullet point with a \"-\"."))
            assertTrue(updatedPrompt.contains("Write the summary in the same language as the transcript."))
            assertTrue(updatedPrompt.contains("If the transcript is in Turkish, write natural, fluent and grammatical Turkish."))
            assertTrue(updatedPrompt.endsWith("<ctrl100>\n<ctrl99>model\n"))
            // Re-running on the generated fallback template is also idempotent.
            assertNull(RecorderSummaryFeature.rewrite(rewritten, "Turkish"))
        }
    }

    @Test
    fun `malformed bytes and invalid shapes safely return null`() {
        assertNull(RecorderSummaryFeature.rewrite(byteArrayOf(0x0a, 0x7f), "Turkish"))

        val noTemplate = message(Field(1, VARINT, RecorderSummaryFeature.FEATURE_ID_V2), child(8, Field(2, VARINT, 1L)))
        assertNull(RecorderSummaryFeature.rewrite(experiment(noTemplate), "Turkish"))

        val adapterWithoutBaseModel = message(
            Field(1, VARINT, RecorderSummaryFeature.FEATURE_ID_V2),
            child(3, child(10, string(3, "orphan_lora.binarypb"))),
            child(8, string(1, nanoV4Template))
        )
        assertNull(RecorderSummaryFeature.rewrite(experiment(adapterWithoutBaseModel), "Turkish"))

        val invalidUtf8Config = message(
            Field(1, VARINT, RecorderSummaryFeature.FEATURE_ID_V2),
            child(8, Field(1, LENGTH_DELIMITED, byteArrayOf(0xFF.toByte(), 0xFE.toByte())))
        )
        assertNull(RecorderSummaryFeature.rewrite(experiment(invalidUtf8Config), "Turkish"))
    }

    @Test
    fun `languageName resolves non-English locales and omits English or root`() {
        assertEquals("Turkish", RecorderSummaryFeature.languageName(Locale.forLanguageTag("tr-TR")))
        assertEquals("German", RecorderSummaryFeature.languageName(Locale.GERMANY))
        assertNull(RecorderSummaryFeature.languageName(Locale.US))
        assertNull(RecorderSummaryFeature.languageName(Locale.ENGLISH))
        assertNull(RecorderSummaryFeature.languageName(Locale.ROOT))
    }

}
