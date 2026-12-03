package com.kadirjeager.pixelunbound.xposed

import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Constructor

/**
 * Resolves Dialer's Call Screen model picker constructor across versions (10/11 parameters,
 * including Dialer 248+'s trailing `enableDobbyDynamicLocale` flag) and overrides its agentic
 * and optionally region flag providers.
 */
internal class DobbyModelPicker private constructor(
    val constructor: Constructor<*>,
    val hasDynamicLocale: Boolean
) {

    val localeProvider: Class<*> = constructor.parameterTypes[0]
    val flagType: Class<*> = constructor.parameterTypes[2]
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
        // 238: agentic + manual-screening flags (regionStart=4);
        // 242+: removed manual-screening flag (regionStart=3);
        // 248+: appended enableDobbyDynamicLocale at the end (regionStart=3, trailingFlags=1).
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
                        "enableAgenticCallScreen",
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
            val constructor = type.declaredConstructors.singleOrNull {
                val types = it.parameterTypes
                types.size in 10..11 && !types[0].isInterface &&
                    types[1].isInterface && types.drop(1).distinct().size == 1 &&
                    types[1].methods.any { method ->
                        method.parameterCount == 0 && method.returnType == Any::class.java
                    }
            } ?: error("Unsupported Dobby model picker constructor in ${type.name}")
            val regionStart = constructor.parameterCount - 7 - if (hasDynamicLocale) 1 else 0
            check(regionStart in 3..4) {
                "Unsupported Dobby model picker layout in ${type.name} " +
                    "(params=${constructor.parameterCount}, dynamicLocale=$hasDynamicLocale)"
            }
            return DobbyModelPicker(constructor, hasDynamicLocale)
        }
    }

}
