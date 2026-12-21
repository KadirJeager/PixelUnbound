package com.kadirjeager.pixelunbound.ui.screens

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kadirjeager.pixelunbound.BuildConfig
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AGENT
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AIC
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AS
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_HEALTH
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_JOURNAL
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PCS
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PHONE
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_RECORDER
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_SAFETY
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_TTS
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_WEATHER
import com.kadirjeager.pixelunbound.R
import com.kadirjeager.pixelunbound.repositories.PcsPhoneFeature
import com.kadirjeager.pixelunbound.repositories.PcsProxy
import com.kadirjeager.pixelunbound.repositories.PcsStatus
import com.kadirjeager.pixelunbound.repositories.SettingsRepository.CallScreenMode
import com.kadirjeager.pixelunbound.repositories.SettingsRepository.SharpieCountryMode
import com.kadirjeager.pixelunbound.repositories.VoicePackRepository
import com.kadirjeager.pixelunbound.ui.MainViewModel
import com.kadirjeager.pixelunbound.ui.UiEvent
import com.kadirjeager.pixelunbound.ui.UiState
import com.kadirjeager.pixelunbound.update.AppUpdate
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import java.util.Locale

private val SCOPE_PACKAGES = listOf(
    "android",
    PACKAGE_NAME_PHONE,
    PACKAGE_NAME_AS,
    PACKAGE_NAME_AIC,
    PACKAGE_NAME_AGENT,
    PACKAGE_NAME_WEATHER,
    PACKAGE_NAME_JOURNAL,
    PACKAGE_NAME_SAFETY,
    PACKAGE_NAME_HEALTH,
    PACKAGE_NAME_TTS
)

private val MANIFEST_KEY_LABELS = mapOf(
    "phone_dobby_url" to R.string.pcs_manifest_dobby_url,
    "phone_dobby_duplex_files" to R.string.pcs_manifest_dobby_files,
    "phone_atlas_models" to R.string.pcs_manifest_atlas_models,
    "phone_xatu_models" to R.string.pcs_manifest_xatu_models,
    "phone_beesly" to R.string.pcs_manifest_beesly
)

private data class MainScreenActions(
    val onRefresh: () -> Unit,
    val onOpenPcs: () -> Unit,
    val onRestartPhone: () -> Unit,
    val onPcsProxyChanged: (PcsProxy, Boolean) -> Unit,
    val onPcsPhoneFeatureChanged: (PcsPhoneFeature, Boolean) -> Unit,
    val onCallScreenModeChanged: (CallScreenMode) -> Unit,
    val onDobbyPhoneLanguageChanged: (Boolean) -> Unit,
    val onCallScreenPackAction: () -> Unit,
    val onAtlasPhoneLanguageChanged: (Boolean) -> Unit,
    val onHoldForMePackAction: () -> Unit,
    val onAtlasEveryNumberChanged: (Boolean) -> Unit,
    val onXatuPhoneLanguageChanged: (Boolean) -> Unit,
    val onXatuEveryNumberChanged: (Boolean) -> Unit,
    val onXatuAllowMeteredChanged: (Boolean) -> Unit,
    val onBeeslyPhoneLanguageChanged: (Boolean) -> Unit,
    val onTakeAMessagePackAction: () -> Unit,
    val onSharpieCountryModeChanged: (SharpieCountryMode) -> Unit,
    val onSharpieCountryChanged: (String) -> Unit,
    val onSharpiePhoneLanguageChanged: (Boolean) -> Unit,
    val onFermatModeFixChanged: (Boolean) -> Unit,
    val onAiCoreCallNotesLanguageChanged: (Boolean) -> Unit,
    val onFermatPhoneLanguageChanged: (Boolean) -> Unit,
    val onCallRecordingBeepChanged: (Boolean) -> Unit,
    val onDisclaimerCountryFallbackChanged: (Boolean) -> Unit,
    val onStringsPhoneLanguageChanged: (Boolean) -> Unit,
    val onExtraFeatureGatesChanged: (Boolean) -> Unit,
    val onRecorderTranscriptionChanged: (Boolean) -> Unit,
    val onRecorderSummarizationChanged: (Boolean) -> Unit,
    val onRecorderSpeakerLabelsChanged: (Boolean) -> Unit,
    val onRecorderClearVoiceChanged: (Boolean) -> Unit,
    val onAsNotificationOrganizerChanged: (Boolean) -> Unit,
    val onAsGeminiDailyBriefChanged: (Boolean) -> Unit,
    val onAsLiveTranslateLanguageChanged: (Boolean) -> Unit,
    val onAgentScreenshotsLanguageChanged: (Boolean) -> Unit,
    val onWeatherSummaryLanguageChanged: (Boolean) -> Unit,
    val onJournalLanguageChanged: (Boolean) -> Unit,
    val onSafetyCarCrashChanged: (Boolean) -> Unit,
    val onHealthBodyTemperatureChanged: (Boolean) -> Unit,
    val onWifiSixGhzChanged: (Boolean) -> Unit,
    val onWifiCountryCodeChanged: (String) -> Unit,
    val onDownloadTranslationModel: () -> Unit,
    val onDebugLoggingChanged: (Boolean) -> Unit,
    val onCheckForUpdates: () -> Unit,
    val onOpenUrl: (String) -> Unit
)

/**
 * Primary Material 3 screen hosting module diagnostics, official PCS status,
 * Phone & Call Assist, Recorder, AI & System Apps, translation model management,
 * and verbose logging controls.
 */
