package com.kadirjeager.pixelunbound.xposed

import android.telephony.TelephonyManager
import com.kadirjeager.pixelunbound.health.ThermometerBts
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.HEALTH_BODY_TEMPERATURE
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_getBoolean
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam

/**
 * Unlocks Pixel Thermometer's Body Temperature Sensor (BTS) in every country inside
 * `com.google.android.apps.pixel.health`.
 *
 * Hooks the standard Android framework APIs queried by `FeatureHelperImpl` (no obfuscated
 * class names needed):
 *  - `DeviceConfig.getBoolean("device_personalization_services", "Thermometer__bts_enabled", ...)`
 *    always returns `true`.
 *  - `TelephonyManager.getSimCountryIso()` returns `"us"` (which is permanently in
 *    `FeatureHelperImpl`'s built-in allowed country set), so `isInBtsEnabledCountry()` succeeds,
 *    persists `is_bts_activated=true`, and enables `BTSActivity`.
 */
object ThermometerHooks : XposedHooks {

    override val tag = "ThermometerHooks"
    private const val DEVICE_CONFIG_CLASS = "android.provider.DeviceConfig"

    override fun hook(loadPackageParam: LoadPackageParam) {
        if (!SystemProperties_getBoolean(HEALTH_BODY_TEMPERATURE, false)) return

        val deviceConfigClass = XposedHelpers.findClassIfExists(
            DEVICE_CONFIG_CLASS,
            loadPackageParam.classLoader
        )
        val deviceConfigHooks = if (deviceConfigClass != null) {
            XposedBridge.hookAllMethods(
                deviceConfigClass,
                "getBoolean",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val args = param.args ?: return
                        if (args.size < 2) return
                        val namespace = args[0] as? String
                        val name = args[1] as? String
                        if (ThermometerBts.shouldForceBtsEnabled(namespace, name)) {
                            param.result = true
                        }
                    }
                }
            )
        } else {
            emptySet()
        }

        val simCountryHooks = XposedBridge.hookAllMethods(
            TelephonyManager::class.java,
            "getSimCountryIso",
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (param.args.isNullOrEmpty()) {
                        param.result = ThermometerBts.STAND_IN_SIM_COUNTRY
                    }
                }
            }
        )

        log(
            "Thermometer BTS hooks installed " +
                "(deviceConfig=${deviceConfigHooks.size}, simCountry=${simCountryHooks.size})"
        )
    }

}
