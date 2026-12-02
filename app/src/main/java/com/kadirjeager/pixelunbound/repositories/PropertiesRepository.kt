package com.kadirjeager.pixelunbound.repositories

import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AGENT
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AIC
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AS
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_JOURNAL
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_RECORDER
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_SAFETY
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_WEATHER
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AGENT_SCREENSHOTS_LANGUAGE
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AICORE_CALL_NOTES_LANGUAGE
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AICORE_RECORDER_SUMMARY_LANGUAGE
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AS_GEMINI_DAILY_BRIEF
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AS_LIVE_TRANSLATE_LANGUAGE
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AS_NOTIFICATION_ORGANIZER
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.DEBUG_PROPERTY_NAME
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.JOURNAL_LANGUAGE
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.RECORDER_CLEAR_VOICE
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.RECORDER_SPEAKER_LABELS
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.RECORDER_SUMMARIZATION
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.RECORDER_TRANSCRIPTION
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.SAFETY_CAR_CRASH
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.WEATHER_SUMMARY_LANGUAGE
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_getBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

interface PropertiesRepository {

    val state: StateFlow<State>

    suspend fun setDebug(enabled: Boolean)
    suspend fun setAsNotificationOrganizer(enabled: Boolean)
    suspend fun setAsGeminiDailyBrief(enabled: Boolean)
    suspend fun setAsLiveTranslateLanguage(enabled: Boolean)
    suspend fun setAiCoreCallNotesLanguage(enabled: Boolean)
    suspend fun setAgentScreenshotsLanguage(enabled: Boolean)
    suspend fun setWeatherSummaryLanguage(enabled: Boolean)
    suspend fun setJournalLanguage(enabled: Boolean)
    suspend fun setSafetyCarCrash(enabled: Boolean)
    suspend fun setRecorderTranscription(enabled: Boolean)
    suspend fun setRecorderSummarization(enabled: Boolean)
    suspend fun setRecorderSpeakerLabels(enabled: Boolean)
    suspend fun setRecorderClearVoice(enabled: Boolean)

    data class State(
        val debug: Boolean = false,
        val asNotificationOrganizer: Boolean = false,
        val asGeminiDailyBrief: Boolean = false,
        val asLiveTranslateLanguage: Boolean = false,
        val aicoreCallNotesLanguage: Boolean = false,
        val agentScreenshotsLanguage: Boolean = false,
        val weatherSummaryLanguage: Boolean = false,
        val journalLanguage: Boolean = false,
        val safetyCarCrash: Boolean = false,
        val recorderTranscription: Boolean = false,
        val recorderSummarization: Boolean = false,
        val aicoreRecorderSummaryLanguage: Boolean = false,
        val recorderSpeakerLabels: Boolean = false,
        val recorderClearVoice: Boolean = false
    )

}