@Composable
fun MainScreen(viewModel: MainViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel, context) {
        viewModel.events.collect { event ->
            val message = when (event) {
                UiEvent.PhoneRestarted -> context.getString(R.string.snackbar_phone_restarted)
                UiEvent.RootRequired -> context.getString(R.string.snackbar_root_required)
                UiEvent.TranslationDownloadQueued -> context.getString(R.string.snackbar_translation_queued)
                UiEvent.AppUpToDate -> context.getString(R.string.snackbar_up_to_date)
                UiEvent.UpdateCheckFailed -> context.getString(R.string.snackbar_update_check_failed)
                is UiEvent.ActionFailed -> context.getString(R.string.snackbar_action_failed, event.message)
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    val actions = remember(viewModel, context, snackbarHostState, coroutineScope) {
        MainScreenActions(
            onRefresh = viewModel::refresh,
            onOpenPcs = {
                if (!launchOfficialPcs(context)) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.snackbar_pcs_launch_failed))
                    }
                }
            },
            onRestartPhone = viewModel::onRestartPhoneClicked,
            onPcsProxyChanged = viewModel::onPcsProxyChanged,
            onPcsPhoneFeatureChanged = viewModel::onPcsPhoneFeatureChanged,
            onCallScreenModeChanged = viewModel::onCallScreenModeChanged,
            onDobbyPhoneLanguageChanged = viewModel::onDobbyPhoneLanguageChanged,
            onCallScreenPackAction = viewModel::onCallScreenPackAction,
            onAtlasPhoneLanguageChanged = viewModel::onAtlasPhoneLanguageChanged,
            onHoldForMePackAction = viewModel::onHoldForMePackAction,
            onAtlasEveryNumberChanged = viewModel::onAtlasEveryNumberChanged,
            onXatuPhoneLanguageChanged = viewModel::onXatuPhoneLanguageChanged,
            onXatuEveryNumberChanged = viewModel::onXatuEveryNumberChanged,
            onXatuAllowMeteredChanged = viewModel::onXatuAllowMeteredChanged,
            onBeeslyPhoneLanguageChanged = viewModel::onBeeslyPhoneLanguageChanged,
            onTakeAMessagePackAction = viewModel::onTakeAMessagePackAction,
            onSharpieCountryModeChanged = viewModel::onSharpieCountryModeChanged,
            onSharpieCountryChanged = viewModel::onSharpieCountryChanged,
            onSharpiePhoneLanguageChanged = viewModel::onSharpiePhoneLanguageChanged,
            onFermatModeFixChanged = viewModel::onFermatModeFixChanged,
            onAiCoreCallNotesLanguageChanged = viewModel::onAiCoreCallNotesLanguageChanged,
            onFermatPhoneLanguageChanged = viewModel::onFermatPhoneLanguageChanged,
            onCallRecordingBeepChanged = viewModel::onCallRecordingBeepChanged,
            onDisclaimerCountryFallbackChanged = viewModel::onDisclaimerCountryFallbackChanged,
            onStringsPhoneLanguageChanged = viewModel::onStringsPhoneLanguageChanged,
            onExtraFeatureGatesChanged = viewModel::onExtraFeatureGatesChanged,
            onRecorderTranscriptionChanged = viewModel::onRecorderTranscriptionChanged,
            onRecorderSummarizationChanged = viewModel::onRecorderSummarizationChanged,
            onRecorderSpeakerLabelsChanged = viewModel::onRecorderSpeakerLabelsChanged,
            onRecorderClearVoiceChanged = viewModel::onRecorderClearVoiceChanged,
            onAsNotificationOrganizerChanged = viewModel::onAsNotificationOrganizerChanged,
            onAsGeminiDailyBriefChanged = viewModel::onAsGeminiDailyBriefChanged,
            onAsLiveTranslateLanguageChanged = viewModel::onAsLiveTranslateLanguageChanged,
            onAgentScreenshotsLanguageChanged = viewModel::onAgentScreenshotsLanguageChanged,
            onWeatherSummaryLanguageChanged = viewModel::onWeatherSummaryLanguageChanged,
            onJournalLanguageChanged = viewModel::onJournalLanguageChanged,
            onSafetyCarCrashChanged = viewModel::onSafetyCarCrashChanged,
            onHealthBodyTemperatureChanged = viewModel::onHealthBodyTemperatureChanged,
            onWifiSixGhzChanged = viewModel::onWifiSixGhzChanged,
            onWifiCountryCodeChanged = viewModel::onWifiCountryCodeChanged,
            onDownloadTranslationModel = viewModel::onDownloadTranslationModelClicked,
            onDebugLoggingChanged = viewModel::onDebugLoggingChanged,
            onCheckForUpdates = viewModel::onCheckForUpdatesClicked,
            onOpenUrl = { url ->
                if (!openExternalUrl(context, url)) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.snackbar_open_url_failed))
                    }
                }
            }
        )
    }

    MainScreenContent(
        state = state,
        actions = actions,
        snackbarHostState = snackbarHostState
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreenContent(
    state: UiState,
    actions: MainScreenActions,
    snackbarHostState: SnackbarHostState
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    IconButton(
                        onClick = actions.onRefresh,
                        enabled = !state.isRefreshing
                    ) {
                        if (state.isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.action_refresh)
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.availableUpdate?.let { update ->
                item(key = "app_update") {
                    UpdateAvailableCard(
                        update = update,
                        onDownload = { actions.onOpenUrl(update.preferredDownloadUrl) },
                        onOpenReleaseNotes = { actions.onOpenUrl(update.releaseUrl) }
                    )
                }
            }

            item(key = "module_status") {
                ModuleStatusCard(
                    xposedEnabled = state.xposedEnabled,
                    rootAvailable = state.pcsStatus.rootAvailable
                )
            }

            item(key = "pcs_status") {
                PcsStatusCard(
                    pcsStatus = state.pcsStatus,
                    onOpenPcs = actions.onOpenPcs,
                    onProxyChanged = actions.onPcsProxyChanged
                )
            }

            item(key = "phone_section") {
                PhoneCategorySection(state = state, actions = actions)
            }

            item(key = "recorder_section") {
                RecorderCategorySection(state = state, actions = actions)
            }

            item(key = "system_apps_section") {
                SystemAppsCategorySection(state = state, actions = actions)
            }

            item(key = "translation_debug_section") {
                TranslationAndDebugSection(state = state, actions = actions)
            }

            item(key = "footer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.footer_version, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = actions.onCheckForUpdates,
                        enabled = !state.isCheckingUpdates
                    ) {
                        if (state.isCheckingUpdates) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(text = stringResource(R.string.action_check_updates))
                    }
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                }
            }
        }
    }
}

