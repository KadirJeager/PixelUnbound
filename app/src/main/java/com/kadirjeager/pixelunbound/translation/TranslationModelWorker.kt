package com.kadirjeager.pixelunbound.translation

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Downloads the English <-> phone-language ML Kit model in the background when connected to a
 * network.
 */
class TranslationModelWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {

    companion object {
        private const val TAG = "TranslationModel"
        private const val WORK_NAME = "translation_model"

        /** Schedules a unique background download request for the current phone language model. */
        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<TranslationModelWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val target = PhoneLanguageTranslator.targetLanguage() ?: return@withContext Result.success()
        try {
            PhoneLanguageTranslator.downloadModel(target)
            Log.i(TAG, "Translation model for $target ready")
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Translation model for $target not downloaded", e)
            Result.retry()
        }
    }

}
