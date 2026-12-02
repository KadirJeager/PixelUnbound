package com.kadirjeager.pixelunbound.xposed

import android.content.Context
import com.kadirjeager.pixelunbound.recorder.RecorderFlags
import com.kadirjeager.pixelunbound.utils.extensions.reflectParseProto
import com.kadirjeager.pixelunbound.utils.extensions.serializeProto
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale

/**
 * Generic Xposed hook for Google's Stable File-backed Phenotype flag base class (`Lric` / `Lrjo`
 * in `com.google.android.libraries.phenotype.client.stable`).
 *
 * Unlike TikTok `FlagValueHolder`, Stable Phenotype flags share a single abstract base class
 * containing two `String` fields (Mendel package name and flag name/ID) and concrete `Object`
 * reader methods (`()`, `(Context)`, `(Context, Account)`). All callers invoke these readers via
 * the `Lrjo` interface, preventing ART inlining. Hooking the base readers with `afterHookedMethod`
 * overrides scalars and transforms protobuf-backed list flags in-memory without touching on-disk
 * Phenotype files or being overwritten by server syncs.
 */
internal object StablePhenotypeFlagHooks {

    private const val ANCHOR_PHENOTYPE_CONTEXT = "Must call PhenotypeContext.setContext() first"
    private const val ANCHOR_FILE_PHENOTYPE = "FilePhenotypeFlags"

    /**
     * Override specification for a Stable Phenotype package.
     */
    interface Overrides {
        /** Returns a scalar override (e.g. `Boolean`, `Long`, `String`) for [flagName], or `null`. */
        fun scalarOverride(flagName: String): Any? = null

        /**
         * Returns a cache key suffix + wire-byte transformer for proto flags (such as
         * `StringListParam` or `45725480`), or `null` if [flagName] is not overridden as a proto.
         */
        fun protoTransform(flagName: String): ProtoTransform? = null
    }

    /**
     * Wire-format transformation paired with a deterministic cache-key suffix (such as the active
     * locale tag or entries list) so concurrent reads with the same input proto reuse one instance.
     */
    data class ProtoTransform(
        val cacheKeySuffix: String,
        val rewrite: (ByteArray) -> ByteArray?
    )

    /**
     * Installs Stable Phenotype overrides for [mendelPackage] using [RecorderFlags] and [config].
     */
    fun install(
        dexKit: DexKitBridge,
        classLoader: ClassLoader,
        mendelPackage: String,
        config: RecorderFlags.FeatureConfig,
        owner: XposedHooks,
        localeProvider: () -> Locale = { Locale.getDefault() }
    ) {
        if (!config.anyEnabled) return
        val overrides = object : Overrides {
            override fun scalarOverride(flagName: String): Any? {
                return RecorderFlags.booleanOverride(flagName, config)
            }

            override fun protoTransform(flagName: String): ProtoTransform? {
                val locale = localeProvider()
                if (RecorderFlags.shouldRewriteProto45725480(flagName, config)) {
                    val tag = RecorderFlags.formatLanguageTag(locale) ?: return null
                    return ProtoTransform(tag) { bytes ->
                        RecorderFlags.rewriteProto45725480(bytes, tag)
                    }
                }
                val entries = RecorderFlags.listEntriesFor(flagName, config, locale)
                if (entries.isEmpty()) return null
                return ProtoTransform(entries.joinToString("\u0000")) { bytes ->
                    RecorderFlags.addStringListEntries(bytes, entries)
                }
            }
        }
        install(dexKit, classLoader, mendelPackage, owner, overrides)
    }

