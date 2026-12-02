package com.kadirjeager.pixelunbound.xposed

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import de.robv.android.xposed.XposedBridge
import java.util.Locale

/**
 * Checks whether on-device speech recognition (SODA) supports a locale through Android's public
 * [SpeechRecognizer.checkRecognitionSupport] API, caching the asynchronous result on startup.
 */
internal class OnDeviceSpeechSupport(private val tag: String, private val locale: Locale) {

    @Volatile
    var isSupported = false
        private set

    fun start(context: Context) {
        Handler(Looper.getMainLooper()).post {
            try {
                check(context)
            } catch (e: Exception) {
                log("Unable to check on-device speech support for ${locale.toLanguageTag()}: $e")
            }
        }
    }

    private fun check(context: Context) {
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            log("On-device speech recognition is not available")
            return
        }
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
        recognizer.checkRecognitionSupport(
            intent,
            context.mainExecutor,
            object : RecognitionSupportCallback {
                override fun onSupportResult(support: RecognitionSupport) {
                    val languages = support.installedOnDeviceLanguages +
                        support.supportedOnDeviceLanguages +
                        support.pendingOnDeviceLanguages
                    isSupported = languages.any { it.matches(locale) }
                    log("On-device speech support for ${locale.toLanguageTag()}: $isSupported")
                    recognizer.destroy()
                }

                override fun onError(error: Int) {
                    log("On-device speech support check for ${locale.toLanguageTag()} failed: $error")
                    recognizer.destroy()
                }
            }
        )
    }

    private fun String.matches(locale: Locale): Boolean {
        val other = Locale.forLanguageTag(this)
        if (!other.language.equals(locale.language, ignoreCase = true)) return false
        return other.country.isEmpty() || locale.country.isEmpty() ||
            other.country.equals(locale.country, ignoreCase = true)
    }

    private fun log(message: String) {
        XposedBridge.log("$tag: $message")
    }

}
