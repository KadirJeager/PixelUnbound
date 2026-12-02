package com.kadirjeager.pixelunbound.voicepack

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_TTS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Synthesizes voice pack prompt sentences into WAV files using the device's [TextToSpeech] API,
 * preferring Google's TTS engine when installed.
 */
internal class VoicePackSpeech private constructor(
    private val tts: TextToSpeech,
    val voice: Voice
) : Closeable {

    open class UnavailableException(message: String) : Exception(message)

    /** The TTS engine works, but has no installed voice for [locale]. */
    class NoVoiceException(locale: Locale) :
        UnavailableException("No ${locale.displayName} voice is installed")

    private val pending = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) = Unit

            override fun onDone(utteranceId: String) {
                pending.remove(utteranceId)?.complete(Unit)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) {
                pending.remove(utteranceId)?.completeExceptionally(
                    UnavailableException("Speech synthesis failed")
                )
            }

            override fun onError(utteranceId: String, errorCode: Int) {
                pending.remove(utteranceId)?.completeExceptionally(
                    UnavailableException("Speech synthesis failed with error $errorCode")
                )
            }
        })
    }

    /** Synthesizes [text] into [file] as WAV audio. */
    suspend fun synthesise(text: String, file: File) {
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Unit>()
        pending[id] = done
        file.delete()
        val result = tts.synthesizeToFile(text, Bundle(), file, id)
        if (result != TextToSpeech.SUCCESS) {
            pending.remove(id)
            throw UnavailableException("Speech synthesis was not accepted")
        }
        try {
            withTimeout(SYNTHESIS_TIMEOUT_MS) { done.await() }
        } finally {
            pending.remove(id)
        }
        if (!file.isFile || file.length() <= 44) {
            throw UnavailableException("Speech synthesis wrote no audio")
        }
    }

    override fun close() {
        tts.stop()
        tts.shutdown()
    }

    companion object {
        private const val SYNTHESIS_TIMEOUT_MS = 60_000L
        private const val INIT_TIMEOUT_MS = 30_000L

        /** Opens a TTS session configured with the best installed voice for [locale] at [rate]. */
        suspend fun open(context: Context, locale: Locale, rate: Float): VoicePackSpeech {
            val engine = PACKAGE_NAME_TTS.takeIf { isTtsEngine(context, it) }
            val tts = withTimeout(INIT_TIMEOUT_MS) { create(context, engine) }
            try {
                val voice = selectVoice(tts.voices.orEmpty(), locale)
                    ?: throw NoVoiceException(locale)
                if (tts.setVoice(voice) != TextToSpeech.SUCCESS) {
                    throw UnavailableException("Unable to use voice ${voice.name}")
                }
                tts.setSpeechRate(rate)
                return VoicePackSpeech(tts, voice)
            } catch (e: Exception) {
                tts.shutdown()
                throw e
            }
        }

        private fun isTtsEngine(context: Context, packageName: String): Boolean {
            val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
                .setPackage(packageName)
            return context.packageManager.queryIntentServices(intent, 0).isNotEmpty()
        }

        private suspend fun create(context: Context, engine: String?): TextToSpeech =
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { continuation ->
                    var instance: TextToSpeech? = null
                    val listener = TextToSpeech.OnInitListener { status ->
                        val tts = instance ?: return@OnInitListener
                        if (status == TextToSpeech.SUCCESS) {
                            continuation.resume(tts)
                        } else {
                            tts.shutdown()
                            continuation.cancel(
                                UnavailableException("Text-to-speech engine failed to start")
                            )
                        }
                    }
                    instance = if (engine != null) {
                        TextToSpeech(context.applicationContext, listener, engine)
                    } else {
                        TextToSpeech(context.applicationContext, listener)
                    }
                    continuation.invokeOnCancellation { instance.shutdown() }
                }
            }

        /**
         * Returns the highest-quality installed voice for [locale], preferring offline voices when
         * quality ties.
         */
        internal fun selectVoice(voices: Collection<Voice>, locale: Locale): Voice? {
            return voices.filter { voice ->
                voice.locale.language == locale.language &&
                    (locale.country.isEmpty() || voice.locale.country == locale.country) &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty()
            }.sortedWith(
                compareByDescending<Voice> { it.quality }
                    .thenBy { it.isNetworkConnectionRequired }
                    .thenBy { it.name }
            ).firstOrNull()
        }
    }

}
