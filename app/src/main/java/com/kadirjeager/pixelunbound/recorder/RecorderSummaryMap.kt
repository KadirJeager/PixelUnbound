package com.kadirjeager.pixelunbound.recorder

import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Locale

/**
 * Enriches Pixel Recorder's on-device summarization language-to-AICore-feature-ID map
 * (`SummarizationModelManagerImpl`, e.g. `{"en": 202, "ja": 215, "de": 250, "fr": 251}`)
 * by copying the English feature ID entry (`202` or `102`) for the device's language when absent.
 */
object RecorderSummaryMap {

    /** Source language key whose AICore feature ID is cloned for unsupported languages. */
    const val ENGLISH = "en"

    private const val GUAVA_IMMUTABLE_MAP = "com.google.common.collect.ImmutableMap"

    /**
     * Extracts the target ISO-639 language code from [locale] when it is non-blank,
     * not undetermined (`"und"`), and not English (`"en"`). Returns `null` otherwise.
     */
    fun targetLanguage(locale: Locale): String? {
        return locale.language
            .lowercase(Locale.ROOT)
            .takeIf { it.isNotBlank() && it != ENGLISH && it != "und" }
    }

    /**
     * Returns an enriched copy of [map] containing [locale]'s language mapped to [map]'s `"en"`
     * value, or `null` if [map] is empty, missing `"en"`, already has the target language, or
     * [locale] is English/undetermined.
     *
     * When Guava `ImmutableMap` (unobfuscated via [classLoader] or obfuscated via
     * [expectedType] / [map]'s class hierarchy) is available and type-compatible, an
     * `ImmutableMap` copy is returned; otherwise a [LinkedHashMap] copy is returned.
     */
    fun enrich(
        map: Map<*, *>,
        locale: Locale,
        classLoader: ClassLoader? = null,
        expectedType: Class<*>? = null
    ): Map<*, *>? {
        val targetLang = targetLanguage(locale) ?: return null
        return enrich(map, targetLang, classLoader, expectedType)
    }

    /**
     * Returns an enriched copy of [map] containing [targetLanguage] mapped to [map]'s `"en"`
     * value, or `null` when no change is applicable.
     */
    fun enrich(
        map: Map<*, *>,
        targetLanguage: String,
        classLoader: ClassLoader? = null,
        expectedType: Class<*>? = null
    ): Map<*, *>? {
        val targetLang = targetLanguage.trim()
            .lowercase(Locale.ROOT)
            .takeIf { it.isNotBlank() && it != ENGLISH && it != "und" }
            ?: return null
        if (map.isEmpty()) return null
        if (map.containsKey(targetLang)) return null
        val englishValue = map[ENGLISH] ?: return null

        val updated = LinkedHashMap<Any?, Any?>(map)
        updated[targetLang] = englishValue
        return toCompatibleMap(updated, map, classLoader, expectedType)
    }

    private fun toCompatibleMap(
        updated: LinkedHashMap<Any?, Any?>,
        original: Map<*, *>,
        classLoader: ClassLoader?,
        expectedType: Class<*>?
    ): Map<*, *> {
        val requiredType = expectedType ?: Map::class.java

        // 1. Standard Guava ImmutableMap.copyOf(Map) when present on the provided classLoader.
        if (classLoader != null) {
            val guavaImmutableMap = runCatching {
                Class.forName(GUAVA_IMMUTABLE_MAP, false, classLoader)
            }.getOrNull()
            if (guavaImmutableMap != null && requiredType.isAssignableFrom(guavaImmutableMap)) {
                copyViaStaticMethod(guavaImmutableMap, requiredType, updated)?.let { return it }
            }
        }

        // 2. Direct/obfuscated ImmutableMap (e.g. R8-renamed Lujt;) via expectedType or runtime hierarchy.
        val candidateClasses = buildList {
            if (expectedType != null && !expectedType.isInterface) add(expectedType)
            generateSequence<Class<*>>(original.javaClass) { it.superclass }
                .takeWhile { it != Any::class.java }
                .filter { !it.isInterface }
                .forEach(::add)
        }.distinct()

        for (candidate in candidateClasses) {
            copyViaStaticMethod(candidate, requiredType, updated)?.let { return it }
        }

        // 3. Fallback for R8-obfuscated ImmutableMap if copyOf(Map) was stripped but builder() kept.
        if (expectedType != null && !expectedType.isAssignableFrom(LinkedHashMap::class.java)) {
            for (candidate in candidateClasses) {
                buildViaBuilder(candidate, expectedType, updated)?.let { return it }
            }
        }

        return updated
    }

    private fun copyViaStaticMethod(
        holder: Class<*>,
        requiredType: Class<*>,
        source: Map<Any?, Any?>
    ): Map<*, *>? {
        val copyOf = holder.declaredMethods.firstOrNull { method ->
            Modifier.isStatic(method.modifiers) &&
                method.parameterTypes.contentEquals(arrayOf(Map::class.java)) &&
                Map::class.java.isAssignableFrom(method.returnType) &&
                !method.returnType.isInterface &&
                requiredType.isAssignableFrom(method.returnType)
        }?.apply { isAccessible = true } ?: return null

        return runCatching { copyOf.invoke(null, source) as? Map<*, *> }.getOrNull()
            ?.takeIf { requiredType.isInstance(it) }
    }

    private fun buildViaBuilder(
        holder: Class<*>,
        requiredType: Class<*>,
        source: Map<Any?, Any?>
    ): Map<*, *>? {
        val builderFactories = holder.declaredMethods.filter { method ->
            Modifier.isStatic(method.modifiers) &&
                method.parameterCount == 0 &&
                !method.returnType.isPrimitive &&
                method.returnType != holder
        }
        for (factory in builderFactories) {
            val builderClass = factory.returnType
            val putMethod: Method = builderClass.methods.firstOrNull { method ->
                !Modifier.isStatic(method.modifiers) &&
                    method.parameterCount == 2 &&
                    method.parameterTypes[0] == Any::class.java &&
                    method.parameterTypes[1] == Any::class.java &&
                    (method.returnType == builderClass || method.returnType == Void.TYPE)
            } ?: continue
            val buildMethod: Method = builderClass.methods.firstOrNull { method ->
                !Modifier.isStatic(method.modifiers) &&
                    method.parameterCount == 0 &&
                    Map::class.java.isAssignableFrom(method.returnType) &&
                    requiredType.isAssignableFrom(method.returnType)
            } ?: continue

            val built = runCatching {
                factory.isAccessible = true
                putMethod.isAccessible = true
                buildMethod.isAccessible = true
                val builder = factory.invoke(null) ?: return@runCatching null
                for ((key, value) in source) {
                    putMethod.invoke(builder, key, value)
                }
                buildMethod.invoke(builder) as? Map<*, *>
            }.getOrNull()
            if (built != null && requiredType.isInstance(built)) return built
        }
        return null
    }

}
