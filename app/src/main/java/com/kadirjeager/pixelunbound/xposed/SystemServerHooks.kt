package com.kadirjeager.pixelunbound.xposed

import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Runs all `android` (`system_server`) hooks independently so a failure in one hook
 * never prevents another system hook from installing.
 */
object SystemServerHooks : XposedHooks {

    override val tag = "SystemServerHooks"

    private val delegates: List<XposedHooks> = listOf(
        SystemAssociationHooks,
        WifiSixGhzHooks
    )

    override fun hook(loadPackageParam: XC_LoadPackage.LoadPackageParam) {
        if (loadPackageParam.packageName != "android") return
        delegates.forEach { delegate ->
            runCatching {
                delegate.hook(loadPackageParam)
            }.onFailure { error ->
                log("${delegate.tag} failed: ${error.stackTraceToString()}")
            }
        }
    }

}
