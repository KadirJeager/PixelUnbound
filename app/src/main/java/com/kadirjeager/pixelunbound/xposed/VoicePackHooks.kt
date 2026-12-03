package com.kadirjeager.pixelunbound.xposed

import android.content.Context
import com.kadirjeager.pixelunbound.utils.extensions.reflectParseProto
import com.kadirjeager.pixelunbound.utils.extensions.serializeProto
import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import com.kadirjeager.pixelunbound.voicepack.VoicePack
import com.kadirjeager.pixelunbound.voicepack.VoicePackLayout
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap

/**
 * Shared hook engine pointing a Phone duplex feature ([VoicePack]) at its locally built voice
 * pack whenever a matching ready pack is found in Phone's data directory.
 */
internal class VoicePackHooks(private val pack: VoicePack) {

    @Volatile
    var activePack: VoicePackLayout.Pack? = null
        private set

    private val resolving = ThreadLocal<Boolean>()
    private val sources = Collections.synchronizedMap(WeakHashMap<Any, Unit>())
    private val sourceMethods = ArrayList<Method>()
    private lateinit var filesDir: File
    private lateinit var mddGroups: File
    private lateinit var phoneLocale: Locale
    private var downloaded: Pair<Long, List<VoicePackLayout.Group>>? = null

    fun install(
        dexKit: DexKitBridge,
        classLoader: ClassLoader,
        context: Context,
        groupSource: Class<*>,
        localeProvider: Class<*>
    ) {
        filesDir = context.filesDir
        mddGroups = File(context.dataDir, "shared_prefs/${VoicePackLayout.MDD_GROUPS}")
        phoneLocale = context.resources.configuration.locales.takeIf { !it.isEmpty }?.get(0)
            ?: Locale.getDefault()
        val lazyField = findLazyLocale(localeProvider)
        val localeGetter = findLocaleGetter(dexKit, classLoader, localeProvider, lazyField)
        val methods = findGroupMethods(groupSource)
        hookGroupSource(groupSource, methods)
        hookLocaleProvider(localeProvider, lazyField, localeGetter)
        hookUnzippedPath(dexKit, classLoader)
        SodaLocaleHooks.register(
            dexKit,
            classLoader,
            context,
            phoneLocale,
            SodaLocaleHooks.Use(pack.title) { activePack?.locale?.toLanguageTag() }
        )
        log("${pack.title} language hooks installed for ${phoneLocale.toLanguageTag()}")
    }

    /** Resolves and returns the active voice pack, triggering group lookup if needed. */
    fun resolvePack(): VoicePackLayout.Pack? {
        activePack?.let { return it }
        if (resolving.get() == true) return null
        resolving.set(true)
        try {
            val source = synchronized(sources) { sources.keys.firstOrNull() }
            if (source != null) {
                sourceMethods.firstOrNull { !Modifier.isStatic(it.modifiers) }
                    ?.apply { isAccessible = true }
                    ?.invoke(source)
                activePack?.let { return it }
            }
            // Fallback when the singleton group source was constructed before async hooks installed.
            val fallback = downloadedGroups().firstNotNullOfOrNull { group ->
                VoicePackLayout.findReadyPack(filesDir, pack, phoneLocale, group)
            }
            if (fallback != null) {
                activePack = fallback
            }
            return activePack
        } catch (error: Exception) {
            log("Unable to resolve the ${pack.title} pack: $error")
            return null
        } finally {
            resolving.set(false)
        }
    }

