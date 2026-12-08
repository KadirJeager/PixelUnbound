package com.kadirjeager.pixelunbound.xposed

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Hooks Dialer 242+ `FermatFeatureResolver`'s shared private mode selector to return
 * [FermatFeatureResolver.CALL_NOTES_WITH_SUMMARIES] while retaining native availability checks.
 */
internal object CallNotesHooks {

    private const val TAG = "PhoneHooks"

    fun install(dexKit: DexKitBridge, classLoader: ClassLoader, enabled: Boolean): Method? {
        if (!enabled) return null
        return try {
            val selector = FermatFeatureResolver.find(dexKit, classLoader)
            installResolved(selector)
            selector
        } catch (error: Exception) {
            XposedBridge.log("$TAG: Unable to install Call Notes mode override: $error")
            null
        }
    }

    fun installResolved(selector: Method) {
        val overrideValue = FermatFeatureResolver.resolveOverrideValue(selector)
        XposedBridge.hookMethod(selector, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                param.result = overrideValue
            }
        })
        // `selector` is a `private final` method; under ART speed-profile (bg-dexopt), callers in
        // `FermatFeatureResolver` can inline it and bypass the hook unless deoptimized.
        val callers = selector.declaringClass.declaredMethods.filter {
            it != selector && !Modifier.isStatic(it.modifiers) && !it.isBridge && !it.isSynthetic
        }
        val deoptimized = callers.count { invokeDeoptimizeMethod(XposedBridge::class.java, it) }
        val modeLabel = (overrideValue as? Enum<*>)?.name ?: overrideValue.toString()
        XposedBridge.log(
            "$TAG: Call Notes mode override installed: ${selector.declaringClass.name}.${selector.name} " +
                "(mode=$modeLabel, deoptimized=$deoptimized/${callers.size}); " +
                "native SDK, Direct Boot, consent and model checks retained"
        )
    }

}
