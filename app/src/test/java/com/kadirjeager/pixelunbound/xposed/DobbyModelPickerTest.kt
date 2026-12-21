package com.kadirjeager.pixelunbound.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class DobbyModelPickerTest {

    interface Provider {
        fun get(): Any
    }

    class LocaleProvider

    @Suppress("UNUSED_PARAMETER")
    class Dialer238(
        locale: LocaleProvider,
        path: Provider,
        agentic: Provider,
        manual: Provider,
        us: Provider,
        uk: Provider,
        jp: Provider,
        ca: Provider,
        ie: Provider,
        au: Provider,
        india: Provider
    )

    @Suppress("UNUSED_PARAMETER")
    class Dialer242(
        locale: LocaleProvider,
        path: Provider,
        agentic: Provider,
        us: Provider,
        uk: Provider,
        jp: Provider,
        ca: Provider,
        ie: Provider,
        au: Provider,
        india: Provider
    )

    @Suppress("UNUSED_PARAMETER")
    class Dialer248(
        locale: LocaleProvider,
        path: Provider,
        agentic: Provider,
        us: Provider,
        uk: Provider,
        jp: Provider,
        ca: Provider,
        ie: Provider,
        au: Provider,
        india: Provider,
        dynamicLocale: Provider
    )

    @Suppress("UNUSED_PARAMETER")
    class AgenticHelper {
        val agentic: Provider?
        val agenticInIndia: Provider?
        val locale: LocaleProvider?

        constructor(agentic: Provider, agenticInIndia: Provider, locale: LocaleProvider) {
            this.agentic = agentic
            this.agenticInIndia = agenticInIndia
            this.locale = locale
        }

        // Extra constructors mimic R8 horizontal class merging in Dialer 251+ (e.g. Lasaa).
        constructor() {
            this.agentic = null
            this.agenticInIndia = null
            this.locale = null
        }

        constructor(a: Provider, b: Provider, c: Provider, d: Provider) {
            this.agentic = a
            this.agenticInIndia = b
            this.locale = null
        }

        constructor(unused: String) {
            this.agentic = null
            this.agenticInIndia = null
            this.locale = null
        }
    }

    @Suppress("UNUSED_PARAMETER")
    class Dialer251(
        locale: LocaleProvider,
        path: Provider,
        helper: AgenticHelper,
        us: Provider,
        uk: Provider,
        jp: Provider,
        ca: Provider,
        ie: Provider,
        au: Provider,
        india: Provider,
        dynamicLocale: Provider
    )

    @Suppress("UNUSED_PARAMETER")
    class InvalidHelper {
        constructor(unused: String)
        constructor(a: Provider, b: Provider, c: Provider, d: Provider)
    }

    @Suppress("UNUSED_PARAMETER")
    class Dialer251InvalidHelper(
        locale: LocaleProvider,
        path: Provider,
        helper: InvalidHelper,
        us: Provider,
        uk: Provider,
        jp: Provider,
        ca: Provider,
        ie: Provider,
        au: Provider,
        india: Provider,
        dynamicLocale: Provider
    )

    @Suppress("UNUSED_PARAMETER")
    class Unsupported(
        locale: LocaleProvider,
        path: String,
        agentic: Provider,
        us: Provider,
        uk: Provider,
        jp: Provider,
        ca: Provider,
        ie: Provider,
        au: Provider,
        india: Provider
    )

    @Test
    fun `legacy manual flag and all seven regions retain their meaning`() {
        verifyRegions(Dialer238::class.java, regionStart = 4)
    }

    @Test
    fun `removed manual flag must not overwrite the US region flag`() {
        verifyRegions(Dialer242::class.java, regionStart = 3)
    }

    @Test
    fun `Dialer 248 trailing enableDobbyDynamicLocale keeps regions starting at index 3`() {
        val picker = DobbyModelPicker.resolve(Dialer248::class.java, hasDynamicLocale = true)
        val locale = LocaleProvider()
        val path = object : Provider { override fun get() = "https://example.test/models" }
        val enabled = object : Provider { override fun get() = true }
        val disabled = object : Provider { override fun get() = false }
        val dynamicLocale = object : Provider { override fun get() = "keep-me" }
        for (agentic in listOf(enabled, disabled)) {
            for (region in 0..6) {
                val args = arrayOfNulls<Any>(picker.constructor.parameterCount)
                args[0] = locale
                args[1] = path
                args[10] = dynamicLocale
                picker.overrideProviders(args, agentic, region, enabled, disabled)
                assertSame(locale, args[0])
                assertSame(path, args[1])
                assertSame(agentic, args[2])
                for (offset in 0..6) {
                    assertEquals(offset == region, (args[3 + offset] as Provider).get())
                }
                assertSame(dynamicLocale, args[10])
                picker.constructor.newInstance(*args)
            }
        }
    }

    @Test
    fun `overrideAgentic preserves original region providers`() {
        val picker = DobbyModelPicker.resolve(Dialer242::class.java)
        val locale = LocaleProvider()
        val path = object : Provider { override fun get() = "https://example.test/models" }
        val agentic = object : Provider { override fun get() = false }
        val regionProviders = Array(7) { idx -> object : Provider { override fun get() = idx == 1 } }
        val args = arrayOf<Any?>(locale, path, null, *regionProviders)

        picker.overrideAgentic(args, agentic)

        assertSame(locale, args[0])
        assertSame(path, args[1])
        assertSame(agentic, args[2])
        for (offset in 0..6) {
            assertSame(regionProviders[offset], args[3 + offset])
        }
    }

    @Test
    fun `Dialer 251 wrapped agentic helper overrides helper and regions while preserving dynamicLocale`() {
        val picker = DobbyModelPicker.resolve(Dialer251::class.java, hasDynamicLocale = true)
        assertEquals(LocaleProvider::class.java, picker.localeProvider)
        assertEquals(Provider::class.java, picker.flagType)
        val locale = LocaleProvider()
        val path = object : Provider { override fun get() = "https://example.test/models" }
        val enabled = object : Provider { override fun get() = true }
        val disabled = object : Provider { override fun get() = false }
        val dynamicLocale = object : Provider { override fun get() = "keep-me" }
        val originalHelper = AgenticHelper(disabled, disabled, locale)
        for (agentic in listOf(enabled, disabled)) {
            for (region in 0..6) {
                val args = arrayOfNulls<Any>(picker.constructor.parameterCount)
                args[0] = locale
                args[1] = path
                args[2] = originalHelper
                args[10] = dynamicLocale
                picker.overrideProviders(args, agentic, region, enabled, disabled)
                assertSame(locale, args[0])
                assertSame(path, args[1])
                val helper = args[2] as AgenticHelper
                assertNotSame(originalHelper, helper)
                assertSame(agentic, helper.agentic)
                assertSame(agentic, helper.agenticInIndia)
                assertSame(locale, helper.locale)
                for (offset in 0..6) {
                    assertEquals(offset == region, (args[3 + offset] as Provider).get())
                }
                assertSame(dynamicLocale, args[10])
                picker.constructor.newInstance(*args)
            }
        }
    }

    @Test
    fun `Dialer 251 overrideAgentic replaces helper while preserving regions and dynamicLocale`() {
        val picker = DobbyModelPicker.resolve(Dialer251::class.java, hasDynamicLocale = true)
        val locale = LocaleProvider()
        val path = object : Provider { override fun get() = "https://example.test/models" }
        val originalAgentic = object : Provider { override fun get() = true }
        val agentic = object : Provider { override fun get() = false }
        val originalHelper = AgenticHelper(originalAgentic, originalAgentic, locale)
        val regionProviders = Array(7) { idx -> object : Provider { override fun get() = idx == 2 } }
        val dynamicLocale = object : Provider { override fun get() = "keep-me" }
        val args = arrayOf<Any?>(locale, path, originalHelper, *regionProviders, dynamicLocale)

        picker.overrideAgentic(args, agentic)

        assertSame(locale, args[0])
        assertSame(path, args[1])
        val helper = args[2] as AgenticHelper
        assertNotSame(originalHelper, helper)
        assertSame(agentic, helper.agentic)
        assertSame(agentic, helper.agenticInIndia)
        assertSame(locale, helper.locale)
        for (offset in 0..6) {
            assertSame(regionProviders[offset], args[3 + offset])
        }
        assertSame(dynamicLocale, args[10])
        picker.constructor.newInstance(*args)
    }

    @Test
    fun `Dialer 251 rejects invalid helper class without a matching constructor`() {
        assertThrows(IllegalStateException::class.java) {
            DobbyModelPicker.resolve(Dialer251InvalidHelper::class.java, hasDynamicLocale = true)
        }
    }

    @Test
    fun `Dialer 251 rejects mismatched hasDynamicLocale flag`() {
        assertThrows(IllegalStateException::class.java) {
            DobbyModelPicker.resolve(Dialer251::class.java, hasDynamicLocale = false)
        }
    }

    @Test
    fun `Dialer 251 overrideAgentic requires non-null localeProvider argument`() {
        val picker = DobbyModelPicker.resolve(Dialer251::class.java, hasDynamicLocale = true)
        val agentic = object : Provider { override fun get() = false }
        val args = arrayOfNulls<Any>(picker.constructor.parameterCount)

        assertThrows(IllegalArgumentException::class.java) {
            picker.overrideAgentic(args, agentic)
        }
    }

    @Test
    fun `unknown signature fails before any arguments are modified`() {
        assertThrows(IllegalStateException::class.java) { DobbyModelPicker.resolve(Unsupported::class.java) }
    }

    private fun verifyRegions(type: Class<*>, regionStart: Int) {
        val picker = DobbyModelPicker.resolve(type)
        assertEquals(LocaleProvider::class.java, picker.localeProvider)
        assertEquals(Provider::class.java, picker.flagType)
        val locale = LocaleProvider()
        val path = object : Provider { override fun get() = "https://example.test/models" }
        val enabled = object : Provider { override fun get() = true }
        val disabled = object : Provider { override fun get() = false }
        for (agentic in listOf(enabled, disabled)) {
            for (region in 0..6) {
                val args = arrayOfNulls<Any>(picker.constructor.parameterCount)
                args[0] = locale
                args[1] = path
                picker.overrideProviders(args, agentic, region, enabled, disabled)
                assertSame(locale, args[0])
                assertSame(path, args[1])
                assertSame(agentic, args[2])
                if (regionStart == 4) assertSame(agentic, args[3])
                for (offset in 0..6) {
                    assertEquals(offset == region, (args[regionStart + offset] as Provider).get())
                }
                picker.constructor.newInstance(*args)
            }
        }
    }

}