@Composable
private fun UpdateAvailableCard(
    update: AppUpdate,
    onDownload: () -> Unit,
    onOpenReleaseNotes: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.update_available_title, update.versionName),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.update_installed_subtitle, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }

            if (update.releaseNotes.isNotBlank()) {
                Text(
                    text = update.releaseNotes,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = onDownload) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_download_apk))
                }
                TextButton(onClick = onOpenReleaseNotes) {
                    Text(
                        text = stringResource(R.string.action_release_notes),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModuleStatusCard(
    xposedEnabled: Boolean,
    rootAvailable: Boolean
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (xposedEnabled && rootAvailable) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.WarningAmber
                    },
                    contentDescription = null,
                    tint = if (xposedEnabled && rootAvailable) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
                Text(
                    text = stringResource(R.string.status_module_title),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    label = stringResource(R.string.status_module_xposed_label),
                    value = stringResource(
                        if (xposedEnabled) R.string.status_active else R.string.status_inactive
                    ),
                    positive = xposedEnabled
                )
                StatusPill(
                    label = stringResource(R.string.status_module_root_label),
                    value = stringResource(
                        if (rootAvailable) R.string.status_granted else R.string.status_missing
                    ),
                    positive = rootAvailable
                )
            }

            if (!xposedEnabled) {
                WarningCallout(
                    title = stringResource(R.string.status_module_xposed_inactive_title),
                    body = stringResource(R.string.status_module_xposed_inactive_body) +
                        "\n" + SCOPE_PACKAGES.joinToString("\n") { "• $it" },
                    monospaceTail = true
                )
            }

            if (!rootAvailable) {
                WarningCallout(
                    title = stringResource(R.string.status_module_root_label),
                    body = stringResource(R.string.status_module_root_missing_body)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PcsStatusCard(
    pcsStatus: PcsStatus,
    onOpenPcs: () -> Unit,
    onProxyChanged: (PcsProxy, Boolean) -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.status_pcs_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                StatusPill(
                    label = null,
                    value = if (pcsStatus.installed) {
                        stringResource(
                            R.string.status_pcs_version,
                            pcsStatus.versionName ?: "?"
                        )
                    } else {
                        stringResource(R.string.status_not_installed)
                    },
                    positive = pcsStatus.installed
                )
            }

            if (!pcsStatus.installed) {
                WarningCallout(
                    title = stringResource(R.string.status_not_installed),
                    body = stringResource(R.string.status_pcs_not_installed_body)
                )
                return@Column
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.status_pcs_manifest_repo_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (pcsStatus.manifestRepositoryConfigured) {
                        pcsStatus.manifestRepositoryUrl.orEmpty()
                    } else {
                        stringResource(R.string.status_pcs_manifest_repo_missing)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (pcsStatus.manifestRepositoryConfigured) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!pcsStatus.manifestRepositoryConfigured && pcsStatus.rootAvailable) {
                WarningCallout(
                    title = stringResource(R.string.status_pcs_manifest_repo_label),
                    body = stringResource(R.string.status_pcs_manifest_repo_missing_body)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.status_pcs_proxies_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PcsProxyToggleRow(
                    label = stringResource(R.string.status_pcs_proxy_phone),
                    checked = pcsStatus.phoneProxyEnabled,
                    enabled = pcsStatus.rootAvailable,
                    onCheckedChange = { onProxyChanged(PcsProxy.PHONE, it) }
                )
                PcsProxyToggleRow(
                    label = stringResource(R.string.status_pcs_proxy_tts),
                    checked = pcsStatus.ttsProxyEnabled,
                    enabled = pcsStatus.rootAvailable,
                    onCheckedChange = { onProxyChanged(PcsProxy.TTS, it) }
                )
                PcsProxyToggleRow(
                    label = stringResource(R.string.status_pcs_proxy_agent),
                    checked = pcsStatus.agentProxyEnabled,
                    enabled = pcsStatus.rootAvailable,
                    onCheckedChange = { onProxyChanged(PcsProxy.AGENT, it) }
                )
            }

            if (!pcsStatus.phoneProxyEnabled) {
                WarningCallout(
                    title = stringResource(R.string.status_pcs_proxy_phone),
                    body = stringResource(R.string.status_pcs_proxy_phone_missing_body)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.status_pcs_enabled_features_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (pcsStatus.enabledPhoneFeatures.isEmpty()) {
                    Text(
                        text = stringResource(R.string.status_pcs_enabled_features_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val featureNames = pcsStatus.enabledPhoneFeatures
                        .sortedBy { it.ordinal }
                        .map { stringResource(pcsFeatureLabelRes(it)) }
                        .joinToString(", ")
                    Text(
                        text = featureNames,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.status_pcs_synced_manifests_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(
                            R.string.status_pcs_synced_manifests_count,
                            pcsStatus.syncedPhoneManifests.size,
                            MANIFEST_KEY_LABELS.size
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (pcsStatus.syncedPhoneManifests.isEmpty()) {
                    Text(
                        text = stringResource(R.string.status_pcs_synced_manifests_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val syncedNames = pcsStatus.syncedPhoneManifests
                        .mapNotNull { key -> MANIFEST_KEY_LABELS[key]?.let { stringResource(it) } ?: key }
                        .joinToString(", ")
                    Text(
                        text = syncedNames,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            FilledTonalButton(
                onClick = onOpenPcs,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.status_pcs_open_button))
            }
        }
    }
}

@Composable
private fun PhoneCategorySection(
    state: UiState,
    actions: MainScreenActions
) {
    val phoneInstalled = PACKAGE_NAME_PHONE in state.installedPackages
    val aiCoreInstalled = PACKAGE_NAME_AIC in state.installedPackages
    val settings = state.phoneSettings
    var showCallScreenDialog by remember { mutableStateOf(false) }
    var showSharpieModeDialog by remember { mutableStateOf(false) }
    var showCountryPickerDialog by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            icon = Icons.Rounded.Phone,
            title = stringResource(R.string.category_phone_title),
            missingBadge = if (!phoneInstalled) stringResource(R.string.status_not_installed) else null
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (!phoneInstalled) {
                    Box(modifier = Modifier.padding(16.dp)) {
                        WarningCallout(
                            title = stringResource(R.string.status_not_installed),
                            body = stringResource(R.string.category_phone_not_installed_banner)
                        )
                    }
                    SectionDivider()
                }

                // Restart Phone action banner / button
                Surface(
                    color = if (state.phoneRestartPending) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (state.phoneRestartPending) {
                            Text(
                                text = stringResource(R.string.phone_restart_pending_banner),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        if (state.phoneRestartPending) {
                            Button(
                                onClick = actions.onRestartPhone,
                                enabled = !state.isRestartingPhone,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                RestartButtonContent(state.isRestartingPhone)
                            }
                        } else {
                            FilledTonalButton(
                                onClick = actions.onRestartPhone,
                                enabled = !state.isRestartingPhone,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                RestartButtonContent(state.isRestartingPhone)
                            }
                        }
                    }
                }

                // Call Screen
                SubsectionTitle(stringResource(R.string.phone_subsection_call_screen))
                PcsMirrorSwitchRow(
                    feature = PcsPhoneFeature.DOBBY,
                    pcsStatus = state.pcsStatus,
                    onToggle = actions.onPcsPhoneFeatureChanged
                )
                SectionDivider()
                ModeSelectorRow(
                    title = stringResource(R.string.phone_call_screen_mode_title),
                    selectedLabel = stringResource(callScreenModeLabelRes(settings.callScreenMode)),
                    onClick = { showCallScreenDialog = true }
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_dobby_phone_language_title),
                    summary = stringResource(R.string.phone_dobby_phone_language_summary),
                    checked = settings.dobbyPhoneLanguage,
                    onCheckedChange = actions.onDobbyPhoneLanguageChanged
                )
                SectionDivider()
                VoicePackStatusRow(
                    title = stringResource(R.string.phone_call_screen_pack_title),
                    packState = state.callScreenPackState,
                    isHoldForMe = false,
                    onActionClick = actions.onCallScreenPackAction
                )

                // Hold for Me
                SectionDivider(fullWidth = true)
                SubsectionTitle(stringResource(R.string.phone_subsection_hold_for_me))
                PcsMirrorSwitchRow(
                    feature = PcsPhoneFeature.ATLAS,
                    pcsStatus = state.pcsStatus,
                    onToggle = actions.onPcsPhoneFeatureChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_atlas_phone_language_title),
                    summary = stringResource(R.string.phone_atlas_phone_language_summary),
                    checked = settings.atlasPhoneLanguage,
                    onCheckedChange = actions.onAtlasPhoneLanguageChanged
                )
                SectionDivider()
                VoicePackStatusRow(
                    title = stringResource(R.string.phone_hold_for_me_pack_title),
                    packState = state.holdForMePackState,
                    isHoldForMe = true,
                    onActionClick = actions.onHoldForMePackAction
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_atlas_every_number_title),
                    summary = stringResource(R.string.phone_atlas_every_number_summary),
                    checked = settings.atlasEveryNumber,
                    onCheckedChange = actions.onAtlasEveryNumberChanged
                )

                // Direct My Call
                SectionDivider(fullWidth = true)
                SubsectionTitle(stringResource(R.string.phone_subsection_direct_my_call))
                PcsMirrorSwitchRow(
                    feature = PcsPhoneFeature.XATU,
                    pcsStatus = state.pcsStatus,
                    onToggle = actions.onPcsPhoneFeatureChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_xatu_phone_language_title),
                    summary = stringResource(R.string.phone_xatu_phone_language_summary),
                    checked = settings.xatuPhoneLanguage,
                    onCheckedChange = actions.onXatuPhoneLanguageChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_xatu_every_number_title),
                    summary = stringResource(R.string.phone_xatu_every_number_summary),
                    checked = settings.xatuEveryNumber,
                    onCheckedChange = actions.onXatuEveryNumberChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_xatu_allow_metered_title),
                    summary = stringResource(R.string.phone_xatu_allow_metered_summary),
                    checked = settings.xatuAllowMetered,
                    onCheckedChange = actions.onXatuAllowMeteredChanged
                )

                // Take a Message
                SectionDivider(fullWidth = true)
                SubsectionTitle(stringResource(R.string.phone_subsection_take_a_message))
                PcsMirrorSwitchRow(
                    feature = PcsPhoneFeature.BEESLY,
                    pcsStatus = state.pcsStatus,
                    onToggle = actions.onPcsPhoneFeatureChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_beesly_phone_language_title),
                    summary = stringResource(R.string.phone_beesly_phone_language_summary),
                    checked = settings.beeslyPhoneLanguage,
                    onCheckedChange = actions.onBeeslyPhoneLanguageChanged
                )
                SectionDivider()
                VoicePackStatusRow(
                    title = stringResource(R.string.phone_take_a_message_pack_title),
                    packState = state.takeAMessagePackState,
                    isHoldForMe = false,
                    onActionClick = actions.onTakeAMessagePackAction
                )

                // Scam Detection
                SectionDivider(fullWidth = true)
                SubsectionTitle(stringResource(R.string.phone_subsection_scam_detection))
                PcsMirrorSwitchRow(
                    feature = PcsPhoneFeature.SHARPIE,
                    pcsStatus = state.pcsStatus,
                    onToggle = actions.onPcsPhoneFeatureChanged
                )
                SectionDivider()
                ModeSelectorRow(
                    title = stringResource(R.string.phone_sharpie_country_mode_title),
                    selectedLabel = stringResource(sharpieModeLabelRes(settings.sharpieCountryMode)),
                    onClick = { showSharpieModeDialog = true }
                )
                if (settings.sharpieCountryMode == SharpieCountryMode.FORCE_COUNTRY) {
                    SectionDivider()
                    SharpieCountryEditor(
                        countryCode = settings.sharpieCountry,
                        onCountryCodeChanged = actions.onSharpieCountryChanged,
                        onOpenPicker = { showCountryPickerDialog = true }
                    )
                }
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_sharpie_phone_language_title),
                    summary = stringResource(R.string.phone_sharpie_phone_language_summary),
                    checked = settings.sharpiePhoneLanguage,
                    onCheckedChange = actions.onSharpiePhoneLanguageChanged
                )

                // Call Notes
                SectionDivider(fullWidth = true)
                SubsectionTitle(stringResource(R.string.phone_subsection_call_notes))
                PcsMirrorSwitchRow(
                    feature = PcsPhoneFeature.FERMAT,
                    pcsStatus = state.pcsStatus,
                    onToggle = actions.onPcsPhoneFeatureChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_fermat_mode_fix_title),
                    summary = stringResource(R.string.phone_fermat_mode_fix_summary),
                    checked = settings.fermatModeFix,
                    onCheckedChange = actions.onFermatModeFixChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_aicore_call_notes_language_title),
                    summary = stringResource(R.string.phone_aicore_call_notes_language_summary),
                    checked = state.properties.aicoreCallNotesLanguage,
                    missingBadge = if (!aiCoreInstalled) stringResource(R.string.status_not_installed) else null,
                    onCheckedChange = actions.onAiCoreCallNotesLanguageChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_fermat_phone_language_title),
                    summary = stringResource(R.string.phone_fermat_phone_language_summary),
                    checked = settings.fermatPhoneLanguage,
                    onCheckedChange = actions.onFermatPhoneLanguageChanged
                )

                // General & Extra Gates
                SectionDivider(fullWidth = true)
                SubsectionTitle(stringResource(R.string.phone_subsection_general))
                PcsMirrorSwitchRow(
                    feature = PcsPhoneFeature.CALL_RECORDING,
                    pcsStatus = state.pcsStatus,
                    onToggle = actions.onPcsPhoneFeatureChanged
                )
                SectionDivider()
                PcsMirrorSwitchRow(
                    feature = PcsPhoneFeature.EXPRESSO,
                    pcsStatus = state.pcsStatus,
                    onToggle = actions.onPcsPhoneFeatureChanged
                )
                SectionDivider()
                PcsMirrorSwitchRow(
                    feature = PcsPhoneFeature.NAUTILUS,
                    pcsStatus = state.pcsStatus,
                    onToggle = actions.onPcsPhoneFeatureChanged
                )
                SectionDivider()
                PcsMirrorSwitchRow(
                    feature = PcsPhoneFeature.SONIC,
                    pcsStatus = state.pcsStatus,
                    onToggle = actions.onPcsPhoneFeatureChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_call_recording_beep_title),
                    summary = stringResource(R.string.phone_call_recording_beep_summary),
                    checked = settings.callRecordingBeep,
                    onCheckedChange = actions.onCallRecordingBeepChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_disclaimer_country_fallback_title),
                    summary = stringResource(R.string.phone_disclaimer_country_fallback_summary),
                    checked = settings.disclaimerCountryFallback,
                    onCheckedChange = actions.onDisclaimerCountryFallbackChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_strings_phone_language_title),
                    summary = stringResource(R.string.phone_strings_phone_language_summary),
                    checked = settings.stringsPhoneLanguage,
                    onCheckedChange = actions.onStringsPhoneLanguageChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.phone_extra_feature_gates_title),
                    summary = stringResource(R.string.phone_extra_feature_gates_summary),
                    checked = settings.extraFeatureGates,
                    onCheckedChange = actions.onExtraFeatureGatesChanged
                )
            }
        }
    }

    if (showCallScreenDialog) {
        SelectionDialog(
            title = stringResource(R.string.phone_call_screen_mode_title),
            options = CallScreenMode.entries,
            selected = settings.callScreenMode,
            labelFor = { stringResource(callScreenModeLabelRes(it)) },
            onSelect = {
                actions.onCallScreenModeChanged(it)
                showCallScreenDialog = false
            },
            onDismiss = { showCallScreenDialog = false }
        )
    }

    if (showSharpieModeDialog) {
        SelectionDialog(
            title = stringResource(R.string.phone_sharpie_country_mode_title),
            options = SharpieCountryMode.entries,
            selected = settings.sharpieCountryMode,
            labelFor = { stringResource(sharpieModeLabelRes(it)) },
            onSelect = {
                actions.onSharpieCountryModeChanged(it)
                showSharpieModeDialog = false
            },
            onDismiss = { showSharpieModeDialog = false }
        )
    }

    if (showCountryPickerDialog) {
        CountryPickerDialog(
            selectedCode = settings.sharpieCountry,
            onSelect = { code ->
                actions.onSharpieCountryChanged(code)
                showCountryPickerDialog = false
            },
            onDismiss = { showCountryPickerDialog = false }
        )
    }
}

