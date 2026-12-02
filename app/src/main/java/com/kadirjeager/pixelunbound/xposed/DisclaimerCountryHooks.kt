package com.kadirjeager.pixelunbound.xposed

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Modifier

/**
 * Allows Call Notes, Call Recording, and Take a Message to play disclaimers in countries Google's
 * `DisclaimerLocaleResolver` map omits by wrapping the returned map with [CountryFallbackMap],
 * returning every shipped disclaimer locale with `en-US` first for unmapped countries.
 */
internal object DisclaimerCountryHooks {

    private const val TAG = "PhoneHooks"
    private const val FALLBACK_LOCALE = "en-US"

    private val MAP_COUNTRIES = arrayOf("at", "br", "cz", "sg", "tw", "us")

    fun install(dexKit: DexKitBridge, classLoader: ClassLoader) {
        val method = try {
            dexKit.findMethod {
                matcher {
                    usingEqStrings(*MAP_COUNTRIES)
                    paramCount = 0
                    returnType = "java.lang.Object"
                }
            }.singleOrNull()?.getMethodInstance(classLoader)
                ?: error("disclaimer country map not found")
        } catch (error: Throwable) {
            log("Disclaimer country fallback unavailable: $error")
            return
        }
        XposedBridge.hookMethod(method, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                @Suppress("UNCHECKED_CAST")
                val map = param.result as? Map<Any?, Any?> ?: return
                val fallback = fallbackLocales(map) ?: run {
                    log("Disclaimer country fallback: unexpected map values, keeping Google's map")
                    return
                }
                param.result = CountryFallbackMap(map, fallback)
            }
        })
        log("Disclaimer country fallback installed on ${method.declaringClass.name}.${method.name}")
    }

    private fun fallbackLocales(map: Map<Any?, Any?>): List<Any>? {
        val sample = map.values.asSequence().filterIsInstance<List<*>>().flatten().firstOrNull()
            ?: return null
        val type = sample.javaClass.takeIf { it.isEnum } ?: sample.javaClass.superclass
            ?.takeIf { it.isEnum } ?: return null
        val constants = type.enumConstants?.toList()?.filterNotNull() ?: return null
        val english = constants.firstOrNull { tag(it) == FALLBACK_LOCALE } ?: return null
        return listOf(english) + constants.filter { it !== english }
    }

    private fun tag(constant: Any): String? = constant.javaClass.declaredFields
        .filter { !Modifier.isStatic(it.modifiers) && it.type == String::class.java }
        .firstNotNullOfOrNull { field ->
            field.isAccessible = true
            (field.get(constant) as? String)?.takeIf { it.contains('-') }
        }

    private class CountryFallbackMap(
        private val base: Map<Any?, Any?>,
        private val fallback: List<Any>
    ) : Map<Any?, Any?> by base {
        private val logged = HashSet<Any?>()

        override fun get(key: Any?): Any? {
            base[key]?.let { return it }
            if (key !is String) return null
            synchronized(logged) {
                if (logged.add(key)) {
                    log("No disclaimer locale for country \"$key\"; offering all, $FALLBACK_LOCALE first")
                }
            }
            return fallback
        }

        override fun containsKey(key: Any?): Boolean = key is String || base.containsKey(key)
    }

    private fun log(message: String) = XposedBridge.log("$TAG: $message")

}
