package com.kadirjeager.pixelunbound.repositories

import com.kadirjeager.pixelunbound.BuildConfig
import com.kadirjeager.pixelunbound.update.AppUpdate
import com.kadirjeager.pixelunbound.update.AppUpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates in-app GitHub Releases update checks and caches the latest check result in memory.
 */
interface AppUpdateRepository {

    sealed interface CheckResult {
        data class UpdateAvailable(val update: AppUpdate) : CheckResult
        data object UpToDate : CheckResult
        data class Failed(val error: Throwable) : CheckResult
    }

    val availableUpdate: StateFlow<AppUpdate?>

    suspend fun checkForUpdates(force: Boolean = false): CheckResult

}

class AppUpdateRepositoryImpl : AppUpdateRepository {

    companion object {
        private const val AUTO_CHECK_INTERVAL_MS = 30 * 60 * 1000L
    }

    private val _availableUpdate = MutableStateFlow<AppUpdate?>(null)
    override val availableUpdate: StateFlow<AppUpdate?> = _availableUpdate.asStateFlow()

    private val lastCheckedAt = AtomicLong(0L)

    override suspend fun checkForUpdates(force: Boolean): AppUpdateRepository.CheckResult {
        val now = System.currentTimeMillis()
        val last = lastCheckedAt.get()
        if (!force && last != 0L && now - last < AUTO_CHECK_INTERVAL_MS) {
            val cached = _availableUpdate.value
            return if (cached != null) {
                AppUpdateRepository.CheckResult.UpdateAvailable(cached)
            } else {
                AppUpdateRepository.CheckResult.UpToDate
            }
        }

        return withContext(Dispatchers.IO) {
            try {
                val update = AppUpdateChecker.fetchLatest(BuildConfig.VERSION_NAME)
                lastCheckedAt.set(System.currentTimeMillis())
                _availableUpdate.value = update
                if (update != null) {
                    AppUpdateRepository.CheckResult.UpdateAvailable(update)
                } else {
                    AppUpdateRepository.CheckResult.UpToDate
                }
            } catch (error: Throwable) {
                AppUpdateRepository.CheckResult.Failed(error)
            }
        }
    }

}
