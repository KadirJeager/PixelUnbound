package com.kadirjeager.pixelunbound.ui

import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AGENT
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AIC
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AS
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_HEALTH
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_JOURNAL
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PCS
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PHONE
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_RECORDER
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_SAFETY
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_WEATHER
import com.kadirjeager.pixelunbound.providers.XposedStateProvider
import com.kadirjeager.pixelunbound.recorder.RecorderFlags
import com.kadirjeager.pixelunbound.recorder.RecorderPhenotypeSyncWorker
import com.kadirjeager.pixelunbound.repositories.AppUpdateRepository
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository
import com.kadirjeager.pixelunbound.repositories.PcsPhoneFeature
import com.kadirjeager.pixelunbound.repositories.PcsProxy
import com.kadirjeager.pixelunbound.repositories.PcsStatus
import com.kadirjeager.pixelunbound.repositories.PcsStatusRepository
import com.kadirjeager.pixelunbound.repositories.PropertiesRepository
import com.kadirjeager.pixelunbound.repositories.RecorderPhenotypeRepository
import com.kadirjeager.pixelunbound.repositories.SettingsRepository
import com.kadirjeager.pixelunbound.repositories.SettingsRepository.CallScreenMode
import com.kadirjeager.pixelunbound.repositories.SettingsRepository.SharpieCountryMode
import com.kadirjeager.pixelunbound.repositories.VoicePackRepository
import com.kadirjeager.pixelunbound.translation.PhoneLanguageTranslator
import com.kadirjeager.pixelunbound.translation.TranslationModelWorker
import com.kadirjeager.pixelunbound.update.AppUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Snapshot of all Google Phone settings persisted in Pixel Unbound's Direct Boot repository.
 */
data class PhoneSettingsUiState(
    val callScreenMode: CallScreenMode = CallScreenMode.DUPLEX,
    val dobbyPhoneLanguage: Boolean = false,
    val sharpieCountryMode: SharpieCountryMode = SharpieCountryMode.ALLOW_ALL,
    val sharpieCountry: String = "US",
    val sharpiePhoneLanguage: Boolean = false,
    val atlasPhoneLanguage: Boolean = false,
    val atlasEveryNumber: Boolean = false,
    val beeslyPhoneLanguage: Boolean = false,
    val xatuAllowMetered: Boolean = true,
    val xatuPhoneLanguage: Boolean = false,
    val xatuEveryNumber: Boolean = false,
    val stringsPhoneLanguage: Boolean = false,
    val fermatModeFix: Boolean = true,
    val fermatPhoneLanguage: Boolean = false,
    val disclaimerCountryFallback: Boolean = true,
    val callRecordingBeep: Boolean = true,
    val extraFeatureGates: Boolean = true,
    val debugLogging: Boolean = false
)

/**
 * Unified immutable UI state rendered by [com.kadirjeager.pixelunbound.ui.screens.MainScreen].
 */
data class UiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isRestartingPhone: Boolean = false,
    val phoneRestartPending: Boolean = false,
    val xposedEnabled: Boolean = false,
    val pcsStatus: PcsStatus = PcsStatus(),
    val properties: PropertiesRepository.State = PropertiesRepository.State(),
    val phoneSettings: PhoneSettingsUiState = PhoneSettingsUiState(),
    val callScreenPackState: VoicePackRepository.State = VoicePackRepository.State.Checking,
    val takeAMessagePackState: VoicePackRepository.State = VoicePackRepository.State.Checking,
    val holdForMePackState: VoicePackRepository.State = VoicePackRepository.State.Checking,
    val translationTargetLanguage: String? = null,
    val translationModelReady: Boolean = false,
    val translationDownloading: Boolean = false,
    val installedPackages: Set<String> = emptySet(),
    val availableUpdate: AppUpdate? = null,
    val isCheckingUpdates: Boolean = false
)

/**
 * One-shot UI notifications emitted by [MainViewModel] for Snackbar presentation.
 */
sealed interface UiEvent {
    data object PhoneRestarted : UiEvent
    data object RootRequired : UiEvent
    data object TranslationDownloadQueued : UiEvent
    data object AppUpToDate : UiEvent
    data object UpdateCheckFailed : UiEvent
    data class ActionFailed(val message: String) : UiEvent
}

