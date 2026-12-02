package com.kadirjeager.pixelunbound.utils

import org.luckypray.dexkit.DexKitBridge
import java.util.concurrent.atomic.AtomicBoolean

object DexKitSession {

    private val libraryLoaded = AtomicBoolean(false)

    private fun ensureLibraryLoaded() {
        if (libraryLoaded.compareAndSet(false, true)) {
            System.loadLibrary("dexkit")
        }
    }

    /**
     *  Opens a scoped [DexKitBridge] backed by DexKit 2.3.0's shared native thread pool and
     *  releases all mmap / native allocations on exit.
     */
    inline fun <T> withDexKit(sourceDir: String, block: (DexKitBridge) -> T): T {
        val bridge = open(sourceDir)
        return bridge.use(block)
    }

    fun open(sourceDir: String): DexKitBridge {
        ensureLibraryLoaded()
        return DexKitBridge.create(sourceDir).apply {
            val threads = minOf(Runtime.getRuntime().availableProcessors(), 4).coerceAtLeast(2)
            setThreadNum(threads)
        }
    }

}