@Composable
private fun RestartButtonContent(restarting: Boolean) {
    if (restarting) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp
        )
        Spacer(Modifier.width(8.dp))
    } else {
        Icon(
            imageVector = Icons.Rounded.RestartAlt,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
    }
    Text(stringResource(R.string.phone_restart_button))
}

@Composable
private fun SharpieCountryEditor(
    countryCode: String,
    onCountryCodeChanged: (String) -> Unit,
    onOpenPicker: () -> Unit
) {
    val displayLocale = LocalConfiguration.current.locales[0]
    var draft by remember(countryCode) { mutableStateOf(countryCode) }
    val validIsoSet = remember { Locale.getISOCountries().toSet() }
    val resolvedCountryName = remember(draft, displayLocale) {
        if (draft.length == 2 && draft in validIsoSet) {
            Locale.Builder().setRegion(draft).build().getDisplayCountry(displayLocale)
        } else {
            null
        }
    }
    val isInvalid = draft.length != 2 || draft !in validIsoSet

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { input ->
                    val filtered = input.filter { it in 'a'..'z' || it in 'A'..'Z' }
                        .uppercase(Locale.ROOT)
                        .take(2)
                    draft = filtered
                    if (filtered.length == 2 && filtered in validIsoSet) {
                        onCountryCodeChanged(filtered)
                    }
                },
                label = { Text(stringResource(R.string.phone_sharpie_country_code_label)) },
                singleLine = true,
                isError = isInvalid,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters
                ),
                supportingText = {
                    Text(
                        text = when {
                            resolvedCountryName != null -> resolvedCountryName
                            isInvalid -> stringResource(R.string.phone_sharpie_country_invalid)
                            else -> stringResource(R.string.phone_sharpie_country_code_hint)
                        }
                    )
                },
                modifier = Modifier.weight(1f)
            )

            OutlinedButton(onClick = onOpenPicker) {
                Text(stringResource(R.string.phone_sharpie_country_pick_button))
            }
        }
    }
}

