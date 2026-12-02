package com.kadirjeager.pixelunbound.xposed

import android.content.Context
import com.kadirjeager.pixelunbound.callnotes.CallActionsCache
import com.kadirjeager.pixelunbound.callnotes.CallActionsText
import com.kadirjeager.pixelunbound.translation.TranslationProvider
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge
import java.io.File
import java.lang.reflect.Method
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Translates Call Notes suggested tasks (`CallActionsParser.parse`) into the phone's language on
 * the device while preventing cold-start re-translation of historical calls through
 * [CallActionsCache] (LRU + disk cache + `callTime` recency guard).
 */
internal object CallActionsLanguageHooks {

    private const val TAG = "PhoneHooks"
    private const val PARSER = "com/android/dialer/callnotesinfra/summarizer/callaction/CallActionsParser"

    private val epochMethods = ConcurrentHashMap<Class<*>, Method?>()

    fun install(dexKit: DexKitBridge, classLoader: ClassLoader, context: Context) {
        try {
            val parse = dexKit.findClass { matcher { usingStrings(PARSER) } }
                .map { it.getInstance(classLoader) }
                .flatMap { type ->
                    type.declaredMethods.filter {
                        it.parameterCount == 2 &&
                            it.parameterTypes[0] == String::class.java &&
                            it.parameterTypes[1].name.endsWith(".time.ZonedDateTime") &&
                            List::class.java.isAssignableFrom(it.returnType)
                    }
                }.single()
            val cache = CallActionsCache(File(context.cacheDir, CallActionsCache.CACHE_FILE_NAME))
            XposedBridge.hookMethod(parse, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        val output = param.args[0] as? String ?: return
                        val tasks = CallActionsText.parse(output) ?: return
                        val localeTag = currentLocaleTag(context)
                        when (val cached = cache.get(localeTag, output)) {
                            is CallActionsCache.CachedResult.Translated -> {
                                param.args[0] = cached.output
                                return
                            }
                            CallActionsCache.CachedResult.Unchanged -> return
                            null -> Unit
                        }
                        val callEpochSeconds = readEpochSeconds(param.args[1])
                        if (!cache.shouldTranslate(callEpochSeconds)) return
                        val translated = TranslationProvider.fromEnglish(context, tasks.texts, ::log)
                            ?: return
                        val replaced = tasks.replace(translated)
                        if (replaced != null) {
                            cache.putTranslated(localeTag, output, replaced)
                            param.args[0] = replaced
                            log("Call Notes suggested tasks shown in the phone's language")
                        } else {
                            cache.putUnchanged(localeTag, output)
                        }
                    } catch (error: Throwable) {
                        log("Call Notes suggested tasks left as they are: $error")
                    }
                }
            })
            log("Call Notes suggested tasks hook installed: ${parse.declaringClass.name}.${parse.name}")
        } catch (error: Throwable) {
            log("Call Notes suggested tasks hook unavailable: $error")
        }
    }

    private fun currentLocaleTag(context: Context): String {
        val locales = context.resources.configuration.locales
        val locale = if (!locales.isEmpty) locales.get(0) else Locale.getDefault()
        return locale.toLanguageTag()
    }

    private fun readEpochSeconds(zonedDateTime: Any?): Long? {
        zonedDateTime ?: return null
        val method = epochMethods.getOrPut(zonedDateTime.javaClass) {
            runCatching {
                zonedDateTime.javaClass.getMethod("toEpochSecond").apply { isAccessible = true }
            }.getOrNull()
        } ?: return null
        return runCatching { method.invoke(zonedDateTime) as? Long }.getOrNull()
    }

    private fun log(message: String) = XposedBridge.log("$TAG: $message")

}
