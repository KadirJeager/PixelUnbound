package com.kadirjeager.pixelunbound.xposed

import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.WIFI_COUNTRY_CODE
import com.kadirjeager.pixelunbound.repositories.DeviceConfigPropertiesRepository.Companion.WIFI_SIX_GHZ
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_get
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_getBoolean
import com.kadirjeager.pixelunbound.wifi.WifiSixGhzCountry
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hooks `com.android.server.wifi.WifiCountryCode` inside `system_server` so Wi-Fi and
 * 6 GHz SoftAP (Hotspot) stay locked to the configured regulatory country code (default `DE`)
 * across reboots, SIM/telephony country updates, airplane mode toggles, and Wi-Fi restarts.
 *
 * Because `service-wifi.jar` lives in the Wi-Fi APEX and is loaded via a dedicated classloader
 * during `SystemServer` startup, this hook intercepts
 * `SystemServiceManager.loadClassFromLoader` when `WifiService` loads.
 */
object WifiSixGhzHooks : XposedHooks {

    override val tag = "WifiSixGhzHooks"

    private const val SYSTEM_SERVICE_MANAGER_CLASS = "com.android.server.SystemServiceManager"
    private const val METHOD_LOAD_CLASS_FROM_LOADER = "loadClassFromLoader"
    private const val WIFI_SERVICE_CLASS = "com.android.server.wifi.WifiService"
    private const val WIFI_COUNTRY_CODE_CLASS = "com.android.server.wifi.WifiCountryCode"

    private val wifiHooksInstalled = AtomicBoolean(false)

    override fun hook(loadPackageParam: XC_LoadPackage.LoadPackageParam) {
        if (loadPackageParam.packageName != "android") return

        // Direct lookup in case WifiCountryCode is already visible on the system_server classloader.
        XposedHelpers.findClassIfExists(WIFI_COUNTRY_CODE_CLASS, loadPackageParam.classLoader)?.let {
            installWifiCountryCodeHooks(it)
            return
        }

        val ssmClass = XposedHelpers.findClassIfExists(
            SYSTEM_SERVICE_MANAGER_CLASS,
            loadPackageParam.classLoader
        )
        if (ssmClass == null) {
            log("$SYSTEM_SERVICE_MANAGER_CLASS not found")
            return
        }

        val hooks = XposedBridge.hookAllMethods(
            ssmClass,
            METHOD_LOAD_CLASS_FROM_LOADER,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val args = param.args ?: return
                    if (args.size < 2) return
                    val className = args[0] as? String ?: return
                    if (className != WIFI_SERVICE_CLASS) return
                    val wifiClassLoader = args[1] as? ClassLoader ?: return
                    val countryCodeClass = XposedHelpers.findClassIfExists(
                        WIFI_COUNTRY_CODE_CLASS,
                        wifiClassLoader
                    )
                    if (countryCodeClass != null) {
                        installWifiCountryCodeHooks(countryCodeClass)
                    } else {
                        log("$WIFI_COUNTRY_CODE_CLASS not found in Wi-Fi APEX classloader")
                    }
                }
            }
        )
        log("Waiting for $WIFI_SERVICE_CLASS via ${hooks.size} $SYSTEM_SERVICE_MANAGER_CLASS hook(s)")
    }

    private fun installWifiCountryCodeHooks(countryCodeClass: Class<*>) {
        if (!wifiHooksInstalled.compareAndSet(false, true)) return

        val pickHooks = XposedBridge.hookAllMethods(
            countryCodeClass,
            "pickCountryCode",
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val override = currentOverrideCountryCode() ?: return
                    param.result = override
                }
            }
        )

        val getHooks = XposedBridge.hookAllMethods(
            countryCodeClass,
            "getCountryCode",
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val override = currentOverrideCountryCode() ?: return
                    param.result = override
                }
            }
        )

        val nativeHooks = XposedBridge.hookAllMethods(
            countryCodeClass,
            "setCountryCodeNative",
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val override = currentOverrideCountryCode() ?: return
                    val args = param.args ?: return
                    if (args.isNotEmpty() && args[0] is String) {
                        args[0] = override
                    }
                }
            }
        )

        // Ensure ART does not inline pickCountryCode into its callers.
        countryCodeClass.declaredMethods
            .filter { it.name == "updateCountryCode" || it.name == "getCountryCode" }
            .forEach { deoptimize(it) }

        log(
            "Installed WifiCountryCode hooks " +
                "(pick=${pickHooks.size}, get=${getHooks.size}, native=${nativeHooks.size}, " +
                "activeOverride=${currentOverrideCountryCode()})"
        )
    }

    private fun currentOverrideCountryCode(): String? {
        val enabled = SystemProperties_getBoolean(WIFI_SIX_GHZ, false)
        if (!enabled) return null
        val raw = SystemProperties_get(WIFI_COUNTRY_CODE)
        return WifiSixGhzCountry.effectiveCountryCode(true, raw)
    }

}