@Composable
private fun RecorderCategorySection(
    state: UiState,
    actions: MainScreenActions
) {
    val recorderInstalled = PACKAGE_NAME_RECORDER in state.installedPackages
    val aiCoreInstalled = PACKAGE_NAME_AIC in state.installedPackages

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            icon = Icons.Rounded.Mic,
            title = stringResource(R.string.category_recorder_title),
            missingBadge = if (!recorderInstalled) stringResource(R.string.status_not_installed) else null
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (!recorderInstalled) {
                    Box(modifier = Modifier.padding(16.dp)) {
                        WarningCallout(
                            title = stringResource(R.string.status_not_installed),
                            body = stringResource(R.string.category_recorder_not_installed_banner)
                        )
                    }
                    SectionDivider()
                }

                SettingsSwitchRow(
                    title = stringResource(R.string.recorder_transcription_title),
                    summary = stringResource(R.string.recorder_transcription_summary),
                    checked = state.properties.recorderTranscription,
                    onCheckedChange = actions.onRecorderTranscriptionChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.recorder_summarization_title),
                    summary = stringResource(R.string.recorder_summarization_summary),
                    checked = state.properties.recorderSummarization,
                    missingBadge = if (!aiCoreInstalled) stringResource(R.string.status_not_installed) else null,
                    onCheckedChange = actions.onRecorderSummarizationChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.recorder_speaker_labels_title),
                    summary = stringResource(R.string.recorder_speaker_labels_summary),
                    checked = state.properties.recorderSpeakerLabels,
                    onCheckedChange = actions.onRecorderSpeakerLabelsChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.recorder_clear_voice_title),
                    summary = stringResource(R.string.recorder_clear_voice_summary),
                    checked = state.properties.recorderClearVoice,
                    onCheckedChange = actions.onRecorderClearVoiceChanged
                )
            }
        }
    }
}