@OptIn(ExperimentalCoroutinesApi::class)
class PropertiesRepositoryImpl(
    private val deviceConfigPropertiesRepository: DeviceConfigPropertiesRepository
) : PropertiesRepository {

    private val refreshBus = MutableStateFlow(System.currentTimeMillis())
    private val scope = MainScope()

    override val state = refreshBus.mapLatest {
        getState()
    }.flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.Eagerly, getState())

    override suspend fun setDebug(enabled: Boolean) {
        deviceConfigPropertiesRepository.setProperty(DEBUG_PROPERTY_NAME, enabled.toString())
        refreshBus.emit(System.currentTimeMillis())
    }

    override suspend fun setAsNotificationOrganizer(enabled: Boolean) =
        updateBoolean(AS_NOTIFICATION_ORGANIZER, enabled, PACKAGE_NAME_AS)

    override suspend fun setAsGeminiDailyBrief(enabled: Boolean) =
        updateBoolean(AS_GEMINI_DAILY_BRIEF, enabled, PACKAGE_NAME_AS)

    override suspend fun setAsLiveTranslateLanguage(enabled: Boolean) =
        updateBoolean(AS_LIVE_TRANSLATE_LANGUAGE, enabled, PACKAGE_NAME_AS)

    override suspend fun setAiCoreCallNotesLanguage(enabled: Boolean) =
        updateBoolean(AICORE_CALL_NOTES_LANGUAGE, enabled, PACKAGE_NAME_AIC)

    override suspend fun setAgentScreenshotsLanguage(enabled: Boolean) =
        updateBoolean(AGENT_SCREENSHOTS_LANGUAGE, enabled, PACKAGE_NAME_AGENT)

    override suspend fun setWeatherSummaryLanguage(enabled: Boolean) =
        updateBoolean(WEATHER_SUMMARY_LANGUAGE, enabled, PACKAGE_NAME_WEATHER)

    override suspend fun setJournalLanguage(enabled: Boolean) =
        updateBoolean(JOURNAL_LANGUAGE, enabled, PACKAGE_NAME_JOURNAL)

    override suspend fun setSafetyCarCrash(enabled: Boolean) =
        updateBoolean(SAFETY_CAR_CRASH, enabled, PACKAGE_NAME_SAFETY)

    override suspend fun setRecorderTranscription(enabled: Boolean) =
        updateBoolean(RECORDER_TRANSCRIPTION, enabled, PACKAGE_NAME_RECORDER)

    override suspend fun setRecorderSummarization(enabled: Boolean) {
        val value = enabled.toString()
        deviceConfigPropertiesRepository.setProperty(RECORDER_SUMMARIZATION, value)
        deviceConfigPropertiesRepository.setProperty(AICORE_RECORDER_SUMMARY_LANGUAGE, value)
        deviceConfigPropertiesRepository.forceStopPackage(PACKAGE_NAME_RECORDER)
        deviceConfigPropertiesRepository.forceStopPackage(PACKAGE_NAME_AIC)
        refreshBus.emit(System.currentTimeMillis())
    }

    override suspend fun setRecorderSpeakerLabels(enabled: Boolean) =
        updateBoolean(RECORDER_SPEAKER_LABELS, enabled, PACKAGE_NAME_RECORDER)

    override suspend fun setRecorderClearVoice(enabled: Boolean) =
        updateBoolean(RECORDER_CLEAR_VOICE, enabled, PACKAGE_NAME_RECORDER)

    private suspend fun updateBoolean(property: String, enabled: Boolean, packageName: String) {
        deviceConfigPropertiesRepository.setProperty(property, enabled.toString())
        deviceConfigPropertiesRepository.forceStopPackage(packageName)
        refreshBus.emit(System.currentTimeMillis())
    }

    private fun getState(): PropertiesRepository.State {
        return PropertiesRepository.State(
            debug = SystemProperties_getBoolean(DEBUG_PROPERTY_NAME, false),
            asNotificationOrganizer = SystemProperties_getBoolean(AS_NOTIFICATION_ORGANIZER, false),
            asGeminiDailyBrief = SystemProperties_getBoolean(AS_GEMINI_DAILY_BRIEF, false),
            asLiveTranslateLanguage = SystemProperties_getBoolean(AS_LIVE_TRANSLATE_LANGUAGE, false),
            aicoreCallNotesLanguage = SystemProperties_getBoolean(AICORE_CALL_NOTES_LANGUAGE, false),
            agentScreenshotsLanguage = SystemProperties_getBoolean(AGENT_SCREENSHOTS_LANGUAGE, false),
            weatherSummaryLanguage = SystemProperties_getBoolean(WEATHER_SUMMARY_LANGUAGE, false),
            journalLanguage = SystemProperties_getBoolean(JOURNAL_LANGUAGE, false),
            safetyCarCrash = SystemProperties_getBoolean(SAFETY_CAR_CRASH, false),
            recorderTranscription = SystemProperties_getBoolean(RECORDER_TRANSCRIPTION, false),
            recorderSummarization = SystemProperties_getBoolean(RECORDER_SUMMARIZATION, false),
            aicoreRecorderSummaryLanguage = SystemProperties_getBoolean(AICORE_RECORDER_SUMMARY_LANGUAGE, false),
            recorderSpeakerLabels = SystemProperties_getBoolean(RECORDER_SPEAKER_LABELS, false),
            recorderClearVoice = SystemProperties_getBoolean(RECORDER_CLEAR_VOICE, false)
        )
    }

}
