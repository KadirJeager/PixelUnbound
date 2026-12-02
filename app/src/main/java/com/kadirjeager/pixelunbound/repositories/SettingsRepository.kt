package com.kadirjeager.pixelunbound.repositories

import android.content.Context
import android.content.SharedPreferences
import com.kadirjeager.pixelunbound.BuildConfig
import com.kadirjeager.pixelunbound.repositories.BaseSettingsRepository.PuSetting

/**
 * Direct Boot-aware settings repository storing Pixel Unbound's Google Phone overlay options.
 */
interface SettingsRepository : BaseSettingsRepository {

    val phoneCallScreenMode: PuSetting<CallScreenMode>
    val phoneDobbyPhoneLanguage: PuSetting<Boolean>
    val phoneSharpieCountryMode: PuSetting<SharpieCountryMode>
    val phoneSharpieCountry: PuSetting<String>
    val phoneSharpiePhoneLanguage: PuSetting<Boolean>
    val phoneAtlasPhoneLanguage: PuSetting<Boolean>
    val phoneAtlasEveryNumber: PuSetting<Boolean>
    val phoneBeeslyPhoneLanguage: PuSetting<Boolean>
    val phoneXatuAllowMetered: PuSetting<Boolean>
    val phoneXatuPhoneLanguage: PuSetting<Boolean>
    val phoneXatuEveryNumber: PuSetting<Boolean>
    val phoneStringsPhoneLanguage: PuSetting<Boolean>
    val phoneFermatModeFix: PuSetting<Boolean>
    val phoneFermatPhoneLanguage: PuSetting<Boolean>
    val phoneDisclaimerCountryFallback: PuSetting<Boolean>
    val phoneCallRecordingBeep: PuSetting<Boolean>
    val phoneExtraFeatureGates: PuSetting<Boolean>
    val phoneDebugLogging: PuSetting<Boolean>

    enum class CallScreenMode {
        DUPLEX,
        DIALER_DEFAULT,
        FORCE_AGENTIC
    }

    enum class SharpieCountryMode {
        ALLOW_ALL,
        DIALER_DEFAULT,
        FORCE_COUNTRY
    }

}

/**
 * Persists [SettingsRepository] values in device-protected storage (`_de`) so
 * [com.kadirjeager.pixelunbound.providers.PhoneSettingsProvider] can read them before unlock.
 */