@Composable
private fun SystemAppsCategorySection(
    state: UiState,
    actions: MainScreenActions
) {
    val notInstalledLabel = stringResource(R.string.status_not_installed)
    fun missingBadge(pkg: String): String? =
        if (pkg !in state.installedPackages) notInstalledLabel else null
    var showWifiCountryPicker by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            icon = Icons.Rounded.AutoAwesome,
            title = stringResource(R.string.category_system_apps_title)
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsSwitchRow(
                    title = stringResource(R.string.system_as_notification_organizer_title),
                    summary = stringResource(R.string.system_as_notification_organizer_summary),
                    checked = state.properties.asNotificationOrganizer,
                    missingBadge = missingBadge(PACKAGE_NAME_AS),
                    onCheckedChange = actions.onAsNotificationOrganizerChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.system_as_gemini_daily_brief_title),
                    summary = stringResource(R.string.system_as_gemini_daily_brief_summary),
                    checked = state.properties.asGeminiDailyBrief,
                    missingBadge = missingBadge(PACKAGE_NAME_AS),
                    onCheckedChange = actions.onAsGeminiDailyBriefChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.system_as_live_translate_title),
                    summary = stringResource(R.string.system_as_live_translate_summary),
                    checked = state.properties.asLiveTranslateLanguage,
                    missingBadge = missingBadge(PACKAGE_NAME_AS),
                    onCheckedChange = actions.onAsLiveTranslateLanguageChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.system_agent_screenshots_title),
                    summary = stringResource(R.string.system_agent_screenshots_summary),
                    checked = state.properties.agentScreenshotsLanguage,
                    missingBadge = missingBadge(PACKAGE_NAME_AGENT),
                    onCheckedChange = actions.onAgentScreenshotsLanguageChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.system_weather_summary_title),
                    summary = stringResource(R.string.system_weather_summary_summary),
                    checked = state.properties.weatherSummaryLanguage,
                    missingBadge = missingBadge(PACKAGE_NAME_WEATHER),
                    onCheckedChange = actions.onWeatherSummaryLanguageChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.system_journal_language_title),
                    summary = stringResource(R.string.system_journal_language_summary),
                    checked = state.properties.journalLanguage,
                    missingBadge = missingBadge(PACKAGE_NAME_JOURNAL),
                    onCheckedChange = actions.onJournalLanguageChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.system_safety_car_crash_title),
                    summary = stringResource(R.string.system_safety_car_crash_summary),
                    checked = state.properties.safetyCarCrash,
                    missingBadge = missingBadge(PACKAGE_NAME_SAFETY),
                    onCheckedChange = actions.onSafetyCarCrashChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.system_health_body_temperature_title),
                    summary = stringResource(R.string.system_health_body_temperature_summary),
                    checked = state.properties.healthBodyTemperature,
                    missingBadge = missingBadge(PACKAGE_NAME_HEALTH),
                    onCheckedChange = actions.onHealthBodyTemperatureChanged
                )
                SectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.system_wifi_six_ghz_title),
                    summary = stringResource(R.string.system_wifi_six_ghz_summary),
                    checked = state.properties.wifiSixGhz,
                    onCheckedChange = actions.onWifiSixGhzChanged
                )
                if (state.properties.wifiSixGhz) {
                    SectionDivider()
                    SharpieCountryEditor(
                        countryCode = state.properties.wifiCountryCode,
                        onCountryCodeChanged = actions.onWifiCountryCodeChanged,
                        onOpenPicker = { showWifiCountryPicker = true }
                    )
                }
            }
        }
    }

    if (showWifiCountryPicker) {
        CountryPickerDialog(
            title = stringResource(R.string.system_wifi_country_dialog_title),
            selectedCode = state.properties.wifiCountryCode,
            onSelect = { code ->
                actions.onWifiCountryCodeChanged(code)
                showWifiCountryPicker = false
            },
            onDismiss = { showWifiCountryPicker = false }
        )
    }
}

