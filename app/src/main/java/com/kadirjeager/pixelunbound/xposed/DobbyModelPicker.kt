package com.kadirjeager.pixelunbound.xposed

import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Constructor
import java.lang.reflect.Modifier

/**
 * Resolves Dialer's Call Screen model picker constructor across versions (10/11 parameters,
 * including Dialer 248+'s trailing `enableDobbyDynamicLocale` flag and Dialer 251+'s wrapped
 * agentic flag helper) and overrides its agentic and optionally region flag providers.
 */
internal class DobbyModelPicker private constructor(
    val constructor: Constructor<*>,
    val hasDynamicLocale: Boolean,
    private val agenticHelperConstructor: Constructor<*>?
) {

    val localeProvider: Class<*> = constructor.parameterTypes[0]
    val flagType: Class<*> = constructor.parameterTypes[1]
    private val trailingFlags = if (hasDynamicLocale) 1 else 0
    private val regionStart = constructor.parameterCount - 7 - trailingFlags

    /** Overrides both agentic/manual providers and the 7 region providers. */
    fun overrideProviders(
        args: Array<Any?>,
        agentic: Any,
        regionOffset: Int,
        enabled: Any,
        disabled: Any
    ) {
        require(args.size == constructor.parameterCount && regionOffset in 0..6)
        overrideAgentic(args, agentic)
        for (offset in 0..6) {
            args[regionStart + offset] = if (offset == regionOffset) enabled else disabled
        }
    }

    /** Overrides only the agentic/manual providers, leaving Dialer/PCS's region providers intact. */
    fun overrideAgentic(args: Array<Any?>, agentic: Any) {
        require(args.size == constructor.parameterCount)
        val helperConstructor = agenticHelperConstructor
        if (helperConstructor != null) {
            val locale = requireNotNull(args[0]) {
                "Missing Dobby localeProvider argument for ${constructor.declaringClass.name}"
            }
            val helperArgs = Array<Any?>(helperConstructor.parameterCount) { index ->
                when (helperConstructor.parameterTypes[index]) {
                    flagType -> agentic
                    localeProvider -> locale
                    else -> error("Unexpected agentic helper parameter: ${helperConstructor.parameterTypes[index].name}")
                }
            }
            args[2] = helperConstructor.newInstance(*helperArgs)
            return
        }
        // 238: agentic + manual-screening flags (regionStart=4);
        // 242+: removed manual-screening flag (regionStart=3);
        // 248+: appended enableDobbyDynamicLocale at the end (regionStart=3, trailingFlags=1);
        // 251+: wrapped agentic flags in a concrete helper at index 2 (handled above).
        for (index in 2 until regionStart) {
            args[index] = agentic
        }
    }

    companion object {
        private const val DYNAMIC_LOCALE_FLAG = "enableDobbyDynamicLocale"

        fun find(dexKit: DexKitBridge, classLoader: ClassLoader): DobbyModelPicker {
            val classData = dexKit.findClass {
                matcher {
                    usingStrings(
                        "dobby-duplex-files",
                        "dobbySingletonLocaleProvider",
                        "downloadPath",
                        "isUserInUs",
                        "isUserInIn"
                    )
                }
            }.singleOrNull() ?: error("Dobby model picker not found")
            val hasDynamicLocale = classData.findMethod {
                matcher {
                    usingStrings(DYNAMIC_LOCALE_FLAG)
                }
            }.any { it.name == "<init>" }
            return resolve(classData.getInstance(classLoader), hasDynamicLocale)
        }

        fun resolve(type: Class<*>, hasDynamicLocale: Boolean = false): DobbyModelPicker {
            val resolved = type.declaredConstructors.mapNotNull { ctor ->
                val types = ctor.parameterTypes
                if (types.size !in 10..11 || types[0].isInterface || !types[1].isInterface) {
                    return@mapNotNull null
                }
                val localeProvider = types[0]
                val flagType = types[1]
                val hasZeroArgGetter = flagType.methods.any { method ->
                    method.parameterCount == 0 && method.returnType == Any::class.java
                }
                if (!hasZeroArgGetter) return@mapNotNull null

                when {
                    types.drop(1).all { it == flagType } -> ctor to null
                    !types[2].isInterface && !Modifier.isAbstract(types[2].modifiers) &&
                        types.drop(3).all { it == flagType } -> {
                        val helperCtor = resolveAgenticHelperConstructor(types[2], flagType, localeProvider)
                            ?: return@mapNotNull null
                        ctor to helperCtor
                    }
                    else -> null
                }
            }.singleOrNull() ?: error("Unsupported Dobby model picker constructor in ${type.name}")

            val (constructor, agenticHelperConstructor) = resolved
            val regionStart = constructor.parameterCount - 7 - if (hasDynamicLocale) 1 else 0
            val validRegionStart = if (agenticHelperConstructor != null) {
                regionStart == 3
            } else {
                regionStart in 3..4
            }
            check(validRegionStart) {
                "Unsupported Dobby model picker layout in ${type.name} " +
                    "(params=${constructor.parameterCount}, dynamicLocale=$hasDynamicLocale)"
            }
            return DobbyModelPicker(constructor, hasDynamicLocale, agenticHelperConstructor)
        }

        private fun resolveAgenticHelperConstructor(
            helperType: Class<*>,
            flagType: Class<*>,
            localeProvider: Class<*>
        ): Constructor<*>? {
            return helperType.declaredConstructors.singleOrNull { ctor ->
                val params = ctor.parameterTypes
                params.all { it == flagType || it == localeProvider } &&
                    params.any { it == flagType } &&
                    params.any { it == localeProvider }
            }?.apply { isAccessible = true }
        }
    }

}
