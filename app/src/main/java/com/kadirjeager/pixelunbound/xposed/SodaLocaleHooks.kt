package com.kadirjeager.pixelunbound.xposed

import android.content.Context
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Lets Phone's on-device speech recognition (SODA) run in languages missing from
 * `SodaOnDeviceGrpcSession`'s static locale map whenever an active hooked feature requests that
 * locale and on-device speech recognition supports it.
 */
internal object SodaLocaleHooks {

    private const val TAG = "PhoneHooks"
    private const val SODA_SESSION =
        "com/android/dialer/sodatranscription/impl/ondevicegrpc/SodaOnDeviceGrpcSession"

    private val MAP_LOOKUPS = listOf(
        "j\$.util.Map\$-EL" to "getOrDefault",
        "j\$.util.Map\$-CC" to "\$default\$getOrDefault"
    )

    class Use(val feature: String, val tag: () -> String?)

    private val uses = CopyOnWriteArrayList<Use>()
    private val support = ConcurrentHashMap<String, OnDeviceSpeechSupport>()
    private val logged = ConcurrentHashMap.newKeySet<String>()
    private lateinit var context: Context
    private var state: Boolean? = null

    /** Registers [use] for [locale] and installs the shared SODA locale lookup hook once. */
    @Synchronized
    fun register(
        dexKit: DexKitBridge,
        classLoader: ClassLoader,
        context: Context,
        locale: Locale,
        use: Use
    ) {
        this.context = context.applicationContext ?: context
        supportFor(locale.toLanguageTag())
        if (state == null) state = install(dexKit, classLoader)
        if (state == true) {
            uses += use
            log("${use.feature} speech recognition can use ${locale.toLanguageTag()}")
        }
    }

    private fun install(dexKit: DexKitBridge, classLoader: ClassLoader): Boolean {
        return try {
            val map = findLocaleMap(dexKit, classLoader)
            val factories = findLocaleFactories(map)
            val hook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (param.args.size != 3 || param.args[0] !== map) return
                    val tag = param.args[1] as? String ?: return
                    if (map.containsKey(tag)) return
                    val features = uses.filter { it.tag() == tag }.map { it.feature }
                    if (features.isEmpty() || !supportFor(tag).isSupported) return
                    val value = factories.firstNotNullOfOrNull { factory ->
                        runCatching { factory.invoke(null, tag) }.getOrNull()
                            ?.takeIf { it.toString() == tag }
                    } ?: return
                    param.result = value
                    if (logged.add(tag)) {
                        log("Speech recognition uses $tag instead of Phone's en-US fallback (allowed by ${features.joinToString()})")
                    }
                }
            }
            val hooked = MAP_LOOKUPS.sumOf { (type, name) ->
                val lookup = runCatching { classLoader.loadClass(type) }.getOrNull()
                    ?: return@sumOf 0
                XposedBridge.hookAllMethods(lookup, name, hook).size
            }
            check(hooked > 0) { "no Map.getOrDefault bridge" }
            true
        } catch (error: Exception) {
            log("Speech recognition locale unavailable: $error")
            false
        }
    }

    private fun findLocaleMap(dexKit: DexKitBridge, classLoader: ClassLoader): Map<*, *> {
        return dexKit.findClass {
            matcher { usingStrings(SODA_SESSION) }
        }.map { it.getInstance(classLoader) }.flatMap { type ->
            type.declaredFields.filter {
                Modifier.isStatic(it.modifiers) && Map::class.java.isAssignableFrom(it.type)
            }.map {
                it.isAccessible = true
                it.get(null)
            }
        }.filterIsInstance<Map<*, *>>().singleOrNull {
            it.isNotEmpty() && it.keys.all { key -> key is String && key.contains('-') }
        } ?: error("SODA locale map not found")
    }

    private fun findLocaleFactories(map: Map<*, *>): List<Method> {
        val valueType = map.values.first()!!.javaClass
        return valueType.declaredMethods.filter {
            Modifier.isStatic(it.modifiers) && Modifier.isPublic(it.modifiers) &&
                valueType.isAssignableFrom(it.returnType) &&
                it.parameterTypes.contentEquals(arrayOf(String::class.java))
        }.ifEmpty { error("no locale factory in ${valueType.name}") }
    }

    private fun supportFor(tag: String): OnDeviceSpeechSupport = support.getOrPut(tag) {
        OnDeviceSpeechSupport(TAG, Locale.forLanguageTag(tag)).also { it.start(context) }
    }

    private fun log(message: String) = XposedBridge.log("$TAG: $message")

}
