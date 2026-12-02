package com.kadirjeager.pixelunbound.xposed

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge

/**
 * Hooks Dialer 242+ `FermatFeatureResolver`'s shared private mode selector to return
 * [FermatFeatureResolver.CALL_NOTES_WITH_SUMMARIES] while retaining native availability checks.
 */
internal object CallNotesHooks {

    private const val TAG = "PhoneHooks"

    fun install(dexKit: DexKitBridge, classLoader: ClassLoader, enabled: Boolean) {
        if (!enabled) return
        try {
            val selector = FermatFeatureResolver.find(dexKit, classLoader)
            XposedBridge.hookMethod(selector, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    param.result = FermatFeatureResolver.CALL_NOTES_WITH_SUMMARIES
                }
            })
            XposedBridge.log(
                "$TAG: Call Notes mode override installed: ${selector.declaringClass.name}.${selector.name}; " +
                    "native SDK, Direct Boot, consent and model checks retained"
            )
        } catch (error: Exception) {
            XposedBridge.log("$TAG: Unable to install Call Notes mode override: $error")
        }
    }

}
