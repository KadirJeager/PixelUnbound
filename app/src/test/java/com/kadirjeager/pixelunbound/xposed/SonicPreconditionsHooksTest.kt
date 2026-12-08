package com.kadirjeager.pixelunbound.xposed

import com.kadirjeager.pixelunbound.model.phone.PhoneSettings
import com.kadirjeager.pixelunbound.xposed.SonicPreconditionsHooks.FieldAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

class SonicPreconditionsHooksTest {

    private interface FakeListenableFuture<T> : Future<T> {
        fun addListener(runnable: Runnable, executor: Executor)
    }

    private class CompletedListenableFuture<T>(private val value: T) : FakeListenableFuture<T> {
        var listenerAdded = false
        override fun cancel(mayInterruptIfRunning: Boolean): Boolean = false
        override fun isCancelled(): Boolean = false
        override fun isDone(): Boolean = true
        override fun get(): T = value
        override fun get(timeout: Long, unit: TimeUnit): T = value
        override fun addListener(runnable: Runnable, executor: Executor) {
            listenerAdded = true
        }
    }

    private class FakeSonicCallable(
        val xatu: FakeListenableFuture<Optional<Boolean>>,
        val atlas: FakeListenableFuture<Optional<Boolean>>
    ) {
        fun call(): Boolean {
            if (xatu.get().orElse(false)) return false
            if (atlas.get().orElse(false)) return false
            return true
        }
    }

    @Test
    fun `isNeeded tracks atlasEveryNumber and xatuEveryNumber`() {
        assertFalse(SonicPreconditionsHooks.isNeeded(PhoneSettings()))
        assertTrue(SonicPreconditionsHooks.isNeeded(PhoneSettings(atlasEveryNumber = true)))
        assertTrue(SonicPreconditionsHooks.isNeeded(PhoneSettings(xatuEveryNumber = true)))
        assertTrue(
            SonicPreconditionsHooks.isNeeded(
                PhoneSettings(atlasEveryNumber = true, xatuEveryNumber = true)
            )
        )
    }

    @Test
    fun `resolveFieldNames aligns xatu and atlas futures while ignoring non-future reads`() {
        val opNames = listOf(
            "iget-object", "const-string", // business
            "iget-object", "sget-object", "iget-object", "const-string", // xatu + Boolean.FALSE + outer logger
            "iget-object", "sget-object", "const-string", // atlas + static logger
            "iget-object", "const-string" // settings
        )
        val fields = listOf(
            FieldAccess("wpv", "f", isRead = true, isFutureType = true),
            FieldAccess("wpv", "i", isRead = true, isFutureType = true),
            FieldAccess("java.lang.Boolean", "FALSE", isRead = true, isFutureType = false),
            FieldAccess("wpv", "a", isRead = true, isFutureType = false),
            FieldAccess("wpv", "j", isRead = true, isFutureType = true),
            FieldAccess("wpx", "a", isRead = true, isFutureType = false),
            FieldAccess("wpv", "l", isRead = true, isFutureType = true)
        )
        val strings = listOf(
            "call is business number, not showing sonic",
            SonicPreconditionsHooks.XATU_BLOCK_LOG,
            SonicPreconditionsHooks.ATLAS_BLOCK_LOG,
            "sonic feature is turned off in settings, not showing sonic"
        )

        val resolved = SonicPreconditionsHooks.resolveFieldNames("wpv", opNames, fields, strings)
        assertEquals("i", resolved.xatuFieldName)
        assertEquals("j", resolved.atlasFieldName)
    }

