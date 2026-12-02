package com.kadirjeager.pixelunbound.xposed

import com.kadirjeager.pixelunbound.BuildConfig
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AS
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Allows Android System Intelligence (`com.google.android.as`) to reach Pixel Unbound's
 * on-device `TranslationProvider` without requiring a separate Magisk sysconfig module.
 *
 * Scoped strictly to `callerPkg == com.google.android.as` and
 * `targetPkg == BuildConfig.APPLICATION_ID`.
 */
object SystemAssociationHooks : XposedHooks {

    override val tag = "SystemAssociationHooks"
    private const val AMS_CLASS = "com.android.server.am.ActivityManagerService"
    private const val METHOD_VALIDATE_ASSOCIATION = "validateAssociationAllowedLocked"

    override fun hook(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "android") return

        val amsClass = XposedHelpers.findClassIfExists(AMS_CLASS, lpparam.classLoader)
        if (amsClass == null) {
            log("$AMS_CLASS not found")
            return
        }

        val hooks = XposedBridge.hookAllMethods(
            amsClass,
            METHOD_VALIDATE_ASSOCIATION,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val args = param.args ?: return
                    if (args.size < 3) return
                    val callerPkg = args[0] as? String ?: return
                    val targetPkg = args[2] as? String ?: return
                    if (callerPkg == PACKAGE_NAME_AS && targetPkg == BuildConfig.APPLICATION_ID) {
                        param.result = true
                    }
                }
            }
        )
        log(
            "Installed ${hooks.size} hook(s) on $AMS_CLASS.$METHOD_VALIDATE_ASSOCIATION " +
                "for $PACKAGE_NAME_AS -> ${BuildConfig.APPLICATION_ID}"
        )
    }

}
