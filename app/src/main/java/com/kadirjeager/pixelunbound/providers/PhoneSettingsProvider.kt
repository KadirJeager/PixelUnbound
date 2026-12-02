package com.kadirjeager.pixelunbound.providers

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.UserManager
import android.util.Log
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import com.kadirjeager.pixelunbound.BuildConfig
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PHONE
import com.kadirjeager.pixelunbound.model.phone.PhoneSettings
import com.kadirjeager.pixelunbound.repositories.SettingsRepositoryImpl
import com.kadirjeager.pixelunbound.utils.extensions.callSafely

/**
 * Direct Boot-aware [ContentProvider] serving Pixel Unbound's [PhoneSettings] snapshot to
 * Google Phone. Caller identity is restricted to [PACKAGE_NAME_PHONE].
 */
class PhoneSettingsProvider : ContentProvider() {

    companion object {
        private const val TAG = "PhoneSettingsProvider"
        private const val METHOD_GET = "get"
        private const val EXTRA_SETTINGS = "settings"

        private val URI_PHONE_SETTINGS =
            "content://${BuildConfig.APPLICATION_ID}.settings.phone".toUri()

        private val PACKAGE_ALLOWLIST = setOf(PACKAGE_NAME_PHONE)

        /** Queries Pixel Unbound for the current [PhoneSettings] snapshot, or null on failure. */
        fun getSettings(context: Context): PhoneSettings? {
            return try {
                val result = context.contentResolver
                    .callSafely(URI_PHONE_SETTINGS, METHOD_GET, null, null)
                    ?.apply { classLoader = PhoneSettings::class.java.classLoader }
                    ?.getParcelable(EXTRA_SETTINGS, PhoneSettings::class.java)
                if (result == null) {
                    val unlocked = context.getSystemService(UserManager::class.java)?.isUserUnlocked
                    Log.w(TAG, "No phone settings returned (userUnlocked=$unlocked)")
                }
                result
            } catch (e: Exception) {
                Log.w(TAG, "Unable to read phone settings", e)
                null
            }
        }
    }

    // No UI/DI initialization needed; Android shares DE SharedPreferences across this process.
    private val settings by lazy {
        SettingsRepositoryImpl(requireContext())
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (!PACKAGE_ALLOWLIST.contains(callingPackage)) {
            return null
        }
        return when (method) {
            METHOD_GET -> bundleOf(EXTRA_SETTINGS to readPhoneSettings())
            else -> null
        }
    }

    private fun readPhoneSettings() = PhoneSettings(
        callScreenMode = settings.phoneCallScreenMode.getSync(),
        dobbyPhoneLanguage = settings.phoneDobbyPhoneLanguage.getSync(),
        sharpieCountryMode = settings.phoneSharpieCountryMode.getSync(),
        sharpieCountry = settings.phoneSharpieCountry.getSync(),
        sharpiePhoneLanguage = settings.phoneSharpiePhoneLanguage.getSync(),
        atlasPhoneLanguage = settings.phoneAtlasPhoneLanguage.getSync(),
        atlasEveryNumber = settings.phoneAtlasEveryNumber.getSync(),
        beeslyPhoneLanguage = settings.phoneBeeslyPhoneLanguage.getSync(),
        xatuAllowMetered = settings.phoneXatuAllowMetered.getSync(),
        xatuPhoneLanguage = settings.phoneXatuPhoneLanguage.getSync(),
        xatuEveryNumber = settings.phoneXatuEveryNumber.getSync(),
        stringsPhoneLanguage = settings.phoneStringsPhoneLanguage.getSync(),
        fermatModeFix = settings.phoneFermatModeFix.getSync(),
        fermatPhoneLanguage = settings.phoneFermatPhoneLanguage.getSync(),
        disclaimerCountryFallback = settings.phoneDisclaimerCountryFallback.getSync(),
        callRecordingBeep = settings.phoneCallRecordingBeep.getSync(),
        extraFeatureGates = settings.phoneExtraFeatureGates.getSync(),
        debugLogging = settings.phoneDebugLogging.getSync()
    )

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

}