    @Test
    fun `resolveFieldNames handles reordered atlas before xatu`() {
        val opNames = listOf(
            "iget-object", "const-string",
            "iget-object", "const-string/jumbo"
        )
        val fields = listOf(
            FieldAccess("abc", "atlasFut", isRead = true, isFutureType = true),
            FieldAccess("abc", "xatuFut", isRead = true, isFutureType = true)
        )
        val strings = listOf(
            SonicPreconditionsHooks.ATLAS_BLOCK_LOG,
            SonicPreconditionsHooks.XATU_BLOCK_LOG
        )

        val resolved = SonicPreconditionsHooks.resolveFieldNames("abc", opNames, fields, strings)
        assertEquals("xatuFut", resolved.xatuFieldName)
        assertEquals("atlasFut", resolved.atlasFieldName)
    }

    @Test
    fun `overrideEligibilityFutureToFalse turns Optional true into Optional false and preserves proxy contract`() {
        val xatuOriginal = CompletedListenableFuture(Optional.of(true))
        val atlasOriginal = CompletedListenableFuture(Optional.of(true))
        val callable = FakeSonicCallable(xatuOriginal, atlasOriginal)
        assertFalse(callable.call())

        val xatuField = FakeSonicCallable::class.java.getDeclaredField("xatu").apply { isAccessible = true }
        val atlasField = FakeSonicCallable::class.java.getDeclaredField("atlas").apply { isAccessible = true }

        assertTrue(SonicPreconditionsHooks.overrideEligibilityFutureToFalse(callable, xatuField))
        assertFalse(callable.call()) // still blocked by atlas

        assertTrue(SonicPreconditionsHooks.overrideEligibilityFutureToFalse(callable, atlasField))
        assertTrue(callable.call()) // now allowed!

        // Idempotent when invoked again on already-false future
        assertFalse(SonicPreconditionsHooks.overrideEligibilityFutureToFalse(callable, xatuField))

        // Proxy preserves ListenableFuture delegation
        assertTrue(callable.xatu.isDone)
        assertFalse(callable.xatu.isCancelled)
        assertEquals(Optional.of(false), callable.xatu.get())
        assertEquals(Optional.of(false), callable.xatu.get(1, TimeUnit.SECONDS))
        callable.xatu.addListener({}, Executor { it.run() })
        assertTrue(xatuOriginal.listenerAdded)
    }

    @Test
    fun `overrideEligibilityFutureToFalse leaves false, empty, and incomplete futures untouched`() {
        val falseFut = CompletedListenableFuture(Optional.of(false))
        val emptyFut = CompletedListenableFuture(Optional.empty<Boolean>())
        val callable = FakeSonicCallable(falseFut, emptyFut)

        val xatuField = FakeSonicCallable::class.java.getDeclaredField("xatu").apply { isAccessible = true }
        val atlasField = FakeSonicCallable::class.java.getDeclaredField("atlas").apply { isAccessible = true }

        assertFalse(SonicPreconditionsHooks.overrideEligibilityFutureToFalse(callable, xatuField))
        assertFalse(SonicPreconditionsHooks.overrideEligibilityFutureToFalse(callable, atlasField))
        assertSame(falseFut, callable.xatu)
        assertSame(emptyFut, callable.atlas)

        // Plain Boolean and incomplete future cases
        assertEquals(false, SonicPreconditionsHooks.falseReplacementIfTrue(true))
        assertNull(SonicPreconditionsHooks.falseReplacementIfTrue(false))
        assertNull(SonicPreconditionsHooks.falseReplacementIfTrue(Optional.empty<Boolean>()))
        assertNull(SonicPreconditionsHooks.falseReplacementIfTrue(Optional.of(false)))
        assertEquals(Optional.of(false), SonicPreconditionsHooks.falseReplacementIfTrue(Optional.of(true)))

        // Incomplete future is skipped
        class IncompleteHolder(val fut: Future<Optional<Boolean>> = CompletableFuture())
        val incomplete = IncompleteHolder()
        val futField = IncompleteHolder::class.java.getDeclaredField("fut").apply { isAccessible = true }
        assertFalse(SonicPreconditionsHooks.overrideEligibilityFutureToFalse(incomplete, futField))
    }

}
