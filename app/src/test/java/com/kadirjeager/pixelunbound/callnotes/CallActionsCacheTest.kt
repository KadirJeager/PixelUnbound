package com.kadirjeager.pixelunbound.callnotes

import com.kadirjeager.pixelunbound.callnotes.CallActionsCache.CachedResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CallActionsCacheTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun newCacheFile(): File = File(folder.newFolder(), CallActionsCache.CACHE_FILE_NAME)

    @Test
    fun `translated and unchanged outcomes persist across disk reloads`() {
        val file = newCacheFile()
        val rawEnglish = "```json\n[{\"title\":\"ReminderSmartAction\",\"properties\":{\"reminder_text\":\"Call back\"}}]\n```"
        val translatedTurkish = "```json\n[{\"title\":\"ReminderSmartAction\",\"properties\":{\"reminder_text\":\"Geri ara\"}}]\n```"
        val rawAlreadyTurkish = "[{\"title\":\"ReminderSmartAction\",\"properties\":{\"reminder_text\":\"Faturayı öde\"}}]"

        val initial = CallActionsCache(file)
        initial.putTranslated("tr-TR", rawEnglish, translatedTurkish)
        initial.putUnchanged("tr-TR", rawAlreadyTurkish)

        assertTrue(file.isFile)
        val reloaded = CallActionsCache(file)
        assertEquals(CachedResult.Translated(translatedTurkish), reloaded.get("tr-TR", rawEnglish))
        assertEquals(CachedResult.Unchanged, reloaded.get("tr-TR", rawAlreadyTurkish))
    }

    @Test
    fun `cache keys isolate different locales for identical raw output`() {
        val file = newCacheFile()
        val raw = "[{\"title\":\"ReminderSmartAction\",\"properties\":{\"reminder_text\":\"Pay bill\"}}]"
        assertNotEquals(CallActionsCache.key("tr-TR", raw), CallActionsCache.key("de-DE", raw))

        val cache = CallActionsCache(file)
        cache.putTranslated("tr-TR", raw, "[{\"title\":\"ReminderSmartAction\",\"properties\":{\"reminder_text\":\"Faturayı öde\"}}]")
        assertNull(cache.get("de-DE", raw))

        val reloaded = CallActionsCache(file)
        assertNull(reloaded.get("de-DE", raw))
        assertTrue(reloaded.get("tr-TR", raw) is CachedResult.Translated)
    }

    @Test
    fun `LRU eviction removes least recently used entry and preserves accessed entry across reload`() {
        val file = newCacheFile()
        val cache = CallActionsCache(file, maxEntries = 3)
        cache.putTranslated("tr-TR", "raw-1", "tr-1")
        cache.putTranslated("tr-TR", "raw-2", "tr-2")
        cache.putTranslated("tr-TR", "raw-3", "tr-3")

        // Touch raw-1 so raw-2 becomes the least recently used entry.
        assertEquals(CachedResult.Translated("tr-1"), cache.get("tr-TR", "raw-1"))
        cache.putTranslated("tr-TR", "raw-4", "tr-4")

        assertNull(cache.get("tr-TR", "raw-2"))
        assertEquals(CachedResult.Translated("tr-1"), cache.get("tr-TR", "raw-1"))
        assertEquals(CachedResult.Translated("tr-3"), cache.get("tr-TR", "raw-3"))
        assertEquals(CachedResult.Translated("tr-4"), cache.get("tr-TR", "raw-4"))

        val reloaded = CallActionsCache(file, maxEntries = 3)
        assertNull(reloaded.get("tr-TR", "raw-2"))
        assertEquals(CachedResult.Translated("tr-1"), reloaded.get("tr-TR", "raw-1"))
        assertEquals(CachedResult.Translated("tr-3"), reloaded.get("tr-TR", "raw-3"))
        assertEquals(CachedResult.Translated("tr-4"), reloaded.get("tr-TR", "raw-4"))
    }

    @Test
    fun `default capacity caps disk cache at 256 entries`() {
        val file = newCacheFile()
        val cache = CallActionsCache(file)
        repeat(CallActionsCache.MAX_ENTRIES + 4) { i ->
            cache.putTranslated("tr-TR", "raw-$i", "tr-$i")
        }

        val reloaded = CallActionsCache(file)
        for (i in 0 until 4) {
            assertNull(reloaded.get("tr-TR", "raw-$i"))
        }
        for (i in 4 until CallActionsCache.MAX_ENTRIES + 4) {
            assertEquals(CachedResult.Translated("tr-$i"), reloaded.get("tr-TR", "raw-$i"))
        }
    }

    @Test
    fun `freshness guard enforces 24 hour window for uncached calls`() {
        var nowSeconds = 1_000_000L
        val cache = CallActionsCache(newCacheFile(), clockSeconds = { nowSeconds })

        assertTrue(cache.shouldTranslate(null))
        assertTrue(cache.shouldTranslate(nowSeconds))
        assertTrue(cache.shouldTranslate(nowSeconds + 60L))
        assertTrue(cache.shouldTranslate(nowSeconds - CallActionsCache.MAX_UNTRANSLATED_AGE_SECONDS))
        assertFalse(cache.shouldTranslate(nowSeconds - CallActionsCache.MAX_UNTRANSLATED_AGE_SECONDS - 1L))
    }

}
