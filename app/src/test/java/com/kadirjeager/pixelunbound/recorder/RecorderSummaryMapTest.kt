package com.kadirjeager.pixelunbound.recorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RecorderSummaryMapTest {

    /**
     * Simulates an R8-obfuscated or Guava-like `ImmutableMap` class exposing `copyOf(Map)`
     * so type compatibility can be verified on a plain JVM without Guava on the test classpath.
     */
    private class FakeImmutableMap private constructor(
        private val backing: Map<Any?, Any?>
    ) : AbstractMap<Any?, Any?>() {
        override val entries: Set<Map.Entry<Any?, Any?>>
            get() = backing.entries

        companion object {
            @JvmStatic
            fun copyOf(map: Map<*, *>): FakeImmutableMap {
                return FakeImmutableMap(LinkedHashMap<Any?, Any?>(map))
            }
        }
    }

    /**
     * Simulates an R8-stripped `ImmutableMap` where `copyOf(Map)` is absent and only `builder()`
     * remains available.
     */
    private class FakeBuilderMap private constructor(
        private val backing: Map<Any?, Any?>
    ) : AbstractMap<Any?, Any?>() {
        override val entries: Set<Map.Entry<Any?, Any?>>
            get() = backing.entries

        class Builder {
            private val entries = LinkedHashMap<Any?, Any?>()
            fun put(key: Any?, value: Any?): Builder = apply { entries[key] = value }
            fun build(): FakeBuilderMap = FakeBuilderMap(entries)
        }

        companion object {
            @JvmStatic
            fun builder(): Builder = Builder()
        }
    }

    @Test
    fun `copies english feature id 202 and 102 to target language while keeping existing entries`() {
        val v2 = mapOf("en" to 202, "ja" to 215, "de" to 250, "fr" to 251)
        val enrichedV2 = RecorderSummaryMap.enrich(v2, Locale.forLanguageTag("tr-TR"))
        assertEquals(
            mapOf("en" to 202, "ja" to 215, "de" to 250, "fr" to 251, "tr" to 202),
            enrichedV2
        )
        assertTrue(enrichedV2 is LinkedHashMap<*, *>)

        val v1 = mapOf("en" to 102, "ja" to 215)
        val enrichedV1 = RecorderSummaryMap.enrich(v1, Locale.forLanguageTag("tr-TR"))
        assertEquals(mapOf("en" to 102, "ja" to 215, "tr" to 102), enrichedV1)
    }

    @Test
    fun `english locale leaves map unchanged`() {
        val original = mapOf("en" to 202, "ja" to 215)
        assertNull(RecorderSummaryMap.enrich(original, Locale.US))
        assertNull(RecorderSummaryMap.enrich(original, Locale.UK))
        assertNull(RecorderSummaryMap.enrich(original, "en"))
    }

    @Test
    fun `already present target language is left untouched`() {
        val original = mapOf("en" to 202, "tr" to 999)
        assertNull(RecorderSummaryMap.enrich(original, Locale.forLanguageTag("tr-TR")))
    }

    @Test
    fun `empty map, missing english entry, and undetermined locale return null`() {
        val tr = Locale.forLanguageTag("tr-TR")
        assertNull(RecorderSummaryMap.enrich(emptyMap<String, Int>(), tr))
        assertNull(RecorderSummaryMap.enrich(mapOf("ja" to 215, "de" to 250), tr))
        assertNull(RecorderSummaryMap.enrich(mapOf("en" to 202), Locale.ROOT))
        assertNull(RecorderSummaryMap.enrich(mapOf("en" to 202), ""))
        assertNull(RecorderSummaryMap.enrich(mapOf("en" to 202), "und"))
    }

    @Test
    fun `returns type-compatible immutable map via copyOf or builder when required`() {
        val fakeCopyMap = FakeImmutableMap.copyOf(mapOf("en" to 202, "ja" to 215))
        val enrichedCopy = RecorderSummaryMap.enrich(
            map = fakeCopyMap,
            locale = Locale.forLanguageTag("tr-TR"),
            expectedType = FakeImmutableMap::class.java
        )
        assertTrue(enrichedCopy is FakeImmutableMap)
        assertEquals(202, enrichedCopy!!["tr"])
        assertEquals(215, enrichedCopy["ja"])

        val fakeBuilderMap = FakeBuilderMap.builder().put("en", 202).put("de", 250).build()
        val enrichedBuilder = RecorderSummaryMap.enrich(
            map = fakeBuilderMap,
            locale = Locale.forLanguageTag("tr-TR"),
            expectedType = FakeBuilderMap::class.java
        )
        assertTrue(enrichedBuilder is FakeBuilderMap)
        assertEquals(202, enrichedBuilder!!["tr"])
        assertEquals(250, enrichedBuilder["de"])
    }

}
