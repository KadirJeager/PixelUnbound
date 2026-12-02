package com.kadirjeager.pixelunbound.callscreen

import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.Field
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.VARINT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

class CallScreenModelFilesTest {

    class DownloadedCallScreenGroup(private val bytes: ByteArray) {
        fun toByteArray(): ByteArray = bytes
    }

    interface NativeFuture : Future<DownloadedCallScreenGroup?> {
        fun c(listener: Runnable, executor: Executor)
    }

    class Pending : CompletableFuture<DownloadedCallScreenGroup?>(), NativeFuture {
        override fun c(listener: Runnable, executor: Executor) {
            whenComplete { _, _ -> executor.execute(listener) }
        }
    }

    private val emptyBytes = ProtoWire.encode(
        listOf(
            Field(1, LENGTH_DELIMITED, CallScreenModelFiles.GROUP.toByteArray(Charsets.UTF_8)),
            Field(4, VARINT, 0L)
        )
    )
    private val downloadedBytes = ProtoWire.encode(
        listOf(
            Field(1, LENGTH_DELIMITED, CallScreenModelFiles.GROUP.toByteArray(Charsets.UTF_8)),
            Field(2, LENGTH_DELIMITED, "native-file-metadata".toByteArray(Charsets.UTF_8)),
            Field(4, VARINT, 1790632200L)
        )
    )
    private val empty = DownloadedCallScreenGroup(emptyBytes)
    private val downloaded = DownloadedCallScreenGroup(downloadedBytes)

    private fun wrap(original: Pending, onEmpty: () -> Unit = {}) =
        CallScreenModelFiles.guard(NativeFuture::class.java, original, onEmpty) as NativeFuture

    @Test
    fun `hasFiles inspects protobuf field 2 via ProtoWire`() {
        assertFalse(CallScreenModelFiles.hasFiles(ByteArray(0)))
        assertFalse(CallScreenModelFiles.hasFiles(emptyBytes))
        assertFalse(CallScreenModelFiles.hasFiles(byteArrayOf(0x0F)))
        assertTrue(CallScreenModelFiles.hasFiles(downloadedBytes))
    }

    @Test
    fun `named empty group is missing for both Future get overloads`() {
        val calls = AtomicInteger()
        val original = Pending().apply { complete(empty) }
        val guarded = wrap(original) { calls.incrementAndGet() }
        assertNull(guarded.get())
        assertNull(guarded.get(1, TimeUnit.SECONDS))
        assertSame(empty, original.get())
        assertEquals(2, calls.get())
    }

    @Test
    fun `downloaded group retains its native object and all fields`() {
        val guarded = wrap(Pending().apply { complete(downloaded) }) { fail("not empty") }
        assertSame(downloaded, guarded.get())
        assertSame(downloaded, guarded.get(1, TimeUnit.SECONDS))
        assertTrue(guarded.isDone)
    }

    @Test
    fun `native listener sees filtered result after asynchronous completion`() {
        val original = Pending()
        val guarded = wrap(original)
        val callbacks = AtomicInteger()
        guarded.c(
            Runnable {
                assertNull(guarded.get())
                callbacks.incrementAndGet()
            },
            Executor { it.run() }
        )
        assertFalse(guarded.isDone)
        assertThrows(TimeoutException::class.java) { guarded.get(1, TimeUnit.MILLISECONDS) }
        original.complete(empty)
        assertEquals(1, callbacks.get())
    }

    @Test
    fun `missing groups errors and cancellation preserve the Future contract`() {
        assertNull(wrap(Pending().apply { complete(null) }).get())
        val error = IllegalStateException("native download failed")
        val failed = wrap(Pending().apply { completeExceptionally(error) })
        assertSame(error, assertThrows(ExecutionException::class.java) { failed.get() }.cause)
        val original = Pending()
        val cancelled = wrap(original)
        assertTrue(cancelled.cancel(true))
        assertTrue(original.isCancelled)
        assertTrue(cancelled.isCancelled)
        assertThrows(CancellationException::class.java) { cancelled.get() }
    }

}
