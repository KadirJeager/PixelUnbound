package com.kadirjeager.pixelunbound.xposed

import android.app.AndroidAppHelper
import android.content.res.Resources
import com.kadirjeager.pixelunbound.asi.AsFlagOverrides
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AS_GEMINI_DAILY_BRIEF
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AS_LIVE_TRANSLATE_LANGUAGE
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.AS_NOTIFICATION_ORGANIZER
import com.kadirjeager.pixelunbound.utils.DexKitSession.withDexKit
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_get
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_getBoolean
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam
import java.util.Locale

/**
 *  Hooks Android System Intelligence (ASI) for Path B language and feature overrides:
 *  - Notification Organizer ([AS_NOTIFICATION_ORGANIZER]) via [AsFlagHooks] and
 *    [NotificationClassifierHooks].
 *  - Gemini Daily Brief ([AS_GEMINI_DAILY_BRIEF]) via [AsFlagHooks].
 *  - Live Translate / Voice Translate ([AS_LIVE_TRANSLATE_LANGUAGE]) via [AsFlagHooks].
 *
 *  Now Playing and Force GSA remain solely in official PCS.
 */
object AsHooks : XposedHooks {

    override val tag = "AsHooks"

    override fun hook(loadPackageParam: LoadPackageParam) {
        hookLanguageFeatures(loadPackageParam)
    }

    /**
     *  Features turned on for the phone's language and SIM country. The flag overrides apply in
     *  every ASI process, so each reads the same values; notification text is only translated in
     *  the main process, where notifications are classified.
     */
    private fun hookLanguageFeatures(loadPackageParam: LoadPackageParam) {
        val notificationOrganizer = SystemProperties_getBoolean(AS_NOTIFICATION_ORGANIZER, false)
        val dailyBrief = SystemProperties_getBoolean(AS_GEMINI_DAILY_BRIEF, false)
        val liveTranslate = SystemProperties_getBoolean(AS_LIVE_TRANSLATE_LANGUAGE, false)
        if (!notificationOrganizer && !dailyBrief && !liveTranslate) return
        try {
            val locale = Resources.getSystem().configuration.locales.get(0) ?: Locale.getDefault()
            val overrides = AsFlagOverrides.Builder().apply {
                if (notificationOrganizer) plus(AsFlagOverrides.notificationOrganizer(locale, simCountry()))
                if (dailyBrief) plus(AsFlagOverrides.geminiDailyBrief())
                if (liveTranslate) plus(AsFlagOverrides.liveTranslate(locale))
            }.build()
            withDexKit(loadPackageParam.appInfo.sourceDir) { dexKit ->
                AsFlagHooks.install(dexKit, loadPackageParam.classLoader, overrides)
                if (notificationOrganizer && loadPackageParam.processName == loadPackageParam.packageName) {
                    NotificationClassifierHooks.install(dexKit, loadPackageParam.classLoader) {
                        AndroidAppHelper.currentApplication()
                    }
                }
            }
        } catch (error: Throwable) {
            log("ASI language features unavailable: $error")
        }
    }

    /** The SIM's country (first SIM), else the network's, upper case as ASI lists countries. */
    private fun simCountry(): String? = listOf("gsm.sim.operator.iso-country", "gsm.operator.iso-country")
        .firstNotNullOfOrNull { key ->
            SystemProperties_get(key)?.split(',')?.firstOrNull { it.isNotBlank() }
        }?.trim()?.uppercase(Locale.ROOT)

}
