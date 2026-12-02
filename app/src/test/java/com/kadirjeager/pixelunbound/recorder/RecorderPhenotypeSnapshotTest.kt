package com.kadirjeager.pixelunbound.recorder

import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.Field
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.VARINT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RecorderPhenotypeSnapshotTest {

    private fun makeBoolFlag(name: String, value: Boolean): Field = Field(
        5,
        LENGTH_DELIMITED,
        ProtoWire.encode(
            listOf(
                Field(1, LENGTH_DELIMITED, name.toByteArray(Charsets.UTF_8)),
                Field(3, VARINT, if (value) 1L else 0L)
            )
        )
    )

    private fun makeBytesFlag(name: String, payload: ByteArray): Field = Field(
        5,
        LENGTH_DELIMITED,
        ProtoWire.encode(
            listOf(
                Field(1, LENGTH_DELIMITED, name.toByteArray(Charsets.UTF_8)),
                Field(6, LENGTH_DELIMITED, payload)
            )
        )
    )

    @Test
    fun `mutates boolean, StringListParam, and 45725480 flags and is idempotent`() {
        val sodaList = ProtoWire.encode(
            listOf(Field(1, LENGTH_DELIMITED, "en-US:7000".toByteArray(Charsets.UTF_8)))
        )
        val proto45725480 = ProtoWire.encode(
            listOf(
                Field(1, VARINT, 42L),
                Field(6, LENGTH_DELIMITED, "en-US".toByteArray(Charsets.UTF_8))
            )
        )
        val snapshot = ProtoWire.encode(
            listOf(
                Field(1, LENGTH_DELIMITED, "token".toByteArray(Charsets.UTF_8)),
                makeBoolFlag(RecorderFlags.FLAG_AUTO_CLEAR_VOICE, false),
                makeBytesFlag(RecorderFlags.FLAG_SODA_TPU_OFFLOAD, sodaList),
                makeBytesFlag(RecorderFlags.PROTO_45725480, proto45725480)
            )
        )

        val config = RecorderFlags.FeatureConfig(
            transcription = true,
            summarization = true,
            speakerLabels = true,
            clearVoice = true
        )
        val trLocale = Locale.forLanguageTag("tr-TR")

        val updated = RecorderPhenotypeSnapshot.apply(snapshot, config, trLocale)
        assertNotNull(updated)

        // Second pass must be idempotent (returns null because all overrides are already present)
        assertNull(RecorderPhenotypeSnapshot.apply(updated!!, config, trLocale))

        // Verify mutated entries
        val parsed = ProtoWire.parseOrNull(updated)!!
        val flagMap = parsed.filter { it.number == 5 }.associate { f ->
            val sub = ProtoWire.parseOrNull(f.bytes)!!
            val name = String(sub.first { it.number == 1 }.bytes, Charsets.UTF_8)
            name to sub
        }

        assertEquals(1L, flagMap[RecorderFlags.FLAG_AUTO_CLEAR_VOICE]!!.first { it.number == 3 }.value)

        val updatedSoda = ProtoWire.parseOrNull(
            flagMap[RecorderFlags.FLAG_SODA_TPU_OFFLOAD]!!.first { it.number == 6 }.bytes
        )!!.map { String(it.bytes, Charsets.UTF_8) }
        assertTrue("tr-TR:7000" in updatedSoda)
        assertTrue("en-US:7000" in updatedSoda)

        val updated45725480 = ProtoWire.parseOrNull(
            flagMap[RecorderFlags.PROTO_45725480]!!.first { it.number == 6 }.bytes
        )!!.filter { it.number == 6 }.map { String(it.bytes, Charsets.UTF_8) }
        assertTrue("tr-TR" in updated45725480)
        assertTrue("en-US" in updated45725480)
    }

    @Test
    fun `mutates GMS Phenotype v2 compressed snapshot and is idempotent`() {
        val sodaList = ProtoWire.encode(
            listOf(Field(1, LENGTH_DELIMITED, "en-US:7000".toByteArray(Charsets.UTF_8)))
        )
        val proto45725480 = ProtoWire.encode(
            listOf(
                Field(1, VARINT, 42L),
                Field(6, LENGTH_DELIMITED, "en-US".toByteArray(Charsets.UTF_8))
            )
        )

        fun writeVarint(out: java.io.ByteArrayOutputStream, value: Long) {
            var v = value
            while (true) {
                val b = (v and 0x7FL).toInt()
                v = v ushr 7
                if (v != 0L) out.write(b or 0x80) else { out.write(b); break }
            }
        }

        val rawTable = java.io.ByteArrayOutputStream().apply {
            writeVarint(this, 3L) // 3 flags
            // Flag 0: string-named bytes flag Experiment__soda_min_lp_versions_tpu_offload (type 5)
            val n0 = RecorderFlags.FLAG_SODA_TPU_OFFLOAD.toByteArray(Charsets.UTF_8)
            writeVarint(this, 5L)
            writeVarint(this, n0.size.toLong())
            write(n0)
            writeVarint(this, sodaList.size.toLong())
            write(sodaList)
            // Flag 1: numeric bool false 45665989 (delta=45665989, type=0)
            writeVarint(this, (45665989L shl 3) or 0L)
            // Flag 2: numeric bytes 45725480 (delta=45725480-45665989=59491, type=5)
            writeVarint(this, ((45725480L - 45665989L) shl 3) or 5L)
            writeVarint(this, proto45725480.size.toLong())
            write(proto45725480)
        }.toByteArray()

        val deflater = java.util.zip.Deflater(java.util.zip.Deflater.DEFAULT_COMPRESSION, true)
        deflater.setInput(rawTable)
        deflater.finish()
        val compOut = java.io.ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) compOut.write(buf, 0, n)
        }
        deflater.end()
        val compressed = compOut.toByteArray()

        val headerProto = "com.google.android.apps.recorder#com.google.android.apps.recorder".toByteArray(Charsets.UTF_8)
        val v2Snapshot = java.io.ByteArrayOutputStream().apply {
            write(byteArrayOf(1, 0, 0, 0, 0, 0, 0, 0))
            writeVarint(this, headerProto.size.toLong())
            write(headerProto)
            writeVarint(this, compressed.size.toLong())
            write(compressed)
        }.toByteArray()

        val config = RecorderFlags.FeatureConfig(
            transcription = true,
            summarization = true,
            speakerLabels = true,
            clearVoice = true
        )
        val trLocale = Locale.forLanguageTag("tr-TR")

        assertTrue(RecorderPhenotypeSnapshot.isGmsV2Snapshot(v2Snapshot))
        val updated = RecorderPhenotypeSnapshot.apply(v2Snapshot, config, trLocale)
        assertNotNull(updated)
        assertTrue(RecorderPhenotypeSnapshot.isGmsV2Snapshot(updated!!))
        assertNull(RecorderPhenotypeSnapshot.apply(updated, config, trLocale))
    }

}
