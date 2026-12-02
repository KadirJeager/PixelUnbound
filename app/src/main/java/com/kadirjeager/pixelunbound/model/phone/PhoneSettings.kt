package com.kadirjeager.pixelunbound.model.phone

import android.os.Parcelable
import com.kadirjeager.pixelunbound.repositories.SettingsRepository
import kotlinx.parcelize.Parcelize

/**
 * Direct Boot snapshot of Pixel Unbound's overlay settings for Google Phone.
 * Base feature enablement and manifest downloads remain managed by official PCS.
 */
@Parcelize
data class PhoneSettings(
    val callScreenMode: SettingsRepository.CallScreenMode = SettingsRepository.CallScreenMode.DUPLEX,
    val dobbyPhoneLanguage: Boolean = false,
    val sharpieCountryMode: SettingsRepository.SharpieCountryMode = SettingsRepository.SharpieCountryMode.ALLOW_ALL,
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
) : Parcelable {

    /** Only the agentic pack can be built in the phone's language. */
    val effectiveCallScreenMode: SettingsRepository.CallScreenMode
        get() = if (dobbyPhoneLanguage) {
            SettingsRepository.CallScreenMode.FORCE_AGENTIC
        } else {
            callScreenMode
        }

    /** Returns the Scam Detection country override for [country], or null to keep Dialer's default. */
    fun getSharpieCountryOverride(country: String): Boolean? {
        return when (sharpieCountryMode) {
            SettingsRepository.SharpieCountryMode.ALLOW_ALL -> true
            SettingsRepository.SharpieCountryMode.DIALER_DEFAULT -> null
            SettingsRepository.SharpieCountryMode.FORCE_COUNTRY ->
                country.equals(sharpieCountry, ignoreCase = true)
        }
    }

}
