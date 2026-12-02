package com.kadirjeager.pixelunbound.callnotes

import java.io.File
import java.io.StringWriter
import java.security.MessageDigest
import java.util.Properties

/**
 * Two-tier (in-memory LRU + disk `.properties`) cache and recency guard for Call Notes suggested
 * task translations so Dialer startups do not re-wake ML Kit or Binder IPC for historical calls.
 */
class CallActionsCache(
    private val cacheFile: File,
    private val maxEntries: Int = MAX_ENTRIES,
    private val clockSeconds: () -> Long = { System.currentTimeMillis() / 1000L }
) {

    companion object {
        const val CACHE_FILE_NAME = "pu_call_actions_cache.properties"
        const val MAX_ENTRIES = 256
        const val MAX_UNTRANSLATED_AGE_SECONDS = 86_400L
        const val UNCHANGED_MARKER = "UNCHANGED"

        /** Computes the deterministic SHA-256 cache key for ([localeTag], [rawOutput]). */
        fun key(localeTag: String, rawOutput: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$localeTag\u0000$rawOutput".toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }

    sealed class CachedResult {
        data object Unchanged : CachedResult()
        data class Translated(val output: String) : CachedResult()
    }

    private val entries: LinkedHashMap<String, CachedResult> =
        object : LinkedHashMap<String, CachedResult>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedResult>): Boolean =
                size > maxEntries
        }

    init {
        require(maxEntries > 0) { "maxEntries must be positive, got $maxEntries" }
        loadFromDisk()
    }

    /** Returns the cached translation outcome for ([localeTag], [rawOutput]), updating recency. */
    @Synchronized
    fun get(localeTag: String, rawOutput: String): CachedResult? =
        entries[key(localeTag, rawOutput)]

    /** Records [translatedOutput] as the translation for ([localeTag], [rawOutput]) and persists. */
    @Synchronized
    fun putTranslated(localeTag: String, rawOutput: String, translatedOutput: String) {
        put(localeTag, rawOutput, CachedResult.Translated(translatedOutput))
    }

    /** Marks ([localeTag], [rawOutput]) as already in the target language and persists. */
    @Synchronized
    fun putUnchanged(localeTag: String, rawOutput: String) {
        put(localeTag, rawOutput, CachedResult.Unchanged)
    }

    /**
     * Returns true when an uncached call from [callEpochSeconds] is recent enough to translate
     * (`<= MAX_UNTRANSLATED_AGE_SECONDS` old), or when [callEpochSeconds] is unavailable.
     */
    fun shouldTranslate(callEpochSeconds: Long?): Boolean {
        if (callEpochSeconds == null) return true
        return clockSeconds() - callEpochSeconds <= MAX_UNTRANSLATED_AGE_SECONDS
    }

    private fun put(localeTag: String, rawOutput: String, value: CachedResult) {
        entries[key(localeTag, rawOutput)] = value
        saveToDisk()
    }

    private fun loadFromDisk() {
        if (!cacheFile.isFile) return
        val loaded = LinkedHashMap<String, CachedResult>()
        try {
            val loader = object : Properties() {
                override fun put(key: Any?, value: Any?): Any? {
                    val k = key as? String
                    val v = value as? String
                    if (k != null && v != null) {
                        loaded.remove(k)
                        loaded[k] = decodeValue(v)
                    }
                    return super.put(key, value)
                }
            }
            cacheFile.bufferedReader(Charsets.UTF_8).use { loader.load(it) }
        } catch (_: Exception) {
            return
        }
        entries.clear()
        loaded.forEach { (k, v) -> entries[k] = v }
    }

    private fun saveToDisk() {
        val parent = cacheFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val content = buildString {
            entries.forEach { (k, v) ->
                val line = serializePropertyLine(k, encodeValue(v))
                if (line != null) {
                    append(line)
                    append('\n')
                }
            }
        }
        val temp = File(parent ?: File("."), ".${cacheFile.name}.tmp")
        try {
            temp.writeText(content, Charsets.UTF_8)
            if (!temp.renameTo(cacheFile)) {
                temp.copyTo(cacheFile, overwrite = true)
                temp.delete()
            }
        } catch (_: Exception) {
            temp.delete()
        }
    }

    private fun serializePropertyLine(key: String, value: String): String? {
        val single = Properties().apply { setProperty(key, value) }
        val writer = StringWriter()
        single.store(writer, null)
        return writer.toString().lineSequence().firstOrNull { line ->
            line.isNotEmpty() && !line.startsWith("#")
        }
    }

    private fun encodeValue(value: CachedResult): String = when (value) {
        CachedResult.Unchanged -> UNCHANGED_MARKER
        is CachedResult.Translated -> value.output
    }

    private fun decodeValue(raw: String): CachedResult =
        if (raw == UNCHANGED_MARKER) CachedResult.Unchanged else CachedResult.Translated(raw)

}
