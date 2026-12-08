package com.kadirjeager.pixelunbound.xposed

import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Locates the shared private mode selector inside `FermatFeatureResolver`, preserving
 * Dialer's native SDK, Direct Boot, consent, and model checks.
 *
 * Supports both Dialer 238–248's `int()` selector (`4` = notes with summaries) and Dialer 249+'s
 * protobuf enum selector (`FERMAT_SUPPORTED_FEATURES_AUDIO_TRANSCRIPT_SUMMARY`).
 */
internal object FermatFeatureResolver {

    // Internal selector int in Dialer 238–248: 4 = notes with summaries, 5 = notes only,
    // 6 = recording, 3 = unavailable.
    const val CALL_NOTES_WITH_SUMMARIES = 4
    const val ENUM_CALL_NOTES_WITH_SUMMARIES = "FERMAT_SUPPORTED_FEATURES_AUDIO_TRANSCRIPT_SUMMARY"

    fun find(dexKit: DexKitBridge, classLoader: ClassLoader): Method {
        val resolver = dexKit.findClass {
            matcher {
                usingStrings("com/android/dialer/fermat/enabledfn/FermatFeatureResolver")
            }
        }.singleOrNull() ?: error("Fermat feature resolver not found")
        val type = resolver.getInstance(classLoader)
        val callers = listOf("isCallNotesEnabled", "isCallRecordingEnabled", "supportsSummarization")
            .map { marker ->
                resolver.findMethod {
                    matcher { usingStrings(marker) }
                }.singleOrNull() ?: error("Fermat resolver method missing or ambiguous: $marker")
            }
        return selectModeMethod(
            type,
            callers.map { caller ->
                caller.invokes.filter { it.declaredClassName == resolver.name }
                    .map { it.getMethodInstance(classLoader) }
            }
        )
    }

    internal fun selectModeMethod(type: Class<*>, callers: List<List<Method>>): Method {
        require(callers.size == 3)
        val shared = callers.map { it.toSet() }.reduce { first, next -> first intersect next }
        return shared.singleOrNull {
            it.declaringClass == type &&
                Modifier.isPrivate(it.modifiers) &&
                !Modifier.isStatic(it.modifiers) &&
                it.parameterCount == 0 &&
                resolveOverrideValueOrNull(it) != null
        } ?: error("Unsupported Fermat mode selector in ${type.name}")
    }

    internal fun resolveOverrideValue(selector: Method): Any =
        resolveOverrideValueOrNull(selector)
            ?: error("Unsupported Fermat mode selector return type: ${selector.returnType.name}")

    private fun resolveOverrideValueOrNull(selector: Method): Any? {
        val returnType = selector.returnType
        if (returnType == Int::class.javaPrimitiveType) {
            return CALL_NOTES_WITH_SUMMARIES
        }
        if (returnType.isEnum) {
            return returnType.enumConstants
                ?.filterIsInstance<Enum<*>>()
                ?.firstOrNull { it.name == ENUM_CALL_NOTES_WITH_SUMMARIES }
        }
        return null
    }

}
