package com.kadirjeager.pixelunbound.recorder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_RECORDER

/**
 * Receives boot completion, app update, and GMS Phenotype update broadcasts to keep Pixel
 * Recorder's Stable Phenotype snapshot synchronized with Pixel Unbound's `persist.pu.recorder.*`
 * toggles.
 *
 * Performs no blocking I/O on the main thread: it only checks read-only system properties and
 * enqueues idempotent WorkManager jobs.
 */
class RecorderSyncReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "RecorderSyncReceiver"

        const val ACTION_PHENOTYPE_UPDATE = "com.google.android.gms.phenotype.UPDATE"
        const val EXTRA_PHENOTYPE_PACKAGE_NAME = "com.google.android.gms.phenotype.PACKAGE_NAME"

        /**
         * Returns `true` if a `com.google.android.gms.phenotype.UPDATE` broadcast with
         * [packageNameExtra] should trigger a Recorder snapshot sync.
         *
         * If [packageNameExtra] is present and non-blank, only Recorder packages (e.g.
         * `com.google.android.apps.recorder` or
         * `com.google.android.apps.recorder#com.google.android.apps.recorder`) match. If the extra
         * is absent or blank, sync is allowed so generic updates are not missed.
         */
        fun shouldHandlePhenotypeUpdate(packageNameExtra: String?): Boolean {
            if (packageNameExtra.isNullOrBlank()) return true
            return packageNameExtra.contains(PACKAGE_NAME_RECORDER)
        }

        /**
         * Returns `true` when [action] (with optional [phenotypePackageExtra]) should trigger a
         * Recorder Phenotype sync under [config].
         */
        fun shouldTriggerSync(
            action: String?,
            phenotypePackageExtra: String?,
            config: RecorderFlags.FeatureConfig
        ): Boolean {
            if (!config.anyEnabled) return false
            return when (action) {
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED -> true
                ACTION_PHENOTYPE_UPDATE -> shouldHandlePhenotypeUpdate(phenotypePackageExtra)
                else -> false
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val phenotypePackage = if (action == ACTION_PHENOTYPE_UPDATE) {
            intent.getStringExtra(EXTRA_PHENOTYPE_PACKAGE_NAME)
        } else {
            null
        }
        val config = RecorderPhenotypeSyncWorker.readRecorderConfig()
        if (!shouldTriggerSync(action, phenotypePackage, config)) {
            return
        }
        Log.d(TAG, "Scheduling Recorder Phenotype sync for action=$action")
        RecorderPhenotypeSyncWorker.schedulePeriodic(context)
        RecorderPhenotypeSyncWorker.enqueueImmediate(context)
    }

}
