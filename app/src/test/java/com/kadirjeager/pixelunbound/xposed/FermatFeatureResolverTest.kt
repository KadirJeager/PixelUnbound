package com.kadirjeager.pixelunbound.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.lang.reflect.Method

class FermatFeatureResolverTest {

    class Resolver {
        fun result() = 1
        private fun mode() = 3
        private fun unrelated() = 0
        private fun withArgument(value: Int) = value
        private fun booleanGate() = true
        companion object {
            @JvmStatic
            private fun staticMode() = 3
        }
    }

    private fun method(name: String): Method = Resolver::class.java.declaredMethods.single { it.name == name }
    private fun select(vararg calls: List<Method>) =
        FermatFeatureResolver.selectModeMethod(Resolver::class.java, calls.toList())

    @Test
    fun `select shared mode without replacing the final availability result`() {
        val mode = method("mode")
        val extra = method("unrelated")
        assertEquals(
            mode,
            select(
                listOf(mode, method("result"), extra),
                listOf(method("result"), mode),
                listOf(mode, extra, method("result"))
            )
        )
    }

    @Test
    fun `selector must feed notes recording and summarization together`() {
        val mode = method("mode")
        assertThrows(IllegalStateException::class.java) {
            select(listOf(mode), listOf(mode), listOf(method("unrelated")))
        }
    }

    @Test
    fun `ambiguous shared selectors are rejected`() {
        val methods = listOf(method("mode"), method("unrelated"))
        assertThrows(IllegalStateException::class.java) { select(methods, methods, methods) }
    }

    @Test
    fun `wrong signatures cannot become mode hooks`() {
        for (name in listOf("result", "staticMode", "withArgument", "booleanGate")) {
            val methods = listOf(method(name))
            assertThrows(IllegalStateException::class.java) { select(methods, methods, methods) }
        }
    }

    enum class Dialer249Features {
        FERMAT_SUPPORTED_FEATURES_UNKNOWN,
        FERMAT_SUPPORTED_FEATURES_NONE,
        FERMAT_SUPPORTED_FEATURES_AUDIO_TRANSCRIPT_SUMMARY,
        FERMAT_SUPPORTED_FEATURES_AUDIO_TRANSCRIPT,
        FERMAT_SUPPORTED_FEATURES_CALL_RECORDING
    }

    enum class UnrelatedEnum {
        A,
        B
    }

    class Dialer249Resolver {
        private fun supportedFeatures(): Dialer249Features = Dialer249Features.FERMAT_SUPPORTED_FEATURES_NONE
        private fun otherEnum(): UnrelatedEnum = UnrelatedEnum.A
    }

    @Test
    fun `method owned by another resolver is rejected`() {
        val methods = listOf(method("mode"))
        assertThrows(IllegalStateException::class.java) {
            FermatFeatureResolver.selectModeMethod(String::class.java, listOf(methods, methods, methods))
        }
    }

    @Test
    fun `legacy int selector resolves to int override 4`() {
        val mode = method("mode")
        assertEquals(FermatFeatureResolver.CALL_NOTES_WITH_SUMMARIES, FermatFeatureResolver.resolveOverrideValue(mode))
    }

    @Test
    fun `Dialer 249 enum selector resolves to AUDIO_TRANSCRIPT_SUMMARY`() {
        val selector = Dialer249Resolver::class.java.declaredMethods.single { it.name == "supportedFeatures" }
        val unrelated = Dialer249Resolver::class.java.declaredMethods.single { it.name == "otherEnum" }
        val selected = FermatFeatureResolver.selectModeMethod(
            Dialer249Resolver::class.java,
            listOf(listOf(selector, unrelated), listOf(selector), listOf(unrelated, selector))
        )
        assertEquals(selector, selected)
        assertEquals(
            Dialer249Features.FERMAT_SUPPORTED_FEATURES_AUDIO_TRANSCRIPT_SUMMARY,
            FermatFeatureResolver.resolveOverrideValue(selected)
        )
    }

    @Test
    fun `unrelated enum methods are rejected`() {
        val unrelated = Dialer249Resolver::class.java.declaredMethods.single { it.name == "otherEnum" }
        assertThrows(IllegalStateException::class.java) {
            FermatFeatureResolver.selectModeMethod(
                Dialer249Resolver::class.java,
                listOf(listOf(unrelated), listOf(unrelated), listOf(unrelated))
            )
        }
    }

}