    private fun findGroupMethods(type: Class<*>): List<Method> = type.declaredMethods.filter {
        it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) &&
            !it.returnType.isPrimitive && it.returnType != String::class.java
    }.also { check(it.isNotEmpty()) { "no group methods in ${type.name}" } }

    private fun hookGroupSource(type: Class<*>, methods: List<Method>) {
        XposedBridge.hookAllConstructors(type, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                sources[param.thisObject] = Unit
            }
        })
        val logged = HashSet<String>()
        sourceMethods += methods
        sourceMethods.forEach { method ->
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val result = param.result ?: return
                    param.result = rewriteGroupOrNode(result) { source, ready ->
                        synchronized(logged) {
                            if (logged.add(source)) {
                                log(
                                    if (ready != null) {
                                        "${pack.title} group $source uses the ${ready.locale.toLanguageTag()} pack"
                                    } else {
                                        "No ${phoneLocale.toLanguageTag()} ${pack.title} pack for group $source; keeping English"
                                    }
                                )
                            }
                        }
                    } ?: result
                }
            })
        }
    }

    private fun rewriteGroupOrNode(
        value: Any,
        onResolved: (String, VoicePackLayout.Pack?) -> Unit
    ): Any? {
        value.serializeProto()?.let { bytes ->
            return rewriteGroup(value, bytes, onResolved)
        }
        val fields = value.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) }
            .onEach { it.isAccessible = true }
        val groupField = fields.firstOrNull { field ->
            field.get(value)?.serializeProto() != null
        } ?: return null
        val group = groupField.get(value) ?: return null
        val groupBytes = group.serializeProto() ?: return null
        val rewritten = rewriteGroup(group, groupBytes, onResolved) ?: return null
        val values = fields.map { if (it == groupField) rewritten else it.get(value) }
        val constructor = value.javaClass.declaredConstructors.firstOrNull { constructor ->
            constructor.parameterCount == fields.size &&
                constructor.parameterTypes.zip(fields).all { (type, field) -> type == field.type }
        } ?: return null
        constructor.isAccessible = true
        return constructor.newInstance(*values.toTypedArray())
    }

    private fun rewriteGroup(
        group: Any,
        bytes: ByteArray,
        onResolved: (String, VoicePackLayout.Pack?) -> Unit
    ): Any? {
        val requested = VoicePackLayout.parseGroup(pack, bytes) ?: return null
        val downloaded = downloadedGroups()
        val running = if (downloaded.isEmpty()) {
            requested
        } else {
            VoicePackLayout.runningGroup(requested, downloaded)
        }
        val ready = running?.let { VoicePackLayout.findReadyPack(filesDir, pack, phoneLocale, it) }
        activePack = ready
        onResolved(running?.sourceId ?: requested.sourceId, ready)
        ready ?: return null
        val tag = ready.locale.toLanguageTag().toByteArray(Charsets.UTF_8)
        return replaceEnglishTags(bytes, tag).reflectParseProto(group.javaClass)
    }

    private fun downloadedGroups(): List<VoicePackLayout.Group> = synchronized(this) {
        val modified = mddGroups.lastModified()
        downloaded?.takeIf { it.first == modified }?.let { return it.second }
        val groups = try {
            VoicePackLayout.readMddGroups(pack, mddGroups.readText())
        } catch (error: Exception) {
            log("Unable to read Phone's downloaded ${pack.title} files: $error")
            emptyList()
        }
        downloaded = modified to groups
        groups
    }

    private fun replaceEnglishTags(bytes: ByteArray, tag: ByteArray): ByteArray {
        val fields = ProtoWire.parseOrNull(bytes) ?: return bytes
        return ProtoWire.encode(fields.map { field ->
            if (field.wireType != LENGTH_DELIMITED) return@map field
            val text = ProtoWire.text(field)
            when {
                text in ENGLISH_TAGS -> field.withBytes(tag)
                text == null -> field.withBytes(replaceEnglishTags(field.bytes, tag))
                else -> field
            }
        })
    }

    private fun findLazyLocale(provider: Class<*>): Field = provider.declaredFields.singleOrNull {
        !Modifier.isStatic(it.modifiers) && it.type.isInterface &&
            it.type.methods.size == 2 &&
            it.type.methods.any { m -> m.parameterCount == 0 && m.returnType == Any::class.java } &&
            it.type.methods.any { m -> m.parameterCount == 0 && m.returnType == Boolean::class.javaPrimitiveType }
    }?.apply { isAccessible = true }
        ?: error("${pack.title} locale property not found in ${provider.name}")

    private fun findLocaleGetter(
        dexKit: DexKitBridge,
        classLoader: ClassLoader,
        provider: Class<*>,
        lazyField: Field
    ): Method? = runCatching {
        dexKit.getClassData(provider.name)?.methods
            ?.firstOrNull { methodData ->
                methodData.isMethod &&
                    methodData.paramCount == 0 &&
                    methodData.returnTypeName == String::class.java.name &&
                    methodData.usingFields.any { ref ->
                        ref.field.declaredClassName == provider.name && ref.field.name == lazyField.name
                    }
            }
            ?.getMethodInstance(classLoader)
    }.getOrNull()

    private fun hookLocaleProvider(provider: Class<*>, lazyField: Field, localeGetter: Method?) {
        val type = lazyField.type
        XposedBridge.hookAllConstructors(provider, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val original = lazyField.get(param.thisObject) ?: return
                lazyField.set(
                    param.thisObject,
                    Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
                        when {
                            method.name == "equals" && method.parameterCount == 1 -> false
                            method.name == "hashCode" && method.parameterCount == 0 ->
                                System.identityHashCode(original)
                            method.name == "toString" && method.parameterCount == 0 ->
                                original.toString()
                            method.returnType == Any::class.java -> {
                                resolvePack()?.locale?.toLanguageTag()
                                    ?: method.invoke(original, *args.orEmpty())
                            }
                            else -> method.invoke(original, *args.orEmpty())
                        }
                    }
                )
            }
        })
        // Also hook the locale getter directly (e.g. Dialer 248+ `enableDobbyDynamicLocale` path
        // or singleton instances created before async hook installation).
        if (localeGetter != null) {
            XposedBridge.hookMethod(localeGetter, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    resolvePack()?.let { param.result = it.locale.toLanguageTag() }
                }
            })
        }
    }

    private fun hookUnzippedPath(dexKit: DexKitBridge, classLoader: ClassLoader) {
        val type = try {
            dexKit.findClass {
                matcher { usingStrings("WithPath(unzippedFilePath=") }
            }.single().getInstance(classLoader)
        } catch (error: Exception) {
            log("${pack.title} pack path not found: $error")
            return
        }
        val constructor = type.declaredConstructors.singleOrNull {
            it.parameterTypes.contentEquals(arrayOf(String::class.java))
        } ?: run {
            log("Unsupported ${pack.title} pack path type ${type.name}")
            return
        }
        val parent = File(filesDir, pack.sourceDirectory).absoluteFile
        XposedBridge.hookMethod(constructor, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val path = File(param.args[0] as? String ?: return).absoluteFile
                if (path.parentFile != parent) return
                val ready = activePack?.takeIf { it.version.toString() == path.name } ?: return
                param.args[0] = ready.directory.absolutePath
                log("${pack.title} uses ${ready.directory.absolutePath}")
            }
        })
    }

    private fun log(message: String) = XposedBridge.log("$TAG: $message")

    companion object {
        private const val TAG = "PhoneHooks"
        private val ENGLISH_TAGS = setOf("en-US", "en-GB", "en-AU", "en-CA", "en-IE", "en-IN")
    }

}
