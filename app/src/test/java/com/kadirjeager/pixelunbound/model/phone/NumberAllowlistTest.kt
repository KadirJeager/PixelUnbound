package com.kadirjeager.pixelunbound.model.phone

import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.Field
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class NumberAllowlistTest {

    private fun list(vararg entries: String) =
        ProtoWire.encode(entries.map { Field(1, LENGTH_DELIMITED, it.toByteArray()) })

    private fun entries(bytes: ByteArray) = ProtoWire.parse(bytes).map { String(it.bytes) }

    @Test
    fun `every number of the country and short codes are added`() {
        val server = list("US_+1800", "GB_+44800")
        assertEquals(
            listOf("US_+1800", "GB_+44800", "TR_", "_"),
            entries(NumberAllowlist.withEveryNumber(server, "tr"))
        )
    }

    @Test
    fun `empty allowlist`() {
        assertEquals(
            listOf("TR_", "_"),
            entries(NumberAllowlist.withEveryNumber(ByteArray(0), "TR"))
        )
    }

    @Test
    fun `allowlist already listing country adds missing short-code entry`() {
        val server = list("TR_")
        assertEquals(
            listOf("TR_", "_"),
            entries(NumberAllowlist.withEveryNumber(server, "TR"))
        )
    }

    @Test
    fun `allowlist already listing country and short codes is unchanged`() {
        val server = list("TR_", "_")
        assertArrayEquals(server, NumberAllowlist.withEveryNumber(server, "TR"))
    }

}
