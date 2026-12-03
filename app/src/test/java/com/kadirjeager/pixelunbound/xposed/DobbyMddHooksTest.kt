package com.kadirjeager.pixelunbound.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Future

class DobbyMddHooksTest {

    @Suppress("unused")
    private class FakeMddClient {
        fun downloadEager(request: String): Future<String> = CompletableFuture.completedFuture(request)
        fun downloadForeground(request: String): Future<String> = CompletableFuture.completedFuture(request)
    }

    private val eagerMethod = FakeMddClient::class.java.getDeclaredMethod("downloadEager", String::class.java)
    private val foregroundMethod = FakeMddClient::class.java.getDeclaredMethod("downloadForeground", String::class.java)

    @Test
    fun `excludes foreground overload when both overloads exist`() {
        val selected = DobbyMddHooks.selectEagerDownloadMethod(
            candidates = listOf(eagerMethod, foregroundMethod),
            findForeground = { foregroundMethod }
        )
        assertEquals(eagerMethod, selected)
    }

    @Test
    fun `accepts sole candidate when foreground overload is stripped by R8`() {
        val selected = DobbyMddHooks.selectEagerDownloadMethod(
            candidates = listOf(eagerMethod),
            findForeground = { null }
        )
        assertEquals(eagerMethod, selected)
    }

    @Test
    fun `rejects sole candidate when it is the foreground overload`() {
        assertThrows(NoSuchElementException::class.java) {
            DobbyMddHooks.selectEagerDownloadMethod(
                candidates = listOf(foregroundMethod),
                findForeground = { foregroundMethod }
            )
        }
    }

    @Test
    fun `rejects ambiguous candidates when foreground overload cannot be identified`() {
        assertThrows(IllegalArgumentException::class.java) {
            DobbyMddHooks.selectEagerDownloadMethod(
                candidates = listOf(eagerMethod, foregroundMethod),
                findForeground = { null }
            )
        }
    }

}
