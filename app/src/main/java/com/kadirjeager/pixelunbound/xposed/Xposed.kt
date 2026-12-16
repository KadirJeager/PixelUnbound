package com.kadirjeager.pixelunbound.xposed

import com.kadirjeager.pixelunbound.BuildConfig
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AGENT
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AIC
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AS
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_HEALTH
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_JOURNAL
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PHONE
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_RECORDER
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_SAFETY
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_TTS
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_WEATHER
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Primary LSPosed/Xposed package entry point for Pixel Unbound.
 *
 * Routes each supported target application (and Pixel Unbound's own `:xposed` state provider)
 * to its dedicated [XposedHooks] implementation while skipping `android` system_server.
 */
class Xposed : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam?) {
        val param = lpparam ?: return

        val hook: XposedHooks = when (param.packageName) {
            "android" -> SystemServerHooks
            BuildConfig.APPLICATION_ID -> SelfHook
            PACKAGE_NAME_PHONE -> PhoneHooks
            PACKAGE_NAME_AS -> AsHooks
            PACKAGE_NAME_AIC -> AiCoreFeatureHooks
            PACKAGE_NAME_AGENT -> ScreenshotsLanguageHooks
            PACKAGE_NAME_WEATHER -> WeatherSummaryHooks
            PACKAGE_NAME_JOURNAL -> JournalLanguageHooks
            PACKAGE_NAME_SAFETY -> CarCrashHooks
            PACKAGE_NAME_HEALTH -> ThermometerHooks
            PACKAGE_NAME_RECORDER -> RecorderHooks
            PACKAGE_NAME_TTS -> TtsSodaHooks
            else -> return
        }

        runCatching {
            hook.hook(param)
        }.onFailure { error ->
            XposedBridge.log("PixelUnbound [${param.packageName}] failed: ${error.stackTraceToString()}")
        }
    }

}