@Composable
private fun TranslationAndDebugSection(
    state: UiState,
    actions: MainScreenActions
) {
    val displayLocale = LocalConfiguration.current.locales[0]
    val targetCode = state.translationTargetLanguage
    val targetLabel = remember(targetCode, displayLocale) {
        targetCode?.let { code ->
            Locale.forLanguageTag(code).getDisplayLanguage(displayLocale)
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(displayLocale) else it.toString() }
        }
    }
    val isEnglish = displayLocale.language.equals(Locale.ENGLISH.language, ignoreCase = true)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            icon = Icons.Rounded.Translate,
            title = stringResource(R.string.category_translation_debug_title)
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.translation_model_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (targetCode != null) {
                            StatusPill(
                                label = null,
                                value = stringResource(
                                    if (state.translationModelReady) R.string.status_installed
                                    else R.string.status_missing
                                ),
                                positive = state.translationModelReady
                            )
                        }
                    }

                    val statusText = when {
                        targetCode == null && isEnglish ->
                            stringResource(R.string.translation_model_english_not_needed)
                        targetCode == null ->
                            stringResource(R.string.translation_model_unsupported)
                        state.translationDownloading ->
                            stringResource(R.string.translation_model_downloading, targetLabel ?: targetCode)
                        state.translationModelReady ->
                            stringResource(R.string.translation_model_ready, targetLabel ?: targetCode)
                        else ->
                            stringResource(R.string.translation_model_not_downloaded, targetLabel ?: targetCode)
                    }

                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (state.translationDownloading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    if (targetCode != null && !state.translationModelReady) {
                        FilledTonalButton(
                            onClick = actions.onDownloadTranslationModel,
                            enabled = !state.translationDownloading,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.translation_model_download_button))
                        }
                    }
                }

                SectionDivider(fullWidth = true)

                SettingsSwitchRow(
                    title = stringResource(R.string.debug_logging_title),
                    summary = stringResource(R.string.debug_logging_summary),
                    checked = state.phoneSettings.debugLogging || state.properties.debug,
                    leadingIcon = Icons.Rounded.BugReport,
                    onCheckedChange = actions.onDebugLoggingChanged
                )
            }
        }
    }
}