    /**
     * Discovers the Stable Phenotype base class (`Lric`) in [dexKit] and hooks its concrete
     * `Object` reader methods for [mendelPackage].
     */
    fun install(
        dexKit: DexKitBridge,
        classLoader: ClassLoader,
        mendelPackage: String,
        owner: XposedHooks,
        overrides: Overrides
    ) {
        val baseClass = findBaseClass(dexKit, classLoader)
        val stringFields = findStringFields(baseClass)
        val readers = findReaderMethods(baseClass)
        check(readers.isNotEmpty()) { "No Stable Phenotype reader methods found on ${baseClass.name}" }

        val protoCache = Collections.synchronizedMap(HashMap<String, MutableMap<Any, Any>>())
        val loggedFlags = Collections.synchronizedSet(HashSet<String>())
        val loggedErrors = Collections.synchronizedSet(HashSet<String>())

        val hook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val instance = param.thisObject ?: return
                val flagName = resolveFlagName(instance, stringFields, mendelPackage) ?: return

                overrides.scalarOverride(flagName)?.let { scalar ->
                    param.result = scalar
                    if (loggedFlags.add(flagName)) {
                        owner.log("Overrode scalar flag $flagName=$scalar")
                    }
                    return
                }

                val original = param.result ?: return
                val transform = overrides.protoTransform(flagName) ?: return
                val cacheKey = "$flagName\u0000${transform.cacheKeySuffix}"
                val perKeyCache = synchronized(protoCache) {
                    protoCache.getOrPut(cacheKey) {
                        Collections.synchronizedMap(IdentityHashMap())
                    }
                }

                synchronized(perKeyCache) {
                    perKeyCache[original]?.let { cached ->
                        if (cached !== original) {
                            param.result = cached
                        }
                        return
                    }

                    try {
                        val bytes = original.serializeProto() ?: return
                        val rewritten = transform.rewrite(bytes)
                        if (rewritten == null) {
                            perKeyCache[original] = original
                            return
                        }
                        val parsed = rewritten.reflectParseProto(original.javaClass) ?: return
                        perKeyCache[original] = parsed
                        param.result = parsed
                        if (loggedFlags.add(flagName)) {
                            owner.log("Applied proto override for $flagName")
                        }
                    } catch (error: Throwable) {
                        if (loggedErrors.add(flagName)) {
                            owner.log("Failed to rewrite proto flag $flagName: $error")
                        }
                    }
                }
            }
        }

        readers.forEach { reader -> XposedBridge.hookMethod(reader, hook) }
        owner.log(
            "Stable Phenotype hooks installed for $mendelPackage on ${readers.size} reader(s) in ${baseClass.name}"
        )
    }

    private fun findBaseClass(dexKit: DexKitBridge, classLoader: ClassLoader): Class<*> {
        val anchored = dexKit.findClass {
            matcher { usingStrings(ANCHOR_PHENOTYPE_CONTEXT, ANCHOR_FILE_PHENOTYPE) }
        }.mapNotNull { runCatching { it.getInstance(classLoader) }.getOrNull() }
            .distinct()

        if (anchored.size == 1) return anchored.single()

        val fallback = dexKit.findMethod {
            matcher { usingStrings(ANCHOR_PHENOTYPE_CONTEXT) }
        }.mapNotNull { runCatching { it.getMethodInstance(classLoader).declaringClass }.getOrNull() }
            .distinct()

        return fallback.singleOrNull()
            ?: error("Expected single Stable Phenotype base class, found ${fallback.map { it.name }}")
    }

    private fun findStringFields(baseClass: Class<*>): Pair<Field, Field> {
        val stringFields = baseClass.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .onEach { it.isAccessible = true }

        check(stringFields.size == 2) {
            "Expected 2 non-static String fields on ${baseClass.name}, found ${stringFields.size}"
        }
        return stringFields[0] to stringFields[1]
    }

    /**
     * Resolves the flag name from the two `String` fields on [instance] by matching
     * [mendelPackage] dynamically, ensuring correctness regardless of JVM/ART field ordering.
     */
    private fun resolveFlagName(
        instance: Any,
        fields: Pair<Field, Field>,
        mendelPackage: String
    ): String? {
        val first = fields.first.get(instance) as? String
        val second = fields.second.get(instance) as? String
        val flagName = when {
            first == mendelPackage -> second
            second == mendelPackage -> first
            else -> null
        }
        return flagName?.takeIf { it.isNotBlank() }
    }

    /**
     * Concrete, non-static `Object`-returning reader methods: `()`, `(Context)`, `(Context, *)`.
     */
    private fun findReaderMethods(baseClass: Class<*>): List<Method> {
        return baseClass.declaredMethods
            .filter { method ->
                !Modifier.isStatic(method.modifiers) &&
                    !Modifier.isAbstract(method.modifiers) &&
                    !method.isBridge &&
                    !method.isSynthetic &&
                    method.returnType == Any::class.java &&
                    (
                        method.parameterCount == 0 ||
                            (method.parameterCount in 1..2 && method.parameterTypes[0] == Context::class.java)
                        )
            }
            .distinct()
    }

}
