package com.kadirjeager.pixelunbound.recorder

import android.content.Context
import android.os.UserManager
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepositoryImpl
import com.kadirjeager.pixelunbound.repositories.RecorderPhenotypeRepository
import com.kadirjeager.pixelunbound.repositories.RecorderPhenotypeRepositoryImpl
import com.kadirjeager.pixelunbound.repositories.RootShell
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_getBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import java.util.concurrent.TimeUnit

/**
 * Periodically and on-demand re-applies Pixel Unbound's Recorder feature flags to Pixel Recorder's
 * Stable Phenotype snapshots (GMS Phenotype v2 `app_phenotype_shared` and legacy app-local v1).
 *
 * When all four `persist.pu.recorder.*` toggles are disabled, the worker exits immediately without
 * spawning a root shell. When enabled and the on-disk snapshot is already up to date,
 * [RecorderPhenotypeSnapshot.apply] returns `null` so Recorder is not force-stopped.
 */
class RecorderPhenotypeSyncWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {

    companion object {
        private const val TAG = "RecorderPhenotypeSync"
        private const val PERIODIC_INTERVAL_HOURS = 6L
        private const val MAX_RETRY_ATTEMPTS = 3

        internal const val PERIODIC_WORK_NAME = "recorder_phenotype_sync_periodic"
        internal const val IMMEDIATE_WORK_NAME = "recorder_phenotype_sync_immediate"

        /**
         * Reads the current Recorder toggle state from `persist.pu.recorder.*` system properties.
         * Uses read-only `SystemProperties_getBoolean` and requires no root shell.
         */
        fun readRecorderConfig(): RecorderFlags.FeatureConfig = RecorderFlags.FeatureConfig(
            transcription = SystemProperties_getBoolean(
                DeviceConfigPropertiesRepository.RECORDER_TRANSCRIPTION,
                false
            ),
            summarization = SystemProperties_getBoolean(
                DeviceConfigPropertiesRepository.RECORDER_SUMMARIZATION,
                false
            ),
            speakerLabels = SystemProperties_getBoolean(
                DeviceConfigPropertiesRepository.RECORDER_SPEAKER_LABELS,
                false
            ),
            clearVoice = SystemProperties_getBoolean(
                DeviceConfigPropertiesRepository.RECORDER_CLEAR_VOICE,
                false
            )
        )

        /**
         * Ensures periodic sync is scheduled when any Recorder toggle is enabled, or cancelled
         * when all four toggles are disabled.
         */
        fun syncSchedule(context: Context, config: RecorderFlags.FeatureConfig) {
            if (config.anyEnabled) {
                schedulePeriodic(context)
            } else {
                cancelPeriodic(context)
            }
        }

        /**
         * Schedules a 6-hour periodic sync job if the user's credential-encrypted storage is
         * unlocked (Direct Boot safe).
         */
        fun schedulePeriodic(context: Context) {
            if (!isUserUnlocked(context)) return
            val request = PeriodicWorkRequestBuilder<RecorderPhenotypeSyncWorker>(
                PERIODIC_INTERVAL_HOURS,
                TimeUnit.HOURS
            )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            }.onFailure { error ->
                Log.w(TAG, "Failed to schedule periodic Recorder sync", error)
            }
        }

        /**
         * Enqueues an immediate unique one-time sync job (e.g. after boot, package replacement, or
         * a GMS Phenotype update broadcast) if the user is unlocked.
         */
        fun enqueueImmediate(context: Context) {
            if (!isUserUnlocked(context)) return
            val request = OneTimeWorkRequestBuilder<RecorderPhenotypeSyncWorker>()
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    IMMEDIATE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }.onFailure { error ->
                Log.w(TAG, "Failed to enqueue immediate Recorder sync", error)
            }
        }

        /**
         * Cancels the periodic sync job when all Recorder toggles are disabled (Direct Boot safe).
         */
        fun cancelPeriodic(context: Context) {
            if (!isUserUnlocked(context)) return
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
            }.onFailure { error ->
                Log.w(TAG, "Failed to cancel periodic Recorder sync", error)
            }
        }

        private fun isUserUnlocked(context: Context): Boolean {
            return context.getSystemService(UserManager::class.java)?.isUserUnlocked == true
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val config = readRecorderConfig()
        if (!config.anyEnabled) {
            return@withContext Result.success()
        }

        try {
            val repository = resolveRepository()
            val synced = repository.syncSnapshot(config)
            Log.d(TAG, "Recorder Phenotype snapshot sync completed (synced=$synced)")
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Recorder Phenotype snapshot sync failed (attempt=$runAttemptCount)", e)
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }

    private fun resolveRepository(): RecorderPhenotypeRepository {
        return runCatching {
            GlobalContext.getOrNull()?.get<RecorderPhenotypeRepository>()
        }.getOrNull() ?: run {
            val rootShell = RootShell()
            RecorderPhenotypeRepositoryImpl(
                applicationContext,
                rootShell,
                DeviceConfigPropertiesRepositoryImpl(rootShell)
            )
        }
    }

}