@Composable
private fun VoicePackStatusRow(
    title: String,
    packState: VoicePackRepository.State,
    isHoldForMe: Boolean,
    onActionClick: () -> Unit
) {
    val displayLocale = LocalConfiguration.current.locales[0]
    val summaryText = when (packState) {
        is VoicePackRepository.State.Checking ->
            stringResource(R.string.voice_pack_checking)
        is VoicePackRepository.State.Unsupported ->
            stringResource(
                R.string.voice_pack_unsupported,
                packState.locale.getDisplayName(displayLocale)
            )
        is VoicePackRepository.State.NoRoot ->
            stringResource(R.string.voice_pack_no_root)
        is VoicePackRepository.State.NoVoice ->
            stringResource(
                R.string.voice_pack_no_voice,
                packState.locale.getDisplayName(displayLocale)
            )
        is VoicePackRepository.State.NoSource ->
            stringResource(R.string.voice_pack_no_source)
        is VoicePackRepository.State.NotBuilt ->
            stringResource(
                if (packState.outdated) R.string.voice_pack_outdated else R.string.voice_pack_not_built,
                packState.locale.getDisplayName(displayLocale)
            )
        is VoicePackRepository.State.Building ->
            stringResource(
                R.string.voice_pack_building,
                packState.locale.getDisplayName(displayLocale),
                packState.done,
                packState.total
            )
        is VoicePackRepository.State.Ready ->
            stringResource(
                R.string.voice_pack_ready,
                packState.locale.getDisplayName(displayLocale),
                packState.voice
            )
        is VoicePackRepository.State.Failed ->
            stringResource(R.string.voice_pack_failed, packState.message)
    }

    val buttonLabel = when (packState) {
        is VoicePackRepository.State.NoRoot,
        is VoicePackRepository.State.NoVoice,
        is VoicePackRepository.State.NoSource -> stringResource(R.string.voice_pack_action_recheck)
        is VoicePackRepository.State.NotBuilt -> if (isHoldForMe) {
            stringResource(R.string.voice_pack_action_record)
        } else {
            stringResource(R.string.voice_pack_action_build)
        }
        is VoicePackRepository.State.Ready -> stringResource(R.string.voice_pack_action_rebuild)
        is VoicePackRepository.State.Failed -> stringResource(R.string.voice_pack_action_retry)
        is VoicePackRepository.State.Checking,
        is VoicePackRepository.State.Building,
        is VoicePackRepository.State.Unsupported -> null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }

        Text(
            text = summaryText,
            style = MaterialTheme.typography.bodySmall,
            color = if (packState is VoicePackRepository.State.Failed) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )

        if (packState is VoicePackRepository.State.Building) {
            val fraction = if (packState.total > 0) {
                (packState.done.toFloat() / packState.total.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (buttonLabel != null) {
            FilledTonalButton(
                onClick = onActionClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(buttonLabel)
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String,
    missingBadge: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (missingBadge != null) {
            StatusPill(
                label = null,
                value = missingBadge,
                positive = false
            )
        }
    }
}

@Composable
private fun SubsectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
    )
}

@Composable
private fun PcsProxyToggleRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun PcsMirrorSwitchRow(
    feature: PcsPhoneFeature,
    pcsStatus: PcsStatus,
    onToggle: (PcsPhoneFeature, Boolean) -> Unit
) {
    val available = pcsStatus.installed && pcsStatus.rootAvailable
    val featureLabel = stringResource(pcsFeatureLabelRes(feature))
    SettingsSwitchRow(
        title = stringResource(R.string.pcs_mirror_feature_title, featureLabel),
        summary = stringResource(
            if (available) R.string.pcs_mirror_feature_summary else R.string.pcs_mirror_unavailable_summary
        ),
        checked = feature in pcsStatus.enabledPhoneFeatures,
        enabled = available,
        onCheckedChange = { enabled -> onToggle(feature, enabled) }
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    enabled: Boolean = true,
    missingBadge: String? = null,
    leadingIcon: ImageVector? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (missingBadge != null) {
                    StatusPill(label = null, value = missingBadge, positive = false)
                }
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun ModeSelectorRow(
    title: String,
    selectedLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = selectedLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        OutlinedButton(onClick = onClick) {
            Text(stringResource(R.string.action_select))
        }
    }
}

@Composable
private fun StatusPill(
    label: String?,
    value: String,
    positive: Boolean
) {
    val containerColor: Color
    val contentColor: Color
    if (positive) {
        containerColor = MaterialTheme.colorScheme.primaryContainer
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        containerColor = MaterialTheme.colorScheme.errorContainer
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = if (label != null) "$label: $value" else value,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WarningCallout(
    title: String,
    body: String,
    monospaceTail: Boolean = false
) {
    OutlinedCard(
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = if (monospaceTail) FontFamily.Monospace else FontFamily.Default
                    )
                )
            }
        }
    }
}

@Composable
private fun SectionDivider(fullWidth: Boolean = false) {
    HorizontalDivider(
        modifier = if (fullWidth) Modifier else Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    )
}

@Composable
private fun <T> SelectionDialog(
    title: String,
    options: List<T>,
    selected: T,
    labelFor: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    val label = labelFor(option)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(option) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(
                            selected = option == selected,
                            onClick = { onSelect(option) }
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun CountryPickerDialog(
    selectedCode: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.phone_sharpie_country_dialog_title)
) {
    val displayLocale = LocalConfiguration.current.locales[0]
    val allCountries = remember(displayLocale) {
        Locale.getISOCountries()
            .map { code ->
                val name = Locale.Builder().setRegion(code).build().getDisplayCountry(displayLocale)
                code to name
            }
            .sortedBy { it.second }
    }
    var query by remember { mutableStateOf("") }
    val filteredCountries = remember(query, allCountries) {
        val needle = query.trim()
        if (needle.isEmpty()) {
            allCountries
        } else {
            allCountries.filter { (code, name) ->
                code.contains(needle, ignoreCase = true) ||
                    name.contains(needle, ignoreCase = true)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.phone_sharpie_country_search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = null)
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(filteredCountries, key = { it.first }) { (code, name) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(code) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(
                                selected = code.equals(selectedCode, ignoreCase = true),
                                onClick = { onSelect(code) }
                            )
                            Text(
                                text = "$name ($code)",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private fun callScreenModeLabelRes(mode: CallScreenMode): Int = when (mode) {
    CallScreenMode.DUPLEX -> R.string.phone_call_screen_mode_duplex
    CallScreenMode.DIALER_DEFAULT -> R.string.phone_call_screen_mode_dialer_default
    CallScreenMode.FORCE_AGENTIC -> R.string.phone_call_screen_mode_agentic
}

private fun sharpieModeLabelRes(mode: SharpieCountryMode): Int = when (mode) {
    SharpieCountryMode.ALLOW_ALL -> R.string.phone_sharpie_country_mode_allow_all
    SharpieCountryMode.DIALER_DEFAULT -> R.string.phone_sharpie_country_mode_dialer_default
    SharpieCountryMode.FORCE_COUNTRY -> R.string.phone_sharpie_country_mode_force_country
}

private fun pcsFeatureLabelRes(feature: PcsPhoneFeature): Int = when (feature) {
    PcsPhoneFeature.SHARPIE -> R.string.pcs_feature_sharpie
    PcsPhoneFeature.DOBBY -> R.string.pcs_feature_dobby
    PcsPhoneFeature.ATLAS -> R.string.pcs_feature_atlas
    PcsPhoneFeature.BEESLY -> R.string.pcs_feature_beesly
    PcsPhoneFeature.XATU -> R.string.pcs_feature_xatu
    PcsPhoneFeature.FERMAT -> R.string.pcs_feature_fermat
    PcsPhoneFeature.CALL_RECORDING -> R.string.pcs_feature_call_recording
    PcsPhoneFeature.EXPRESSO -> R.string.pcs_feature_expresso
    PcsPhoneFeature.NAUTILUS -> R.string.pcs_feature_nautilus
    PcsPhoneFeature.SONIC -> R.string.pcs_feature_sonic
}

private fun launchOfficialPcs(context: Context): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(PACKAGE_NAME_PCS) ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

private fun openExternalUrl(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
