package com.kadirjeager.pixelunbound.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.UserManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kadirjeager.pixelunbound.BuildConfig
import com.kadirjeager.pixelunbound.R
import com.kadirjeager.pixelunbound.ui.activities.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Periodically checks GitHub Releases (once per day when connected) and posts a single
 * notification whenever a newer stable release of Pixel Unbound is published.
 */
class AppUpdateWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {

    companion object {
        private const val TAG = "AppUpdateWorker"
        private const val PERIODIC_WORK_NAME = "app_update_check"
        private const val CHECK_INTERVAL_HOURS = 24L
        private const val CHANNEL_ID = "app_updates"
        private const val NOTIFICATION_ID = 10042
        private const val PREFS_NAME = "app_update_prefs"
        private const val KEY_LAST_NOTIFIED_TAG = "last_notified_tag"

        /**
         * Ensures the daily background update check is scheduled. Safe to call during startup;
         * skips when the device is still in Direct Boot locked state.
         */
        fun schedulePeriodic(context: Context) {
            if (!isUserUnlocked(context)) return
            runCatching {
                val request = PeriodicWorkRequestBuilder<AppUpdateWorker>(
                    CHECK_INTERVAL_HOURS,
                    TimeUnit.HOURS
                )
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }

        private fun isUserUnlocked(context: Context): Boolean {
            return runCatching {
                context.getSystemService(UserManager::class.java)?.isUserUnlocked == true
            }.getOrDefault(false)
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val update = try {
            AppUpdateChecker.fetchLatest(BuildConfig.VERSION_NAME)
        } catch (error: Throwable) {
            Log.d(TAG, "Update check skipped: ${error.message}")
            return@withContext Result.success()
        } ?: return@withContext Result.success()

        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_LAST_NOTIFIED_TAG, null) == update.tagName) {
            return@withContext Result.success()
        }

        if (postNotification(update)) {
            prefs.edit().putString(KEY_LAST_NOTIFIED_TAG, update.tagName).apply()
        }
        Result.success()
    }

    private fun postNotification(update: AppUpdate): Boolean {
        if (
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val manager = applicationContext.getSystemService(NotificationManager::class.java)
            ?: return false
        val channel = NotificationChannel(
            CHANNEL_ID,
            applicationContext.getString(R.string.update_notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = applicationContext.getString(R.string.update_notification_channel_desc)
        }
        manager.createNotificationChannel(channel)

        val openAppIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            applicationContext,
            NOTIFICATION_ID,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(
                applicationContext.getString(R.string.update_available_title, update.versionName)
            )
            .setContentText(
                applicationContext.getString(R.string.update_notification_body)
            )
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        return runCatching {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

}
