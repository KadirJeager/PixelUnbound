package com.kadirjeager.pixelunbound.repositories

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 *  Manages `persist.pu.*` system properties and inspects `device_config` for [PcsStatusRepository].
 */
interface DeviceConfigPropertiesRepository {

    companion object {
        const val DEBUG_PROPERTY_NAME = "persist.pu.debug"
        const val AS_NOTIFICATION_ORGANIZER = "persist.pu.as.notification_organizer"
        const val AS_GEMINI_DAILY_BRIEF = "persist.pu.as.gemini_daily_brief"
        const val AS_LIVE_TRANSLATE_LANGUAGE = "persist.pu.as.live_translate_language"
        const val AICORE_CALL_NOTES_LANGUAGE = "persist.pu.aicore.call_notes_language"
        const val AICORE_RECORDER_SUMMARY_LANGUAGE = "persist.pu.aicore.recorder_summary_language"
        const val AGENT_SCREENSHOTS_LANGUAGE = "persist.pu.agent.screenshots_language"
        const val WEATHER_SUMMARY_LANGUAGE = "persist.pu.weather.summary_language"
        const val JOURNAL_LANGUAGE = "persist.pu.journal.language"
        const val SAFETY_CAR_CRASH = "persist.pu.safetyhub.car_crash"
        const val RECORDER_TRANSCRIPTION = "persist.pu.recorder.transcription"
        const val RECORDER_SUMMARIZATION = "persist.pu.recorder.summarization"
        const val RECORDER_SPEAKER_LABELS = "persist.pu.recorder.speaker_labels"
        const val RECORDER_CLEAR_VOICE = "persist.pu.recorder.clear_voice"
    }

    suspend fun isAvailable(): Boolean
    suspend fun getConfig(namespace: String): List<DeviceConfigEntry>
    suspend fun getConfigValue(namespace: String, flag: String): String?
    suspend fun setProperty(name: String, value: String)
    suspend fun forceStopPackage(packageName: String)

    data class DeviceConfigEntry(
        val namespace: String,
        val flag: String,
        val value: String? = null
    )

}

class DeviceConfigPropertiesRepositoryImpl(
    private val rootShell: RootShell
) : DeviceConfigPropertiesRepository {

    companion object {
        private const val LIST = "device_config list"
        private const val GET = "device_config get"
        private const val SPLIT = "="
    }

    override suspend fun isAvailable(): Boolean = rootShell.isRootAvailable()

    override suspend fun getConfig(namespace: String): List<DeviceConfigPropertiesRepository.DeviceConfigEntry> {
        return withContext(Dispatchers.IO) {
            val result = rootShell.run("$LIST ${RootShell.q(namespace)}")
            if (!result.isSuccess) return@withContext emptyList()
            result.out.mapNotNull { line ->
                val idx = line.indexOf(SPLIT)
                if (idx <= 0) return@mapNotNull null
                DeviceConfigPropertiesRepository.DeviceConfigEntry(
                    namespace = namespace,
                    flag = line.substring(0, idx),
                    value = line.substring(idx + 1)
                )
            }
        }
    }

    override suspend fun getConfigValue(namespace: String, flag: String): String? {
        return withContext(Dispatchers.IO) {
            val result = rootShell.run("$GET ${RootShell.q(namespace)} ${RootShell.q(flag)}")
            val value = result.out.firstOrNull()?.trim()?.takeIf {
                result.isSuccess && it.isNotEmpty() && !it.equals("null", ignoreCase = true)
            }
            value ?: getConfig(namespace).firstOrNull { it.flag == flag }?.value?.takeIf { it.isNotEmpty() }
        }
    }

    override suspend fun setProperty(name: String, value: String) {
        withContext(Dispatchers.IO) {
            rootShell.run("setprop ${RootShell.q(name)} ${RootShell.q(value)}")
        }
    }

    override suspend fun forceStopPackage(packageName: String) {
        withContext(Dispatchers.IO) {
            rootShell.run("am force-stop ${RootShell.q(packageName)}")
        }
    }

}
