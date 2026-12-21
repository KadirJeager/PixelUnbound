package com.kadirjeager.pixelunbound

import android.app.Application
import android.os.UserManager
import com.kadirjeager.pixelunbound.recorder.RecorderPhenotypeSyncWorker
import com.kadirjeager.pixelunbound.repositories.AppUpdateRepository
import com.kadirjeager.pixelunbound.repositories.AppUpdateRepositoryImpl
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepositoryImpl
import com.kadirjeager.pixelunbound.repositories.HoldForMeVoiceRepository
import com.kadirjeager.pixelunbound.repositories.PcsStatusRepository
import com.kadirjeager.pixelunbound.repositories.PcsStatusRepositoryImpl
import com.kadirjeager.pixelunbound.repositories.PropertiesRepository
import com.kadirjeager.pixelunbound.repositories.PropertiesRepositoryImpl
import com.kadirjeager.pixelunbound.repositories.RecorderPhenotypeRepository
import com.kadirjeager.pixelunbound.repositories.RecorderPhenotypeRepositoryImpl
import com.kadirjeager.pixelunbound.repositories.RootShell
import com.kadirjeager.pixelunbound.repositories.SettingsRepository
import com.kadirjeager.pixelunbound.repositories.SettingsRepositoryImpl
import com.kadirjeager.pixelunbound.repositories.VoicePackRepository
import com.kadirjeager.pixelunbound.repositories.VoicePackRepositoryImpl
import com.kadirjeager.pixelunbound.ui.MainViewModel
import com.kadirjeager.pixelunbound.update.AppUpdateWorker
import com.kadirjeager.pixelunbound.voicepack.VoicePack
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * Application entry point configuring Koin dependency injection for Pixel Unbound.
 *
 * All singletons are registered lazily without eager creation so Direct Boot calls into
 * [com.kadirjeager.pixelunbound.providers.PhoneSettingsProvider] never touch credential-encrypted
 * storage or root services before the user unlocks the device. WorkManager initializes
 * automatically via AndroidX Startup.
 */
class PixelUnboundApplication : Application() {

    companion object {
        const val QUALIFIER_CALL_SCREEN = "call_screen"
        const val QUALIFIER_TAKE_A_MESSAGE = "take_a_message"
        const val QUALIFIER_HOLD_FOR_ME = "hold_for_me"
    }

    override fun onCreate() {
        super.onCreate()
        if (GlobalContext.getOrNull() == null) {
            startKoin {
                androidContext(this@PixelUnboundApplication)
                modules(appModule())
            }
        }
        val isMainProcess = Application.getProcessName() == packageName
        val isUserUnlocked = getSystemService(UserManager::class.java)?.isUserUnlocked == true
        if (isMainProcess && isUserUnlocked) {
            RecorderPhenotypeSyncWorker.syncSchedule(
                this,
                RecorderPhenotypeSyncWorker.readRecorderConfig()
            )
            AppUpdateWorker.schedulePeriodic(this)
        }
    }

    private fun appModule() = module {
        single { RootShell() }
        single<DeviceConfigPropertiesRepository> { DeviceConfigPropertiesRepositoryImpl(get()) }
        single<PropertiesRepository> { PropertiesRepositoryImpl(get()) }
        single<PcsStatusRepository> { PcsStatusRepositoryImpl(androidContext(), get(), get()) }
        single<RecorderPhenotypeRepository> { RecorderPhenotypeRepositoryImpl(androidContext(), get(), get()) }
        single<AppUpdateRepository> { AppUpdateRepositoryImpl() }
        single<SettingsRepository> { SettingsRepositoryImpl(androidContext()) }
        single<VoicePackRepository>(named(QUALIFIER_CALL_SCREEN)) {
            VoicePackRepositoryImpl(androidContext(), VoicePack.CALL_SCREEN)
        }
        single<VoicePackRepository>(named(QUALIFIER_TAKE_A_MESSAGE)) {
            VoicePackRepositoryImpl(androidContext(), VoicePack.TAKE_A_MESSAGE)
        }
        single<VoicePackRepository>(named(QUALIFIER_HOLD_FOR_ME)) {
            HoldForMeVoiceRepository(androidContext())
        }
        viewModel {
            MainViewModel(
                context = androidContext(),
                pcsStatusRepository = get(),
                propertiesRepository = get(),
                deviceConfigPropertiesRepository = get(),
                recorderPhenotypeRepository = get(),
                appUpdateRepository = get(),
                settingsRepository = get(),
                callScreenPackRepository = get(named(QUALIFIER_CALL_SCREEN)),
                takeAMessagePackRepository = get(named(QUALIFIER_TAKE_A_MESSAGE)),
                holdForMePackRepository = get(named(QUALIFIER_HOLD_FOR_ME))
            )
        }
    }

}
