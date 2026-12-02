package com.kadirjeager.pixelunbound.xposed

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserManager
import android.telecom.TelecomManager
import de.robv.android.xposed.XposedBridge
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Recovers Google Phone (`com.google.android.dialer`) when it boots during Direct Boot before the
 * user unlocks the device.
 *
 * Official PCS (`com.kieronquinn.app.pcs`) is not Direct Boot aware for its Phone settings
 * provider, so a Dialer process started while locked misses every PCS-managed flag override, and
 * Credential Encrypted (CE) storage (MDD voice packs, flag store cache, Google Speech Services) is
 * unavailable during initialization. Once [Intent.ACTION_USER_UNLOCKED] fires and Dialer is idle
 * in the background with no active call, terminating this stale process lets Android spawn a clean
 * unlocked process on the next interaction or incoming call.
 */
internal object DirectBootRecovery {

    private const val TAG = "PhoneHooks"
    private const val UNLOCK_GRACE_MS = 4_000L
    private const val BUSY_RETRY_MS = 15_000L
    private const val MAX_RETRY_ATTEMPTS = 20

    private val armed = AtomicBoolean(false)
    private val unlocked = AtomicBoolean(false)
    private val restarted = AtomicBoolean(false)
    private val startedActivities = AtomicInteger(0)

    internal enum class Action {
        EXIT_NOW,
        DEFER,
        GIVE_UP
    }

    internal fun evaluateRestart(
        userUnlocked: Boolean,
        foregroundActivities: Int,
        callActive: Boolean,
        attempt: Int,
        maxAttempts: Int = MAX_RETRY_ATTEMPTS
    ): Action {
        if (!userUnlocked) return Action.DEFER
        if (foregroundActivities <= 0 && !callActive) return Action.EXIT_NOW
        return if (attempt < maxAttempts) Action.DEFER else Action.GIVE_UP
    }

    fun scheduleIfLocked(application: Application) {
        val isUnlocked = runCatching {
            application.getSystemService(UserManager::class.java)?.isUserUnlocked ?: true
        }.getOrDefault(true)
        if (isUnlocked) return
        if (!armed.compareAndSet(false, true)) return

        log("Dialer started during Direct Boot; scheduling clean restart after user unlock so PCS and on-device speech initialize")

        val mainHandler = Handler(Looper.getMainLooper())
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivities.incrementAndGet()
            }

            override fun onActivityStopped(activity: Activity) {
                val remaining = startedActivities.decrementAndGet().coerceAtLeast(0)
                if (remaining == 0 && unlocked.get() && !restarted.get()) {
                    mainHandler.postDelayed({ attemptRestart(application, mainHandler, 0) }, UNLOCK_GRACE_MS)
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        try {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent?) {
                    if (intent?.action != Intent.ACTION_USER_UNLOCKED) return
                    runCatching { application.unregisterReceiver(this) }
                    if (unlocked.compareAndSet(false, true)) {
                        mainHandler.postDelayed({ attemptRestart(application, mainHandler, 0) }, UNLOCK_GRACE_MS)
                    }
                }
            }
            application.registerReceiver(
                receiver,
                IntentFilter(Intent.ACTION_USER_UNLOCKED),
                Context.RECEIVER_NOT_EXPORTED
            )
            // Handle narrow race where user unlocked between initial check and registerReceiver.
            val unlockedNow = runCatching {
                application.getSystemService(UserManager::class.java)?.isUserUnlocked ?: false
            }.getOrDefault(false)
            if (unlockedNow && unlocked.compareAndSet(false, true)) {
                runCatching { application.unregisterReceiver(receiver) }
                mainHandler.postDelayed({ attemptRestart(application, mainHandler, 0) }, UNLOCK_GRACE_MS)
            }
        } catch (error: Throwable) {
            armed.set(false)
            log("Unable to schedule Direct Boot recovery: $error")
        }
    }

    private fun attemptRestart(application: Application, handler: Handler, attempt: Int) {
        if (restarted.get()) return
        val userUnlocked = runCatching {
            application.getSystemService(UserManager::class.java)?.isUserUnlocked ?: false
        }.getOrDefault(false)
        val callActive = isCallActive(application)
        when (evaluateRestart(userUnlocked, startedActivities.get(), callActive, attempt)) {
            Action.EXIT_NOW -> {
                if (restarted.compareAndSet(false, true)) {
                    log("Exiting Direct Boot Dialer process after user unlock so PCS and Pixel Unbound reinitialize cleanly")
                    Process.killProcess(Process.myPid())
                }
            }
            Action.DEFER -> {
                if (attempt == 0) {
                    log("Deferring Direct Boot Dialer restart (activities=${startedActivities.get()}, callActive=$callActive)")
                }
                handler.postDelayed({ attemptRestart(application, handler, attempt + 1) }, BUSY_RETRY_MS)
            }
            Action.GIVE_UP -> {
                log("Skipped Direct Boot Dialer restart after $MAX_RETRY_ATTEMPTS deferred attempts")
            }
        }
    }

    private fun isCallActive(context: Context): Boolean {
        val audioMode = runCatching {
            context.getSystemService(AudioManager::class.java)?.mode
        }.getOrNull()
        if (audioMode != null && audioMode != AudioManager.MODE_NORMAL) {
            return true
        }
        val telecomInCall = runCatching {
            context.getSystemService(TelecomManager::class.java)?.isInCall == true
        }.getOrDefault(false)
        return telecomInCall
    }

    private fun log(message: String) = XposedBridge.log("$TAG: $message")

}