class SettingsRepositoryImpl(
    context: Context
) : BaseSettingsRepositoryImpl(), SettingsRepository {

    companion object {
        private const val SHARED_PREFS_NAME = "${BuildConfig.APPLICATION_ID}_prefs"

        private const val KEY_PHONE_CALL_SCREEN_MODE = "phone_call_screen_mode"
        private val DEFAULT_PHONE_CALL_SCREEN_MODE = SettingsRepository.CallScreenMode.DUPLEX

        private const val KEY_PHONE_DOBBY_PHONE_LANGUAGE = "phone_dobby_phone_language"
        private const val DEFAULT_PHONE_DOBBY_PHONE_LANGUAGE = false

        private const val KEY_PHONE_SHARPIE_COUNTRY_MODE = "phone_sharpie_country_mode"
        private val DEFAULT_PHONE_SHARPIE_COUNTRY_MODE = SettingsRepository.SharpieCountryMode.ALLOW_ALL

        private const val KEY_PHONE_SHARPIE_COUNTRY = "phone_sharpie_country"
        private const val DEFAULT_PHONE_SHARPIE_COUNTRY = "US"

        private const val KEY_PHONE_SHARPIE_PHONE_LANGUAGE = "phone_sharpie_phone_language"
        private const val DEFAULT_PHONE_SHARPIE_PHONE_LANGUAGE = false

        private const val KEY_PHONE_ATLAS_PHONE_LANGUAGE = "phone_atlas_phone_language"
        private const val DEFAULT_PHONE_ATLAS_PHONE_LANGUAGE = false

        private const val KEY_PHONE_ATLAS_EVERY_NUMBER = "phone_atlas_every_number"
        private const val DEFAULT_PHONE_ATLAS_EVERY_NUMBER = false

        private const val KEY_PHONE_BEESLY_PHONE_LANGUAGE = "phone_beesly_phone_language"
        private const val DEFAULT_PHONE_BEESLY_PHONE_LANGUAGE = false

        private const val KEY_PHONE_XATU_ALLOW_METERED = "phone_xatu_allow_metered"
        private const val DEFAULT_PHONE_XATU_ALLOW_METERED = true

        private const val KEY_PHONE_XATU_PHONE_LANGUAGE = "phone_xatu_phone_language"
        private const val DEFAULT_PHONE_XATU_PHONE_LANGUAGE = false

        private const val KEY_PHONE_XATU_EVERY_NUMBER = "phone_xatu_every_number"
        private const val DEFAULT_PHONE_XATU_EVERY_NUMBER = false

        private const val KEY_PHONE_STRINGS_PHONE_LANGUAGE = "phone_strings_phone_language"
        private const val DEFAULT_PHONE_STRINGS_PHONE_LANGUAGE = false

        private const val KEY_PHONE_FERMAT_MODE_FIX = "phone_fermat_mode_fix"
        private const val DEFAULT_PHONE_FERMAT_MODE_FIX = true

        private const val KEY_PHONE_FERMAT_PHONE_LANGUAGE = "phone_fermat_phone_language"
        private const val DEFAULT_PHONE_FERMAT_PHONE_LANGUAGE = false

        private const val KEY_PHONE_DISCLAIMER_COUNTRY_FALLBACK = "phone_disclaimer_country_fallback"
        private const val DEFAULT_PHONE_DISCLAIMER_COUNTRY_FALLBACK = true

        private const val KEY_PHONE_CALL_RECORDING_BEEP = "phone_call_recording_beep"
        private const val DEFAULT_PHONE_CALL_RECORDING_BEEP = true

        private const val KEY_PHONE_EXTRA_FEATURE_GATES = "phone_extra_feature_gates"
        private const val DEFAULT_PHONE_EXTRA_FEATURE_GATES = true

        private const val KEY_PHONE_DEBUG_LOGGING = "phone_debug_logging"
        private const val DEFAULT_PHONE_DEBUG_LOGGING = false
    }

    override val sharedPreferences: SharedPreferences by lazy {
        val deviceStorageContext = context.createDeviceProtectedStorageContext() ?: context
        deviceStorageContext.getSharedPreferences(SHARED_PREFS_NAME, Context.MODE_PRIVATE)
    }

    override val phoneCallScreenMode = enum(KEY_PHONE_CALL_SCREEN_MODE, DEFAULT_PHONE_CALL_SCREEN_MODE)
    override val phoneDobbyPhoneLanguage = boolean(KEY_PHONE_DOBBY_PHONE_LANGUAGE, DEFAULT_PHONE_DOBBY_PHONE_LANGUAGE)
    override val phoneSharpieCountryMode = enum(KEY_PHONE_SHARPIE_COUNTRY_MODE, DEFAULT_PHONE_SHARPIE_COUNTRY_MODE)
    override val phoneSharpieCountry = string(KEY_PHONE_SHARPIE_COUNTRY, DEFAULT_PHONE_SHARPIE_COUNTRY)
    override val phoneSharpiePhoneLanguage = boolean(KEY_PHONE_SHARPIE_PHONE_LANGUAGE, DEFAULT_PHONE_SHARPIE_PHONE_LANGUAGE)
    override val phoneAtlasPhoneLanguage = boolean(KEY_PHONE_ATLAS_PHONE_LANGUAGE, DEFAULT_PHONE_ATLAS_PHONE_LANGUAGE)
    override val phoneAtlasEveryNumber = boolean(KEY_PHONE_ATLAS_EVERY_NUMBER, DEFAULT_PHONE_ATLAS_EVERY_NUMBER)
    override val phoneBeeslyPhoneLanguage = boolean(KEY_PHONE_BEESLY_PHONE_LANGUAGE, DEFAULT_PHONE_BEESLY_PHONE_LANGUAGE)
    override val phoneXatuAllowMetered = boolean(KEY_PHONE_XATU_ALLOW_METERED, DEFAULT_PHONE_XATU_ALLOW_METERED)
    override val phoneXatuPhoneLanguage = boolean(KEY_PHONE_XATU_PHONE_LANGUAGE, DEFAULT_PHONE_XATU_PHONE_LANGUAGE)
    override val phoneXatuEveryNumber = boolean(KEY_PHONE_XATU_EVERY_NUMBER, DEFAULT_PHONE_XATU_EVERY_NUMBER)
    override val phoneStringsPhoneLanguage = boolean(KEY_PHONE_STRINGS_PHONE_LANGUAGE, DEFAULT_PHONE_STRINGS_PHONE_LANGUAGE)
    override val phoneFermatModeFix = boolean(KEY_PHONE_FERMAT_MODE_FIX, DEFAULT_PHONE_FERMAT_MODE_FIX)
    override val phoneFermatPhoneLanguage = boolean(KEY_PHONE_FERMAT_PHONE_LANGUAGE, DEFAULT_PHONE_FERMAT_PHONE_LANGUAGE)
    override val phoneDisclaimerCountryFallback = boolean(KEY_PHONE_DISCLAIMER_COUNTRY_FALLBACK, DEFAULT_PHONE_DISCLAIMER_COUNTRY_FALLBACK)
    override val phoneCallRecordingBeep = boolean(KEY_PHONE_CALL_RECORDING_BEEP, DEFAULT_PHONE_CALL_RECORDING_BEEP)
    override val phoneExtraFeatureGates = boolean(KEY_PHONE_EXTRA_FEATURE_GATES, DEFAULT_PHONE_EXTRA_FEATURE_GATES)
    override val phoneDebugLogging = boolean(KEY_PHONE_DEBUG_LOGGING, DEFAULT_PHONE_DEBUG_LOGGING)

}
