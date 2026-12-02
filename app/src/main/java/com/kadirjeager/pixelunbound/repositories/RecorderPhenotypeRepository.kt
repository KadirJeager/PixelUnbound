package com.kadirjeager.pixelunbound.repositories

import android.content.Context
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_RECORDER
import com.kadirjeager.pixelunbound.recorder.RecorderFlags
import com.kadirjeager.pixelunbound.recorder.RecorderPhenotypeSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Applies Pixel Unbound's Recorder feature flags directly to Pixel Recorder's Stable Phenotype
 * snapshots via root (both GMS Phenotype v2 `app_phenotype_shared` and legacy app-local v1 `.pb`).
 *
 * Combined with `TtsSodaHooks` inside `com.google.android.tts`, this enables Recorder features
 * in the device's system language without injecting Xposed into `com.google.android.apps.recorder`.
 */
interface RecorderPhenotypeRepository {
    suspend fun syncSnapshot(config: RecorderFlags.FeatureConfig, locale: Locale = Locale.getDefault()): Boolean
}

class RecorderPhenotypeRepositoryImpl(
    private val context: Context,
    private val rootShell: RootShell,
    private val deviceConfigPropertiesRepository: DeviceConfigPropertiesRepository
) : RecorderPhenotypeRepository {

    companion object {
        private const val GMS_PHENOTYPE_SHARED_DIR =
            "/data/user/0/com.google.android.gms/app_phenotype_shared"
        private const val RECORDER_LOGICAL_PACKAGE =
            "$PACKAGE_NAME_RECORDER#$PACKAGE_NAME_RECORDER"
        private const val LEGACY_SNAPSHOT_PATH =
            "/data/data/$PACKAGE_NAME_RECORDER/files/phenotype/shared/$RECORDER_LOGICAL_PACKAGE.pb"
    }

    override suspend fun syncSnapshot(
        config: RecorderFlags.FeatureConfig,
        locale: Locale
    ): Boolean = withContext(Dispatchers.IO) {
        if (!config.anyEnabled || !rootShell.isRootAvailable()) return@withContext false

        val targets = discoverSnapshotPaths()
        if (targets.isEmpty()) return@withContext false

        var anyMutated = false
        var allSucceeded = true

        for (target in targets) {
            val existing = runCatching { rootShell.read(target.path, context.cacheDir) }
                .getOrNull() ?: continue
            val updated = RecorderPhenotypeSnapshot.apply(existing, config, locale) ?: continue
            if (!anyMutated) {
                deviceConfigPropertiesRepository.forceStopPackage(PACKAGE_NAME_RECORDER)
                anyMutated = true
            }
            if (!writeAtomic(target.path, updated, target.mode)) {
                allSucceeded = false
            }
        }

        allSucceeded
    }

    private data class SnapshotTarget(val path: String, val mode: String)

    private fun discoverSnapshotPaths(): List<SnapshotTarget> {
        val result = ArrayList<SnapshotTarget>()

        // Dynamically locate Recorder's GMS Phenotype v2 snapshot(s) in app_phenotype_shared
        val findCmd = "grep -rla ${RootShell.q(RECORDER_LOGICAL_PACKAGE)} ${RootShell.q(GMS_PHENOTYPE_SHARED_DIR)} 2>/dev/null || true"
        val grepRes = rootShell.run(findCmd)
        if (grepRes.isSuccess) {
            grepRes.out
                .map { it.trim() }
                .filter { it.endsWith(".pb") && it.startsWith(GMS_PHENOTYPE_SHARED_DIR) }
                .distinct()
                .forEach { path -> result.add(SnapshotTarget(path, "644")) }
        }

        // Also include legacy app-local v1 snapshot if present
        if (rootShell.run("test -f ${RootShell.q(LEGACY_SNAPSHOT_PATH)}").isSuccess) {
            result.add(SnapshotTarget(LEGACY_SNAPSHOT_PATH, "600"))
        }

        return result
    }

    private fun writeAtomic(targetPath: String, content: ByteArray, mode: String): Boolean {
        val tempFile = File(context.cacheDir.apply { mkdirs() }, "recorder_pheno_write.tmp")
        tempFile.writeBytes(content)
        return try {
            val qTemp = RootShell.q(tempFile.path)
            val qTarget = RootShell.q(targetPath)
            val qStaging = RootShell.q("$targetPath.tmp")
            val cmd = buildString {
                append("OWNER=$(stat -c '%u:%g' $qTarget 2>/dev/null || true); ")
                append("cp $qTemp $qStaging && ")
                append("if [ -n \"\$OWNER\" ]; then chown \"\$OWNER\" $qStaging; fi && ")
                append("chmod $mode $qStaging && ")
                append("mv $qStaging $qTarget && ")
                append("restorecon $qTarget >/dev/null 2>&1 || true")
            }
            rootShell.run(cmd).isSuccess
        } finally {
            tempFile.delete()
        }
    }

}
