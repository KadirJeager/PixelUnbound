package com.kadirjeager.pixelunbound.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Member

class XposedHooksDeoptimizeTest {

    @Suppress("unused")
    private class Target {
        fun sample() = Unit
    }

    @Suppress("unused")
    private object BooleanTrueBridge {
        var lastMember: Member? = null
        @JvmStatic
        fun deoptimizeMethod(member: Member): Boolean {
            lastMember = member
            return true
        }
    }

    @Suppress("unused")
    private object BooleanFalseBridge {
        @JvmStatic
        fun deoptimizeMethod(member: Member): Boolean = false
    }

    @Suppress("unused")
    private object VoidBridge {
        var lastMember: Member? = null
        @JvmStatic
        fun deoptimizeMethod(member: Member) {
            lastMember = member
        }
    }

    @Suppress("unused")
    private object ThrowingVoidBridge {
        @JvmStatic
        fun deoptimizeMethod(member: Member) {
            error("boom")
        }
    }

    @Suppress("unused")
    private object NoDeoptBridge

    private val sampleMethod = Target::class.java.getDeclaredMethod("sample")

    @Test
    fun `returns true for boolean bridge returning true`() {
        BooleanTrueBridge.lastMember = null
        assertTrue(invokeDeoptimizeMethod(BooleanTrueBridge::class.java, sampleMethod))
        assertEquals(sampleMethod, BooleanTrueBridge.lastMember)
    }

    @Test
    fun `returns false for boolean bridge returning false`() {
        assertFalse(invokeDeoptimizeMethod(BooleanFalseBridge::class.java, sampleMethod))
    }

    @Test
    fun `returns true for void bridge like Vector`() {
        VoidBridge.lastMember = null
        assertTrue(invokeDeoptimizeMethod(VoidBridge::class.java, sampleMethod))
        assertEquals(sampleMethod, VoidBridge.lastMember)
    }

    @Test
    fun `returns false when void bridge throws`() {
        assertFalse(invokeDeoptimizeMethod(ThrowingVoidBridge::class.java, sampleMethod))
    }

    @Test
    fun `returns false when bridge has no deoptimizeMethod`() {
        assertFalse(invokeDeoptimizeMethod(NoDeoptBridge::class.java, sampleMethod))
    }

}
