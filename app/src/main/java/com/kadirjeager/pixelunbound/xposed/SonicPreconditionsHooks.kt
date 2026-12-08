package com.kadirjeager.pixelunbound.xposed

import com.kadirjeager.pixelunbound.model.phone.PhoneSettings
import com.kadirjeager.pixelunbound.utils.DebugLogging
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps Audio Emoji (`Sonic`) available on outgoing calls when Pixel Unbound's "every number"
 * allowlist (`atlasEveryNumber` / `xatuEveryNumber`) makes every outgoing call in the SIM country
 * eligible for Hold for Me (`atlas`) or Direct My Call (`xatu`).
 *
 * Google Phone's `SonicPreconditions` explicitly suppresses Audio Emoji whenever
 * `isEligibleToUpgradeToXatu` or `isEligibleToUpgradeToAtlas` resolves to `true`. Because those
 * features only apply to outgoing calls, enabling "every number" hides Audio Emoji on every
 * outgoing call while leaving incoming calls unaffected.
 *
 * This hook resolves the exact `xatu` and `atlas` `ListenableFuture` fields on `SonicPreconditions`'
 * `Callable` by aligning DEX field/string opcodes with the corresponding log strings, and overrides
 * only the bypassed eligibility future(s) to `Optional.of(false)` right before `call()` evaluates
 * them—preserving all other preconditions (RTT, emergency, video, real business numbers, voicemail,
 * conference, MDD resources, and the user's Audio Emoji setting) as well as Hold for Me and Direct
 * My Call themselves.
 */
internal object SonicPreconditionsHooks {

    private const val TAG = "PhoneHooks"

    internal const val XATU_BLOCK_LOG = "call is eligible to upgrade to xatu, not showing sonic"
    internal const val ATLAS_BLOCK_LOG = "call is eligible to upgrade to atlas, not showing sonic"

    internal data class ResolvedTarget(
        val callMethod: Method,
        val xatuField: Field?,
        val atlasField: Field?
    )

    internal data class FieldNames(
        val xatuFieldName: String?,
        val atlasFieldName: String?
    )

    internal data class FieldAccess(
        val declaringClassName: String,
        val fieldName: String,
        val isRead: Boolean,
        val isFutureType: Boolean
    )

    fun isNeeded(settings: PhoneSettings): Boolean =
        settings.xatuEveryNumber || settings.atlasEveryNumber

    fun install(
        dexKit: DexKitBridge,
        classLoader: ClassLoader,
        settings: PhoneSettings
    ): ResolvedTarget? {
        if (!isNeeded(settings)) return null
        return try {
            val target = find(dexKit, classLoader)
            installResolved(target, settings)
            target
        } catch (error: Throwable) {
            XposedBridge.log("$TAG: Unable to install Sonic outgoing precondition override: $error")
            null
        }
    }

    fun resolveFromNames(
        classLoader: ClassLoader,
        callableClassName: String,
        callMethodName: String,
        xatuFieldName: String?,
        atlasFieldName: String?
    ): ResolvedTarget {
        val callableClass = Class.forName(callableClassName, false, classLoader)
        val callMethod = callableClass.getDeclaredMethod(callMethodName)
        val xatuField = xatuFieldName?.let { resolveFutureField(callableClass, it) }
        val atlasField = atlasFieldName?.let { resolveFutureField(callableClass, it) }
        check(xatuField != null || atlasField != null) {
            "No Sonic Xatu/Atlas precondition fields resolved in $callableClassName"
        }
        return ResolvedTarget(callMethod, xatuField, atlasField)
    }

    fun installResolved(target: ResolvedTarget, settings: PhoneSettings) {
        val bypassXatu = settings.xatuEveryNumber && target.xatuField != null
        val bypassAtlas = settings.atlasEveryNumber && target.atlasField != null
        if (!bypassXatu && !bypassAtlas) return

        val loggedXatu = AtomicBoolean()
        val loggedAtlas = AtomicBoolean()

        XposedBridge.hookMethod(target.callMethod, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val instance = param.thisObject ?: return
                if (bypassXatu) {
                    val overridden = runCatching {
                        overrideEligibilityFutureToFalse(instance, target.xatuField!!)
                    }.onFailure {
                        XposedBridge.log("$TAG: Failed to bypass Sonic Xatu precondition: $it")
                    }.getOrDefault(false)
                    if (overridden && (loggedXatu.compareAndSet(false, true) || DebugLogging.isEnabled())) {
                        XposedBridge.log("$TAG: Bypassed Sonic Xatu eligibility block for outgoing call")
                    }
                }
                if (bypassAtlas) {
                    val overridden = runCatching {
                        overrideEligibilityFutureToFalse(instance, target.atlasField!!)
                    }.onFailure {
                        XposedBridge.log("$TAG: Failed to bypass Sonic Atlas precondition: $it")
                    }.getOrDefault(false)
                    if (overridden && (loggedAtlas.compareAndSet(false, true) || DebugLogging.isEnabled())) {
                        XposedBridge.log("$TAG: Bypassed Sonic Atlas eligibility block for outgoing call")
                    }
                }
            }
        })

        XposedBridge.log(
            "$TAG: Sonic outgoing precondition override installed: " +
                "${target.callMethod.declaringClass.name}.${target.callMethod.name} " +
                "(xatu=${if (bypassXatu) target.xatuField?.name else "off"}, " +
                "atlas=${if (bypassAtlas) target.atlasField?.name else "off"})"
        )
    }

    private fun find(dexKit: DexKitBridge, classLoader: ClassLoader): ResolvedTarget {
        val methodData = dexKit.findMethod {
            matcher {
                usingStrings(XATU_BLOCK_LOG, ATLAS_BLOCK_LOG)
            }
        }.singleOrNull() ?: error("SonicPreconditions callable not found")

        val accesses = methodData.usingFields.map { usage ->
            val isFuture = runCatching {
                val type = Class.forName(usage.field.typeName, false, classLoader)
                Future::class.java.isAssignableFrom(type)
            }.getOrDefault(false)
            FieldAccess(
                declaringClassName = usage.field.declaredClassName,
                fieldName = usage.field.name,
                isRead = usage.usingType.isRead(),
                isFutureType = isFuture
            )
        }
        val names = resolveFieldNames(
            declaringClassName = methodData.declaredClassName,
            opNames = methodData.opNames,
            fieldAccesses = accesses,
            usingStrings = methodData.usingStrings
        )
        return resolveFromNames(
            classLoader = classLoader,
            callableClassName = methodData.declaredClassName,
            callMethodName = methodData.methodName,
            xatuFieldName = names.xatuFieldName,
            atlasFieldName = names.atlasFieldName
        )
    }

    /**
     * Walks DEX [opNames] in lockstep with DexKit's [fieldAccesses] and [usingStrings] streams
     * to map the Xatu and Atlas suppression log strings back to the exact instance fields read on
     * [declaringClassName] immediately before each check.
     */
    internal fun resolveFieldNames(
        declaringClassName: String,
        opNames: List<String>,
        fieldAccesses: List<FieldAccess>,
        usingStrings: List<String>
    ): FieldNames {
        var fieldIndex = 0
        var stringIndex = 0
        var lastOwnFieldRead: String? = null
        var xatuFieldName: String? = null
        var atlasFieldName: String? = null

        for (op in opNames) {
            when {
                isFieldOp(op) -> {
                    check(fieldIndex < fieldAccesses.size) {
                        "DEX field opcode stream exceeded usingFields (${fieldAccesses.size})"
                    }
                    val access = fieldAccesses[fieldIndex++]
                    if (access.isRead && access.isFutureType && access.declaringClassName == declaringClassName) {
                        lastOwnFieldRead = access.fieldName
                    }
                }
                isStringOp(op) -> {
                    check(stringIndex < usingStrings.size) {
                        "DEX string opcode stream exceeded usingStrings (${usingStrings.size})"
                    }
                    when (usingStrings[stringIndex++]) {
                        XATU_BLOCK_LOG -> xatuFieldName = lastOwnFieldRead
                        ATLAS_BLOCK_LOG -> atlasFieldName = lastOwnFieldRead
                    }
                }
            }
        }
        check(fieldIndex == fieldAccesses.size && stringIndex == usingStrings.size) {
            "DEX opcode alignment mismatch (fields=$fieldIndex/${fieldAccesses.size}, " +
                "strings=$stringIndex/${usingStrings.size})"
        }
        return FieldNames(xatuFieldName = xatuFieldName, atlasFieldName = atlasFieldName)
    }

    private fun isFieldOp(op: String): Boolean =
        op.startsWith("iget") || op.startsWith("iput") || op.startsWith("sget") || op.startsWith("sput")

    private fun isStringOp(op: String): Boolean =
        op == "const-string" || op == "const-string/jumbo"

    private fun resolveFutureField(callableClass: Class<*>, fieldName: String): Field {
        val field = callableClass.getDeclaredField(fieldName)
        check(field.type.isInterface && Future::class.java.isAssignableFrom(field.type)) {
            "Unexpected Sonic precondition field type for $fieldName: ${field.type.name}"
        }
        field.isAccessible = true
        return field
    }

    /**
     * Replaces [field] on [instance] with a completed proxy returning `Optional.of(false)` (or
     * `false` if unwrapped) when the current completed future evaluates to `true`.
     *
     * Returns `true` if a `true` eligibility result was overridden.
     */
    internal fun overrideEligibilityFutureToFalse(instance: Any, field: Field): Boolean {
        val original = field.get(instance) as? Future<*> ?: return false
        if (!original.isDone || original.isCancelled) return false
        val current = original.get() ?: return false
        val falseValue = falseReplacementIfTrue(current) ?: return false
        val proxy = completedFutureProxy(field.type, original, falseValue)
        field.set(instance, proxy)
        return true
    }

    /**
     * Inspects an eligibility value (`Optional<Boolean>` or `Boolean`) and returns the matching
     * false value only if it currently represents `true`; otherwise returns `null`.
     */
    internal fun falseReplacementIfTrue(current: Any): Any? {
        if (current is Boolean) {
            return if (current) java.lang.Boolean.FALSE else null
        }
        val type = current.javaClass
        val isPresent = runCatching {
            type.getMethod("isPresent").invoke(current) as? Boolean
        }.getOrNull() ?: return null
        if (!isPresent) return null
        val inner = runCatching { type.getMethod("get").invoke(current) }.getOrNull()
        if (inner != java.lang.Boolean.TRUE) return null
        return type.getMethod("of", Any::class.java).invoke(null, java.lang.Boolean.FALSE)
    }

    internal fun completedFutureProxy(
        futureType: Class<*>,
        original: Future<*>,
        overrideValue: Any
    ): Any {
        require(futureType.isInterface && Future::class.java.isAssignableFrom(futureType))
        return Proxy.newProxyInstance(futureType.classLoader, arrayOf(futureType)) { proxy, method, args ->
            when {
                method.name == "equals" -> proxy === args?.firstOrNull()
                method.name == "hashCode" -> System.identityHashCode(proxy)
                method.name == "toString" -> "PixelUnboundSonicFuture($overrideValue)"
                method.name == "isDone" && method.parameterCount == 0 -> true
                method.name == "isCancelled" && method.parameterCount == 0 -> false
                method.name == "get" -> overrideValue
                else -> try {
                    method.invoke(original, *args.orEmpty())
                } catch (error: InvocationTargetException) {
                    throw error.targetException
                }
            }
        }
    }

}
