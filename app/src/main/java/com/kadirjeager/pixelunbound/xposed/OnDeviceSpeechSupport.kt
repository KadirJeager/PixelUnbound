package com.kadirjeager.pixelunbound.xposed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserManager
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import de.robv.android.xposed.XposedBridge
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Checks whether on-device speech recognition (SODA) supports a locale through Android's public
 * [SpeechRecognizer.checkRecognitionSupport] API, caching the asynchronous result once resolved.
 *
 * If Dialer starts during Direct Boot (before credential-encrypted storage and Google Speech
 * Services unlock), `isOnDeviceRecognitionAvailable` initially returns `false`. Rather than
 * latching `false` for the lifetime of the process, this helper defers/retries after
 * [Intent.ACTION_USER_UNLOCKED] and allows rate-limited re-checks on demand until a real result
 * is returned.
 */
internal class OnDeviceSpeechSupport(private val tag: String, private val locale: Locale) {

    @Volatile
    private var supported = false

    @Volatile
    private var appContext: Context? = null

    private val resolved = AtomicBoolean(false)
    private val checking = AtomicBoolean(false)
    private val unlockReceiverRegistered = AtomicBoolean(false)
    private val unavailableLogged = AtomicBoolean(false)
    private val lastAttemptElapsedMs = AtomicLong(0L)

    val isSupported: Boolean
        get() {
            if (!supported && !resolved.get()) {
                maybeRetryOnDemand()
            }
            return supported
        }

    fun start(context: Context) {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        if (!isUserUnlocked(ctx)) {
            registerUnlockRetry(ctx)
        }
        scheduleCheck(ctx, delayMs = 0L)
    }

    private fun maybeRetryOnDemand() {
        val ctx = appContext ?: return
        if (!isUserUnlocked(ctx)) {
            registerUnlockRetry(ctx)
            return
        }
        val now = SystemClock.elapsedRealtime()
        val last = lastAttemptElapsedMs.get()
        if (last != 0L && now - last < RETRY_COOLDOWN_MS) return
        if (checking.get()) return
        scheduleCheck(ctx, delayMs = 0L)
    }

    private fun registerUnlockRetry(context: Context) {
        if (!unlockReceiverRegistered.compareAndSet(false, true)) return
        try {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent?) {
                    if (intent?.action != Intent.ACTION_USER_UNLOCKED) return
                    runCatching { context.unregisterReceiver(this) }
                    if (!resolved.get()) {
                        log("User unlocked; rechecking on-device speech support for ${locale.toLanguageTag()}")
                        scheduleCheck(context, delayMs = UNLOCK_RETRY_DELAY_MS)
                    }
                }
            }
            context.registerReceiver(
                receiver,
                IntentFilter(Intent.ACTION_USER_UNLOCKED),
                Context.RECEIVER_NOT_EXPORTED
            )
        } catch (e: Exception) {
            unlockReceiverRegistered.set(false)
            log("Unable to observe user unlock for speech support: $e")
        }
    }

    private fun scheduleCheck(context: Context, delayMs: Long) {
        val task = Runnable {
            try {
                check(context)
            } catch (e: Exception) {
                checking.set(false)
                lastAttemptElapsedMs.set(SystemClock.elapsedRealtime())
                log("Unable to check on-device speech support for ${locale.toLanguageTag()}: $e")
            }
        }
        val handler = Handler(Looper.getMainLooper())
        if (delayMs > 0L) {
            handler.postDelayed(task, delayMs)
        } else {
            handler.post(task)
        }
    }

    private fun check(context: Context) {
        if (resolved.get() || !checking.compareAndSet(false, true)) return
        lastAttemptElapsedMs.set(SystemClock.elapsedRealtime())
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            checking.set(false)
            if (!isUserUnlocked(context)) {
                registerUnlockRetry(context)
            }
            if (unavailableLogged.compareAndSet(false, true)) {
                log("On-device speech recognition is not available")
            }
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
                    supported = languages.any { matchesLocale(it, locale) }
                    resolved.set(true)
                    checking.set(false)
                    log("On-device speech support for ${locale.toLanguageTag()}: $supported")
                    recognizer.destroy()
                }

                override fun onError(error: Int) {
                    checking.set(false)
                    lastAttemptElapsedMs.set(SystemClock.elapsedRealtime())
                    log("On-device speech support check for ${locale.toLanguageTag()} failed: $error")
                    recognizer.destroy()
                }
            }
        )
    }

    private fun isUserUnlocked(context: Context): Boolean {
        return runCatching {
            context.getSystemService(UserManager::class.java)?.isUserUnlocked ?: true
        }.getOrDefault(true)
    }

    private fun log(message: String) {
        XposedBridge.log("$tag: $message")
    }

    companion object {
        private const val UNLOCK_RETRY_DELAY_MS = 2_000L
        private const val RETRY_COOLDOWN_MS = 15_000L

        internal fun matchesLocale(candidate: String, locale: Locale): Boolean {
            val other = Locale.forLanguageTag(candidate)
            if (!other.language.equals(locale.language, ignoreCase = true)) return false
            return other.country.isEmpty() || locale.country.isEmpty() ||
                other.country.equals(locale.country, ignoreCase = true)
        }
    }

}