/**
 * Coordinates diagnostic checks, settings mutations, voice pack synthesis,
 * translation model downloads, and target app restarts for the Pixel Unbound UI.
 */
class MainViewModel(
    context: Context,
    private val pcsStatusRepository: PcsStatusRepository,
    private val propertiesRepository: PropertiesRepository,
    private val deviceConfigPropertiesRepository: DeviceConfigPropertiesRepository,
    private val recorderPhenotypeRepository: RecorderPhenotypeRepository,
    private val appUpdateRepository: AppUpdateRepository,
    private val settingsRepository: SettingsRepository,
    private val callScreenPackRepository: VoicePackRepository,
    private val takeAMessagePackRepository: VoicePackRepository,
    private val holdForMePackRepository: VoicePackRepository
) : ViewModel() {

    companion object {
        private val INSPECTED_PACKAGES = listOf(
            PACKAGE_NAME_PCS,
            PACKAGE_NAME_PHONE,
            PACKAGE_NAME_AS,
            PACKAGE_NAME_AIC,
            PACKAGE_NAME_AGENT,
            PACKAGE_NAME_WEATHER,
            PACKAGE_NAME_JOURNAL,
            PACKAGE_NAME_SAFETY,
            PACKAGE_NAME_HEALTH,
            PACKAGE_NAME_RECORDER
        )
    }

    private data class CallAssistantGroup(
        val callScreenMode: CallScreenMode,
        val dobbyPhoneLanguage: Boolean,
        val atlasPhoneLanguage: Boolean,
        val atlasEveryNumber: Boolean,
        val beeslyPhoneLanguage: Boolean
    )

    private data class ScamAndDirectGroup(
        val sharpieCountryMode: SharpieCountryMode,
        val sharpieCountry: String,
        val sharpiePhoneLanguage: Boolean,
        val xatuAllowMetered: Boolean,
        val xatuPhoneLanguage: Boolean
    )

    private data class CallNotesAndGatesGroup(
        val xatuEveryNumber: Boolean,
        val stringsPhoneLanguage: Boolean,
        val fermatModeFix: Boolean,
        val fermatPhoneLanguage: Boolean,
        val disclaimerCountryFallback: Boolean
    )

    private data class MiscPhoneGroup(
        val callRecordingBeep: Boolean,
        val extraFeatureGates: Boolean,
        val debugLogging: Boolean
    )

    private data class DiagnosticsSnapshot(
        val loaded: Boolean = false,
        val isRefreshing: Boolean = false,
        val xposedEnabled: Boolean = false,
        val pcsStatus: PcsStatus = PcsStatus(),
        val translationTargetLanguage: String? = null,
        val translationModelReady: Boolean = false,
        val installedPackages: Set<String> = emptySet()
    )

    private data class VoicePackStates(
        val callScreen: VoicePackRepository.State,
        val takeAMessage: VoicePackRepository.State,
        val holdForMe: VoicePackRepository.State
    )

    private data class ActionFlags(
        val translationDownloading: Boolean,
        val phoneRestartPending: Boolean,
        val isRestartingPhone: Boolean,
        val availableUpdate: AppUpdate?,
        val isCheckingUpdates: Boolean
    )

    private val appContext = context.applicationContext

    private val diagnosticsFlow = MutableStateFlow(DiagnosticsSnapshot())
    private val translationDownloadingFlow = MutableStateFlow(false)
    private val phoneRestartPendingFlow = MutableStateFlow(false)
    private val isRestartingPhoneFlow = MutableStateFlow(false)
    private val isCheckingUpdatesFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var refreshJob: Job? = null
    private var updateCheckJob: Job? = null

    private val phoneSettingsFlow: Flow<PhoneSettingsUiState> = combine(
        combine(
            settingsRepository.phoneCallScreenMode.asFlow(),
            settingsRepository.phoneDobbyPhoneLanguage.asFlow(),
            settingsRepository.phoneAtlasPhoneLanguage.asFlow(),
            settingsRepository.phoneAtlasEveryNumber.asFlow(),
            settingsRepository.phoneBeeslyPhoneLanguage.asFlow(),
            ::CallAssistantGroup
        ),
        combine(
            settingsRepository.phoneSharpieCountryMode.asFlow(),
            settingsRepository.phoneSharpieCountry.asFlow(),
            settingsRepository.phoneSharpiePhoneLanguage.asFlow(),
            settingsRepository.phoneXatuAllowMetered.asFlow(),
            settingsRepository.phoneXatuPhoneLanguage.asFlow(),
            ::ScamAndDirectGroup
        ),
        combine(
            settingsRepository.phoneXatuEveryNumber.asFlow(),
            settingsRepository.phoneStringsPhoneLanguage.asFlow(),
            settingsRepository.phoneFermatModeFix.asFlow(),
            settingsRepository.phoneFermatPhoneLanguage.asFlow(),
            settingsRepository.phoneDisclaimerCountryFallback.asFlow(),
            ::CallNotesAndGatesGroup
        ),
        combine(
            settingsRepository.phoneCallRecordingBeep.asFlow(),
            settingsRepository.phoneExtraFeatureGates.asFlow(),
            settingsRepository.phoneDebugLogging.asFlow(),
            ::MiscPhoneGroup
        )
    ) { assistant, scamDirect, notesGates, misc ->
        PhoneSettingsUiState(
            callScreenMode = assistant.callScreenMode,
            dobbyPhoneLanguage = assistant.dobbyPhoneLanguage,
            sharpieCountryMode = scamDirect.sharpieCountryMode,
            sharpieCountry = scamDirect.sharpieCountry,
            sharpiePhoneLanguage = scamDirect.sharpiePhoneLanguage,
            atlasPhoneLanguage = assistant.atlasPhoneLanguage,
            atlasEveryNumber = assistant.atlasEveryNumber,
            beeslyPhoneLanguage = assistant.beeslyPhoneLanguage,
            xatuAllowMetered = scamDirect.xatuAllowMetered,
            xatuPhoneLanguage = scamDirect.xatuPhoneLanguage,
            xatuEveryNumber = notesGates.xatuEveryNumber,
            stringsPhoneLanguage = notesGates.stringsPhoneLanguage,
            fermatModeFix = notesGates.fermatModeFix,
            fermatPhoneLanguage = notesGates.fermatPhoneLanguage,
            disclaimerCountryFallback = notesGates.disclaimerCountryFallback,
            callRecordingBeep = misc.callRecordingBeep,
            extraFeatureGates = misc.extraFeatureGates,
            debugLogging = misc.debugLogging
        )
    }

    private val packStatesFlow: Flow<VoicePackStates> = combine(
        callScreenPackRepository.state,
        takeAMessagePackRepository.state,
        holdForMePackRepository.state,
        ::VoicePackStates
    )

    private val actionFlagsFlow: Flow<ActionFlags> = combine(
        translationDownloadingFlow,
        phoneRestartPendingFlow,
        isRestartingPhoneFlow,
        appUpdateRepository.availableUpdate,
        isCheckingUpdatesFlow,
        ::ActionFlags
    )

    val uiState: StateFlow<UiState> = combine(
        diagnosticsFlow,
        propertiesRepository.state,
        phoneSettingsFlow,
        packStatesFlow,
        actionFlagsFlow
    ) { diagnostics, properties, phoneSettings, packs, flags ->
        UiState(
            isLoading = !diagnostics.loaded,
            isRefreshing = diagnostics.isRefreshing,
            isRestartingPhone = flags.isRestartingPhone,
            phoneRestartPending = flags.phoneRestartPending,
            xposedEnabled = diagnostics.xposedEnabled,
            pcsStatus = diagnostics.pcsStatus,
            properties = properties,
            phoneSettings = phoneSettings,
            callScreenPackState = packs.callScreen,
            takeAMessagePackState = packs.takeAMessage,
            holdForMePackState = packs.holdForMe,
            translationTargetLanguage = diagnostics.translationTargetLanguage,
            translationModelReady = diagnostics.translationModelReady,
            translationDownloading = flags.translationDownloading,
            installedPackages = diagnostics.installedPackages,
            availableUpdate = flags.availableUpdate,
            isCheckingUpdates = flags.isCheckingUpdates
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UiState())

    init {
        observeTranslationDownloadWork()
        refresh()
    }

    /**
     * Refreshes Xposed status, official PCS status, installed packages, voice pack readiness,
     * and ML Kit translation model state.
     */
    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            diagnosticsFlow.update { it.copy(isRefreshing = true) }
            callScreenPackRepository.refresh()
            takeAMessagePackRepository.refresh()
            holdForMePackRepository.refresh()

            val snapshot = withContext(Dispatchers.IO) {
                val xposedEnabled = runCatching {
                    XposedStateProvider.getXposedEnabled(appContext)
                }.getOrDefault(false)

                val pcsStatus = runCatching {
                    pcsStatusRepository.getStatus()
                }.getOrDefault(PcsStatus())

                if (pcsStatus.rootAvailable) {
                    runCatching { syncRecorderSnapshot() }
                }

                val installed = queryInstalledPackages()
                val targetLanguage = runCatching {
                    PhoneLanguageTranslator.targetLanguage()
                }.getOrNull()

                val modelReady = targetLanguage?.let { target ->
                    runCatching {
                        PhoneLanguageTranslator.isModelDownloaded(target)
                    }.getOrDefault(false)
                } ?: false

                DiagnosticsSnapshot(
                    loaded = true,
                    isRefreshing = false,
                    xposedEnabled = xposedEnabled,
                    pcsStatus = pcsStatus,
                    translationTargetLanguage = targetLanguage,
                    translationModelReady = modelReady,
                    installedPackages = installed
                )
            }

            diagnosticsFlow.value = snapshot
        }
        checkForUpdatesQuietly()
    }

    /**
     * Checks GitHub Releases in the background without blocking local diagnostics or emitting
     * error snackbars when offline.
     */
    private fun checkForUpdatesQuietly() {
        if (updateCheckJob?.isActive == true) return
        updateCheckJob = viewModelScope.launch {
            appUpdateRepository.checkForUpdates(force = false)
        }
    }

    /**
     * Manually checks GitHub Releases for a newer version and reports the outcome via [events].
     */
    fun onCheckForUpdatesClicked() {
        if (isCheckingUpdatesFlow.value) return
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            isCheckingUpdatesFlow.value = true
            try {
                when (appUpdateRepository.checkForUpdates(force = true)) {
                    is AppUpdateRepository.CheckResult.UpdateAvailable -> Unit
                    AppUpdateRepository.CheckResult.UpToDate -> _events.emit(UiEvent.AppUpToDate)
                    is AppUpdateRepository.CheckResult.Failed -> _events.emit(UiEvent.UpdateCheckFailed)
                }
            } finally {
                isCheckingUpdatesFlow.value = false
            }
        }
    }

    // --- Phone & Call Assist setters ---

    /**
     * Two-way mirror toggle for official PCS background proxy system properties
     * (`persist.phone.pcs_enabled`, `persist.tts.pcs_enabled`, `persist.agent.pcs_enabled`).
     */
    fun onPcsProxyChanged(proxy: PcsProxy, enabled: Boolean) {
        viewModelScope.launch {
            if (!deviceConfigPropertiesRepository.isAvailable()) {
                _events.emit(UiEvent.RootRequired)
                return@launch
            }
            diagnosticsFlow.update { current ->
                val updatedStatus = when (proxy) {
                    PcsProxy.PHONE -> current.pcsStatus.copy(phoneProxyEnabled = enabled)
                    PcsProxy.TTS -> current.pcsStatus.copy(ttsProxyEnabled = enabled)
                    PcsProxy.AGENT -> current.pcsStatus.copy(agentProxyEnabled = enabled)
                }
                current.copy(pcsStatus = updatedStatus)
            }
            runCatching {
                val success = pcsStatusRepository.setProxyEnabled(proxy, enabled)
                if (!success) error("PCS proxy property update failed")
                if (proxy == PcsProxy.PHONE) {
                    phoneRestartPendingFlow.value = true
                }
                val refreshed = pcsStatusRepository.getStatus()
                diagnosticsFlow.update { it.copy(pcsStatus = refreshed) }
            }.onFailure { error ->
                val refreshed = runCatching { pcsStatusRepository.getStatus() }.getOrNull()
                if (refreshed != null) {
                    diagnosticsFlow.update { it.copy(pcsStatus = refreshed) }
                }
                _events.emit(UiEvent.ActionFailed(error.message ?: error.javaClass.simpleName))
            }
        }
    }

    /**
     * Two-way mirror toggle for an official PCS phone feature flag.
     * Writes directly to official PCS preferences via root, force-stops PCS to prevent
     * stale in-memory overwrites, and refreshes PCS status from disk.
     */
    fun onPcsPhoneFeatureChanged(feature: PcsPhoneFeature, enabled: Boolean) {
        viewModelScope.launch {
            if (!deviceConfigPropertiesRepository.isAvailable()) {
                _events.emit(UiEvent.RootRequired)
                return@launch
            }
            diagnosticsFlow.update { current ->
                val updatedSet = if (enabled) {
                    current.pcsStatus.enabledPhoneFeatures + feature
                } else {
                    current.pcsStatus.enabledPhoneFeatures - feature
                }
                current.copy(
                    pcsStatus = current.pcsStatus.copy(enabledPhoneFeatures = updatedSet)
                )
            }
            runCatching {
                val success = pcsStatusRepository.setPhoneFeatureEnabled(feature, enabled)
                if (!success) error("PCS preference update failed")
                phoneRestartPendingFlow.value = true
                val refreshed = pcsStatusRepository.getStatus()
                diagnosticsFlow.update { it.copy(pcsStatus = refreshed) }
            }.onFailure { error ->
                val refreshed = runCatching { pcsStatusRepository.getStatus() }.getOrNull()
                if (refreshed != null) {
                    diagnosticsFlow.update { it.copy(pcsStatus = refreshed) }
                }
                _events.emit(UiEvent.ActionFailed(error.message ?: error.javaClass.simpleName))
            }
        }
    }

    fun onCallScreenModeChanged(mode: CallScreenMode) = updatePhoneSetting {
        settingsRepository.phoneCallScreenMode.set(mode)
    }

    fun onDobbyPhoneLanguageChanged(enabled: Boolean) = updatePhoneSetting(
        after = { if (enabled) callScreenPackRepository.refresh() }
    ) {
        settingsRepository.phoneDobbyPhoneLanguage.set(enabled)
    }

    fun onSharpieCountryModeChanged(mode: SharpieCountryMode) = updatePhoneSetting {
        settingsRepository.phoneSharpieCountryMode.set(mode)
    }

    fun onSharpieCountryChanged(country: String) {
        val normalized = country.trim().uppercase(Locale.ROOT)
        if (normalized.length != 2 || !normalized.all { it in 'A'..'Z' }) return
        updatePhoneSetting {
            settingsRepository.phoneSharpieCountry.set(normalized)
        }
    }

    fun onSharpiePhoneLanguageChanged(enabled: Boolean) = updatePhoneSetting {
        settingsRepository.phoneSharpiePhoneLanguage.set(enabled)
    }

    fun onAtlasPhoneLanguageChanged(enabled: Boolean) = updatePhoneSetting(
        after = { if (enabled) holdForMePackRepository.refresh() }
    ) {
        settingsRepository.phoneAtlasPhoneLanguage.set(enabled)
    }

    fun onAtlasEveryNumberChanged(enabled: Boolean) = updatePhoneSetting {
        settingsRepository.phoneAtlasEveryNumber.set(enabled)
    }

    fun onBeeslyPhoneLanguageChanged(enabled: Boolean) = updatePhoneSetting(
        after = { if (enabled) takeAMessagePackRepository.refresh() }
    ) {
        settingsRepository.phoneBeeslyPhoneLanguage.set(enabled)
    }

    fun onXatuAllowMeteredChanged(enabled: Boolean) = updatePhoneSetting {
        settingsRepository.phoneXatuAllowMetered.set(enabled)
    }

    fun onXatuPhoneLanguageChanged(enabled: Boolean) = updatePhoneSetting {
        settingsRepository.phoneXatuPhoneLanguage.set(enabled)
    }

    fun onXatuEveryNumberChanged(enabled: Boolean) = updatePhoneSetting {
        settingsRepository.phoneXatuEveryNumber.set(enabled)
    }

    fun onStringsPhoneLanguageChanged(enabled: Boolean) = updatePhoneSetting {
        settingsRepository.phoneStringsPhoneLanguage.set(enabled)
    }

    fun onFermatModeFixChanged(enabled: Boolean) = updatePhoneSetting {
        settingsRepository.phoneFermatModeFix.set(enabled)
    }

    fun onFermatPhoneLanguageChanged(enabled: Boolean) = updatePhoneSetting(
        after = {
            if (enabled) {
                TranslationModelWorker.enqueue(appContext)
            }
        }
    ) {
        settingsRepository.phoneFermatPhoneLanguage.set(enabled)
    }

    fun onDisclaimerCountryFallbackChanged(enabled: Boolean) = updatePhoneSetting {
        settingsRepository.phoneDisclaimerCountryFallback.set(enabled)
    }

    fun onCallRecordingBeepChanged(enabled: Boolean) = updatePhoneSetting {
        settingsRepository.phoneCallRecordingBeep.set(enabled)
    }

    fun onExtraFeatureGatesChanged(enabled: Boolean) = updatePhoneSetting {
        settingsRepository.phoneExtraFeatureGates.set(enabled)
    }

    // --- Voice pack actions ---

    fun onCallScreenPackAction() = handleVoicePackAction(callScreenPackRepository)

    fun onTakeAMessagePackAction() = handleVoicePackAction(takeAMessagePackRepository)

    fun onHoldForMePackAction() = handleVoicePackAction(holdForMePackRepository)

    /**
     * Force-stops Google Phone so updated Direct Boot preferences take effect immediately.
     */
    fun onRestartPhoneClicked() {
        if (isRestartingPhoneFlow.value) return
        viewModelScope.launch {
            isRestartingPhoneFlow.value = true
            try {
                if (!deviceConfigPropertiesRepository.isAvailable()) {
                    _events.emit(UiEvent.RootRequired)
                    return@launch
                }
                deviceConfigPropertiesRepository.forceStopPackage(PACKAGE_NAME_PHONE)
                phoneRestartPendingFlow.value = false
                _events.emit(UiEvent.PhoneRestarted)
            } catch (error: Exception) {
                _events.emit(UiEvent.ActionFailed(error.message ?: error.javaClass.simpleName))
            } finally {
                isRestartingPhoneFlow.value = false
            }
        }
    }

    // --- Recorder setters ---

    fun onRecorderTranscriptionChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setRecorderTranscription(enabled)
        syncRecorderSnapshot(currentRecorderConfig().copy(transcription = enabled))
    }

    fun onRecorderSummarizationChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setRecorderSummarization(enabled)
        syncRecorderSnapshot(currentRecorderConfig().copy(summarization = enabled))
    }

    fun onRecorderSpeakerLabelsChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setRecorderSpeakerLabels(enabled)
        syncRecorderSnapshot(currentRecorderConfig().copy(speakerLabels = enabled))
    }

    fun onRecorderClearVoiceChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setRecorderClearVoice(enabled)
        syncRecorderSnapshot(currentRecorderConfig().copy(clearVoice = enabled))
    }

    private fun currentRecorderConfig(): RecorderFlags.FeatureConfig {
        val props = propertiesRepository.state.value
        return RecorderFlags.FeatureConfig(
            transcription = props.recorderTranscription,
            summarization = props.recorderSummarization,
            speakerLabels = props.recorderSpeakerLabels,
            clearVoice = props.recorderClearVoice
        )
    }

    private suspend fun syncRecorderSnapshot(
        config: RecorderFlags.FeatureConfig = currentRecorderConfig()
    ) {
        RecorderPhenotypeSyncWorker.syncSchedule(appContext, config)
        if (config.anyEnabled) {
            recorderPhenotypeRepository.syncSnapshot(config)
        }
    }

    // --- AI & System app setters ---

    fun onAsNotificationOrganizerChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setAsNotificationOrganizer(enabled)
        if (enabled) {
            TranslationModelWorker.enqueue(appContext)
        }
    }

    fun onAsGeminiDailyBriefChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setAsGeminiDailyBrief(enabled)
    }

    fun onAsLiveTranslateLanguageChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setAsLiveTranslateLanguage(enabled)
    }

    fun onAiCoreCallNotesLanguageChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setAiCoreCallNotesLanguage(enabled)
    }

    fun onAgentScreenshotsLanguageChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setAgentScreenshotsLanguage(enabled)
    }

    fun onWeatherSummaryLanguageChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setWeatherSummaryLanguage(enabled)
    }

    fun onJournalLanguageChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setJournalLanguage(enabled)
    }

    fun onSafetyCarCrashChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setSafetyCarCrash(enabled)
    }

    fun onHealthBodyTemperatureChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setHealthBodyTemperature(enabled)
    }

    fun onWifiSixGhzChanged(enabled: Boolean) = updateRootProperty {
        propertiesRepository.setWifiSixGhz(enabled)
    }

    fun onWifiCountryCodeChanged(countryCode: String) = updateRootProperty {
        propertiesRepository.setWifiCountryCode(countryCode)
    }

    // --- Translation model & debug logging ---

    /**
     * Enqueues background download of the ML Kit on-device translation model.
     */
    fun onDownloadTranslationModelClicked() {
        viewModelScope.launch {
            runCatching {
                TranslationModelWorker.enqueue(appContext)
                _events.emit(UiEvent.TranslationDownloadQueued)
            }.onFailure { error ->
                _events.emit(UiEvent.ActionFailed(error.message ?: error.javaClass.simpleName))
            }
        }
    }

    /**
     * Updates verbose logging for both Google Phone (`phoneDebugLogging`) and
     * all other hooked apps (`persist.pu.debug`).
     */
    fun onDebugLoggingChanged(enabled: Boolean) {
        viewModelScope.launch {
            runCatching {
                settingsRepository.phoneDebugLogging.set(enabled)
                phoneRestartPendingFlow.value = true
                if (deviceConfigPropertiesRepository.isAvailable()) {
                    propertiesRepository.setDebug(enabled)
                } else {
                    _events.emit(UiEvent.RootRequired)
                }
            }.onFailure { error ->
                _events.emit(UiEvent.ActionFailed(error.message ?: error.javaClass.simpleName))
            }
        }
    }

    private fun handleVoicePackAction(repository: VoicePackRepository) {
        when (repository.state.value) {
            is VoicePackRepository.State.Checking,
            is VoicePackRepository.State.Building,
            is VoicePackRepository.State.Unsupported -> Unit
            is VoicePackRepository.State.NoRoot,
            is VoicePackRepository.State.NoVoice,
            is VoicePackRepository.State.NoSource -> repository.refresh()
            is VoicePackRepository.State.NotBuilt,
            is VoicePackRepository.State.Ready,
            is VoicePackRepository.State.Failed -> repository.build()
        }
    }

    private fun updatePhoneSetting(
        after: (suspend () -> Unit)? = null,
        block: suspend () -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                block()
                phoneRestartPendingFlow.value = true
                after?.invoke()
            }.onFailure { error ->
                _events.emit(UiEvent.ActionFailed(error.message ?: error.javaClass.simpleName))
            }
        }
    }

    private fun updateRootProperty(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching {
                if (!deviceConfigPropertiesRepository.isAvailable()) {
                    _events.emit(UiEvent.RootRequired)
                    return@launch
                }
                block()
            }.onFailure { error ->
                _events.emit(UiEvent.ActionFailed(error.message ?: error.javaClass.simpleName))
            }
        }
    }

    private fun observeTranslationDownloadWork() {
        val workFlow = runCatching {
            WorkManager.getInstance(appContext)
                .getWorkInfosByTagFlow(TranslationModelWorker::class.java.name)
        }.getOrNull() ?: return

        viewModelScope.launch {
            var wasActive = false
            workFlow.catch { /* Ignore WorkManager flow errors */ }.collect { workInfos ->
                val isActive = workInfos.any { info ->
                    info.state == WorkInfo.State.ENQUEUED ||
                        info.state == WorkInfo.State.RUNNING ||
                        info.state == WorkInfo.State.BLOCKED
                }
                translationDownloadingFlow.value = isActive
                if (wasActive && !isActive) {
                    refreshTranslationModelStatus()
                }
                wasActive = isActive
            }
        }
    }

    private suspend fun refreshTranslationModelStatus() {
        val (targetLanguage, ready) = withContext(Dispatchers.IO) {
            val target = runCatching { PhoneLanguageTranslator.targetLanguage() }.getOrNull()
            val downloaded = target?.let {
                runCatching { PhoneLanguageTranslator.isModelDownloaded(it) }.getOrDefault(false)
            } ?: false
            target to downloaded
        }
        diagnosticsFlow.update {
            it.copy(
                translationTargetLanguage = targetLanguage,
                translationModelReady = ready
            )
        }
    }

    private fun queryInstalledPackages(): Set<String> {
        val packageManager = appContext.packageManager
        return buildSet {
            for (pkg in INSPECTED_PACKAGES) {
                val info = try {
                    packageManager.getPackageInfo(pkg, 0)
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
                val isAgentStub = pkg == PACKAGE_NAME_AGENT &&
                    info?.versionName?.contains("stub", ignoreCase = true) == true
                if (info != null && !isAgentStub) {
                    add(pkg)
                }
            }
        }
    }

}
