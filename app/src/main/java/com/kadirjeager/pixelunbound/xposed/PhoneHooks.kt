package com.kadirjeager.pixelunbound.xposed

import android.app.Application
import android.content.res.Resources
import android.telephony.TelephonyManager
import com.kadirjeager.pixelunbound.BuildConfig
import com.kadirjeager.pixelunbound.callscreen.CallScreenModelFiles
import com.kadirjeager.pixelunbound.directmycall.DirectMyCallFlags
import com.kadirjeager.pixelunbound.directmycall.MenuParser
import com.kadirjeager.pixelunbound.model.phone.FlagValueHolders
import com.kadirjeager.pixelunbound.model.phone.NumberAllowlist
import com.kadirjeager.pixelunbound.model.phone.PhoneFlag
import com.kadirjeager.pixelunbound.model.phone.PhoneSettings
import com.kadirjeager.pixelunbound.providers.PhoneSettingsProvider
import com.kadirjeager.pixelunbound.repositories.SettingsRepository.CallScreenMode
import com.kadirjeager.pixelunbound.repositories.SettingsRepository.SharpieCountryMode
import com.kadirjeager.pixelunbound.utils.DebugLogging
import com.kadirjeager.pixelunbound.utils.DialerFlagStoreCache
import com.kadirjeager.pixelunbound.utils.DialerFlagStoreDescriptors
import com.kadirjeager.pixelunbound.utils.DexKitSession
import com.kadirjeager.pixelunbound.utils.extensions.reflectParseProto
import com.kadirjeager.pixelunbound.utils.extensions.serializeProto
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Path B Xposed hook controller for `com.google.android.dialer`.
 *
 * Official PCS remains responsible for gRPC proxying, manifest sync, and base feature enablement.
 * Pixel Unbound hooks `Dialer_Application.onCreate` at `PRIORITY_LOWEST` (after PCS setup), isolates
 * shared `FlagValueHolder` instances at `PRIORITY_LOWEST` (before PCS records them in `after`),
 * and inspects or overlays flag values at `PRIORITY_HIGHEST` (after PCS runs in `after`).
 */
object PhoneHooks : XposedHooks {

    override val tag = "PhoneHooks"

    private const val APPLICATION_CLASS = "com.android.dialer.Dialer_Application"
    private const val XATU_DOWNLOAD_RETRY_DELAY = 60 * 1000L
    /**
     * Exceeds the maximum possible low-confidence ratio (1.0) so Dialer's post-call and AICore
     * summarizers do not discard valid summaries as `low_asr_confidence` when non-English SODA
     * packs omit calibrated word confidences.
     */
    internal const val FERMAT_BYPASS_CONFIDENCE_THRESHOLD = 1.01

    private val XATU_MODEL_URL = Regex("""https://[\x21-\x7e]{5,300}?\.zip""")

    private val SHARPIE_ALLOWLIST_STRINGS = listOf(
        arrayOf("Country %s not allowed.", "No sim country found."),
        arrayOf("Region %s not allowed.", "No SIM region found.")
    )

    private val DOBBY_REGION_FLAGS = setOf(
        PhoneFlag.DOBBY_IS_USER_IN_US,
        PhoneFlag.DOBBY_IS_USER_IN_UK,
        PhoneFlag.DOBBY_IS_USER_IN_JP,
        PhoneFlag.DOBBY_IS_USER_IN_CA,
        PhoneFlag.DOBBY_IS_USER_IN_IE,
        PhoneFlag.DOBBY_IS_USER_IN_AU,
        PhoneFlag.DOBBY_IS_USER_IN_IN
    )

    private val seenFlags = ConcurrentHashMap.newKeySet<String>()
    private val isolatedFlags = ConcurrentHashMap.newKeySet<PhoneFlag>()
    private val isolationFailures = ConcurrentHashMap.newKeySet<PhoneFlag>()
    private val missingFlags = ConcurrentHashMap.newKeySet<PhoneFlag>()
    private val appliedFlags = ConcurrentHashMap.newKeySet<PhoneFlag>()
    private val typeMismatches = ConcurrentHashMap.newKeySet<PhoneFlag>()
    private val unassociatedReads = ConcurrentHashMap.newKeySet<String>()

    private val pcsFlagValues = ConcurrentHashMap<PhoneFlag, Any?>()
    private val dobbyDuplexFilesCache = AtomicReference<ByteArray?>(null)
    private val dobbyDuplexProtoClass = AtomicReference<Class<*>?>(null)
    private val xatuZipFileName = AtomicReference<String?>(null)
    private val lastXatuDownloadAttempt = AtomicLong(0)

    @Volatile
    private var xatuLanguageTag: String? = null

    @Volatile
    private var fermatBypassLowConfidence: Boolean = false

    @Volatile
    private var phoneCountry: String? = null

    @Volatile
    private var dialerApplication: Application? = null

    override fun hook(loadPackageParam: LoadPackageParam) {
        DebugLogging.beginPhoneProcess()
        XposedHelpers.findAndHookMethod(
            APPLICATION_CLASS,
            loadPackageParam.classLoader,
            "onCreate",
            object : XC_MethodHook(PRIORITY_LOWEST) {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val application = param.thisObject as? Application ?: return
                    try {
                        loadPackageParam.onBeforeApplicationOnCreate(application)
                    } catch (error: Throwable) {
                        log("Phone hooks initialization failed: $error")
                    }
                }
            }
        )
    }

    private fun LoadPackageParam.onBeforeApplicationOnCreate(application: Application) {
        dialerApplication = application
        DirectBootRecovery.scheduleIfLocked(application)
        val settings = PhoneSettingsProvider.getSettings(application) ?: run {
            log("Unable to get phone settings")
            return
        }
        DebugLogging.configurePhone(settings.debugLogging)
        if (settings.stringsPhoneLanguage) {
            PhoneStringsHooks.install(application)
        }
        log(
            "Phone settings: mode=${settings.effectiveCallScreenMode}, " +
                "dobbyLang=${settings.dobbyPhoneLanguage}, " +
                "sharpie=${settings.sharpieCountryMode}/${settings.sharpieCountry}, " +
                "sharpieLang=${settings.sharpiePhoneLanguage}, " +
                "atlasLang=${settings.atlasPhoneLanguage}, atlasAll=${settings.atlasEveryNumber}, " +
                "beeslyLang=${settings.beeslyPhoneLanguage}, " +
                "xatuMetered=${settings.xatuAllowMetered}, xatuLang=${settings.xatuPhoneLanguage}, " +
                "xatuAll=${settings.xatuEveryNumber}, stringsLang=${settings.stringsPhoneLanguage}, " +
                "fermatFix=${settings.fermatModeFix}, fermatLang=${settings.fermatPhoneLanguage}, " +
                "disclaimerFallback=${settings.disclaimerCountryFallback}, " +
                "beep=${settings.callRecordingBeep}, extraGates=${settings.extraFeatureGates}, " +
                "debug=${settings.debugLogging}"
        )

        val locales = application.resources.configuration.locales
        val phoneLocale = if (!locales.isEmpty) locales.get(0) else Locale.getDefault()
        xatuLanguageTag = phoneLocale.toLanguageTag().takeIf {
            settings.xatuPhoneLanguage && MenuParser.forLocale(phoneLocale) != null
        }
        fermatBypassLowConfidence = settings.fermatPhoneLanguage &&
            phoneLocale.language.isNotEmpty() &&
            !phoneLocale.language.equals("en", ignoreCase = true)
        phoneCountry = readPhoneCountry(application)

        val fingerprint = DialerFlagStoreCache.fingerprint(appInfo.sourceDir, BuildConfig.VERSION_CODE)
        val cachedDescriptors = hookFlagDataStoreFromCache(application, settings, fingerprint)
        val preOpenedDexKit: DexKitBridge?
        val baseDescriptors: DialerFlagStoreDescriptors?
        if (cachedDescriptors != null) {
            preOpenedDexKit = null
            baseDescriptors = cachedDescriptors
        } else {
            val bridge = DexKitSession.open(appInfo.sourceDir)
            try {
                baseDescriptors = hookFlagDataStore(bridge, settings, application, fingerprint)
                preOpenedDexKit = bridge
            } catch (error: Throwable) {
                runCatching { bridge.close() }
                throw error
            }
        }

        // Restore critical Call Notes, Call Screen & Audio Emoji hooks synchronously from cache
        // so cold-started calls never race with the background DexKit scan.
        val callNotesRestored = restoreCallNotesFromCache(cachedDescriptors, settings)
        val dobbyModelRestored = restoreDobbyModelFromCache(cachedDescriptors, settings)
        val sonicRestored = restoreSonicFromCache(cachedDescriptors, settings)

        // Install remaining Call Assist hooks asynchronously so Google Phone's UI thread
        // is never blocked by multi-DEX scanning during cold start.
        Thread({
            try {
                val bridge = preOpenedDexKit ?: DexKitSession.open(appInfo.sourceDir)
                bridge.use { dexKit ->
                    installSecondaryHooks(
                        dexKit = dexKit,
                        settings = settings,
                        application = application,
                        phoneLocale = phoneLocale,
                        fingerprint = fingerprint,
                        baseDescriptors = baseDescriptors,
                        callNotesRestored = callNotesRestored,
                        dobbyModelRestored = dobbyModelRestored,
                        sonicRestored = sonicRestored
                    )
                }
            } catch (error: Throwable) {
                log("Async Phone hooks initialization failed: $error")
            }
        }, "PixelUnbound-DialerHooks").apply {
            isDaemon = true
            start()
        }
    }

    private fun LoadPackageParam.restoreCallNotesFromCache(
        cached: DialerFlagStoreDescriptors?,
        settings: PhoneSettings
    ): Boolean {
        if (!settings.fermatModeFix) return true
        val className = cached?.fermatResolverClass ?: return false
        val methodName = cached.fermatModeMethod ?: return false
        return try {
            val type = Class.forName(className, false, classLoader)
            val selector = type.getDeclaredMethod(methodName)
            CallNotesHooks.installResolved(selector)
            true
        } catch (error: Throwable) {
            log("Call Notes cache restore failed: $error")
            false
        }
    }

    private fun LoadPackageParam.restoreDobbyModelFromCache(
        cached: DialerFlagStoreDescriptors?,
        settings: PhoneSettings
    ): Boolean {
        if (settings.effectiveCallScreenMode == CallScreenMode.DIALER_DEFAULT && !settings.dobbyPhoneLanguage) {
            return false
        }
        val className = cached?.dobbyPickerClass ?: return false
        return try {
            val type = Class.forName(className, false, classLoader)
            val picker = DobbyModelPicker.resolve(type, cached.dobbyPickerHasDynamicLocale)
            hookDobbyModel(picker, settings)
            true
        } catch (error: Throwable) {
            log("Dobby model picker cache restore failed: $error")
            false
        }
    }

    private fun LoadPackageParam.restoreSonicFromCache(
        cached: DialerFlagStoreDescriptors?,
        settings: PhoneSettings
    ): Boolean {
        if (!SonicPreconditionsHooks.isNeeded(settings)) return true
        val callableClass = cached?.sonicCallableClass ?: return false
        val callMethod = cached.sonicCallMethod ?: return false
        if (settings.xatuEveryNumber && cached.sonicXatuField == null) return false
        if (settings.atlasEveryNumber && cached.sonicAtlasField == null) return false
        return try {
            val target = SonicPreconditionsHooks.resolveFromNames(
                classLoader = classLoader,
                callableClassName = callableClass,
                callMethodName = callMethod,
                xatuFieldName = cached.sonicXatuField,
                atlasFieldName = cached.sonicAtlasField
            )
            SonicPreconditionsHooks.installResolved(target, settings)
            true
        } catch (error: Throwable) {
            log("Sonic preconditions cache restore failed: $error")
            false
        }
    }

    private fun LoadPackageParam.installSecondaryHooks(
        dexKit: DexKitBridge,
        settings: PhoneSettings,
        application: Application,
        phoneLocale: Locale,
        fingerprint: String,
        baseDescriptors: DialerFlagStoreDescriptors?,
        callNotesRestored: Boolean,
        dobbyModelRestored: Boolean,
        sonicRestored: Boolean
    ) {
        val fermatSelector = if (!callNotesRestored) {
            CallNotesHooks.install(dexKit, classLoader, settings.fermatModeFix)
        } else {
            null
        }
        if (settings.fermatPhoneLanguage) {
            SodaLocaleHooks.register(
                dexKit,
                classLoader,
                application,
                phoneLocale,
                SodaLocaleHooks.Use("Call Notes") { phoneLocale.toLanguageTag() }
            )
            CallActionsLanguageHooks.install(dexKit, classLoader, application)
        }
        if (settings.disclaimerCountryFallback) {
            DisclaimerCountryHooks.install(dexKit, classLoader)
        }
        hookSharpieCountry(dexKit, settings)
        hookSharpieLocale(dexKit, settings, application)
        hookCallScreen(dexKit, settings)
        val dobbyPicker = if (!dobbyModelRestored) {
            hookDobbyModel(dexKit, settings)
        } else {
            null
        }
        val sonicTarget = if (!sonicRestored) {
            SonicPreconditionsHooks.install(dexKit, classLoader, settings)
        } else {
            null
        }
        if (baseDescriptors != null && (fermatSelector != null || dobbyPicker != null || sonicTarget != null)) {
            val updated = baseDescriptors.copy(
                fermatResolverClass = fermatSelector?.declaringClass?.name ?: baseDescriptors.fermatResolverClass,
                fermatModeMethod = fermatSelector?.name ?: baseDescriptors.fermatModeMethod,
                dobbyPickerClass = dobbyPicker?.constructor?.declaringClass?.name ?: baseDescriptors.dobbyPickerClass,
                dobbyPickerHasDynamicLocale = dobbyPicker?.hasDynamicLocale ?: baseDescriptors.dobbyPickerHasDynamicLocale,
                sonicCallableClass = sonicTarget?.callMethod?.declaringClass?.name ?: baseDescriptors.sonicCallableClass,
                sonicCallMethod = sonicTarget?.callMethod?.name ?: baseDescriptors.sonicCallMethod,
                sonicXatuField = sonicTarget?.xatuField?.name ?: baseDescriptors.sonicXatuField,
                sonicAtlasField = sonicTarget?.atlasField?.name ?: baseDescriptors.sonicAtlasField
            )
            if (updated != baseDescriptors) {
                DialerFlagStoreCache.write(application.cacheDir, fingerprint, updated)
            }
        }
        DobbyMddHooks.install(dexKit, classLoader)
        if (settings.dobbyPhoneLanguage) {
            CallScreenLanguageHooks.install(dexKit, classLoader, application)
        }
        if (settings.beeslyPhoneLanguage) {
            TakeAMessageLanguageHooks.install(dexKit, classLoader, application)
        }
        if (settings.atlasPhoneLanguage) {
            SodaLocaleHooks.register(
                dexKit,
                classLoader,
                application,
                phoneLocale,
                SodaLocaleHooks.Use("Hold for Me") { phoneLocale.toLanguageTag() }
            )
            HoldForMeVoiceHooks.install(dexKit, classLoader, application)
        }
        hookDobbySettings(dexKit, settings)
        hookXatuModelDownload(dexKit)
        hookXatuMddConnectivity(dexKit, settings)
        xatuLanguageTag?.let { tag ->
            SodaLocaleHooks.register(
                dexKit,
                classLoader,
                application,
                phoneLocale,
                SodaLocaleHooks.Use("Direct My Call") { tag }
            )
            DirectMyCallMenuHooks.install(dexKit, classLoader, phoneLocale)
        }
    }

    private fun LoadPackageParam.hookFlagDataStoreFromCache(
        application: Application,
        settings: PhoneSettings,
        fingerprint: String
    ): DialerFlagStoreDescriptors? {
        val cached = DialerFlagStoreCache.read(application.cacheDir, fingerprint) ?: return null
        return try {
            val holderClass = Class.forName(cached.flagValueHolderClass, false, classLoader)
            val protoMethod = holderClass.declaredMethods.firstOrNull { method ->
                method.name == cached.protoMethodName &&
                    method.parameterTypes.map { it.name } == cached.protoMethodParamTypes
            } ?: return null
            val dataStores = cached.flagDataStoreClasses.map { Class.forName(it, false, classLoader) }
            if (dataStores.isEmpty()) return null
            val holders = FlagValueHolders<PhoneFlag>(holderClass)
            hookFlagValueHolder(holderClass, protoMethod, settings, holders)
            dataStores.forEach { hookFlagCreator(it, holderClass, holders) }
            log("FlagDataStore hooks restored from cache (${dataStores.size} store(s))")
            cached
        } catch (error: Throwable) {
            log("FlagDataStore cache miss/fallback: $error")
            null
        }
    }

    private fun LoadPackageParam.hookFlagDataStore(
        dexKit: DexKitBridge,
        settings: PhoneSettings,
        application: Application,
        fingerprint: String
    ): DialerFlagStoreDescriptors? {
        val flagValueHolder = dexKit.findClass {
            matcher {
                usingStrings("null cannot be cast to non-null type T of com.google.apps.tiktok.experiments.FlagValueHolder.getProtoValue")
            }
        }.singleOrNull()
        val flagValueHolderClass = flagValueHolder?.getInstance(classLoader) ?: run {
            log("Unable to find FlagValueHolder")
            return null
        }
        val flagValueHolderProtoMethod = flagValueHolder.findMethod {
            matcher {
                usingStrings("null cannot be cast to non-null type T of com.google.apps.tiktok.experiments.FlagValueHolder.getProtoValue")
            }
        }.singleOrNull()?.getMethodInstance(classLoader) ?: run {
            log("Unable to find FlagValueHolder proto method")
            return null
        }
        val flagDataStores = dexKit.findMethod {
            matcher {
                usingStrings("mendelPackage", "Unknown package ")
            }
        }.mapNotNull { method ->
            try {
                method.declaredClass?.getInstance(classLoader)
            } catch (_: Throwable) {
                null
            }
        }.distinct()
        if (flagDataStores.isEmpty()) {
            log("Unable to find Flag DataStore")
            return null
        }
        val holders = try {
            FlagValueHolders<PhoneFlag>(flagValueHolderClass)
        } catch (e: Exception) {
            log("Unable to isolate flag value holders: $e")
            return null
        }
        hookFlagValueHolder(flagValueHolderClass, flagValueHolderProtoMethod, settings, holders)
        flagDataStores.forEach { hookFlagCreator(it, flagValueHolderClass, holders) }
        val descriptors = DialerFlagStoreDescriptors(
            flagValueHolderClass = flagValueHolderClass.name,
            protoMethodName = flagValueHolderProtoMethod.name,
            protoMethodParamTypes = flagValueHolderProtoMethod.parameterTypes.map { it.name },
            flagDataStoreClasses = flagDataStores.map { it.name }
        )
        DialerFlagStoreCache.write(application.cacheDir, fingerprint, descriptors)
        return descriptors
    }

    private fun hookFlagCreator(
        creator: Class<*>,
        flagValueHolder: Class<*>,
        holders: FlagValueHolders<PhoneFlag>
    ) {
        val creatorMethods = creator.declaredMethods.filter {
            it.returnType == flagValueHolder
        }
        if (creatorMethods.isEmpty()) {
            log("Unable to find creator method for flags in ${creator.name}")
            return
        }
        creatorMethods.forEach { creatorMethod ->
            log(
                "Creator ${creator.name} method: ${creatorMethod.declaringClass.name}." +
                    "${creatorMethod.name}(${creatorMethod.parameterTypes.joinToString(", ") { it.name }})"
            )
            // Xposed runs afterHookedMethod from LOWEST -> DEFAULT -> HIGHEST.
            // Isolating at PRIORITY_LOWEST ensures official PCS (PRIORITY_DEFAULT) sees and registers
            // the isolated clone rather than Dialer's shared default holder.
            XposedBridge.hookMethod(creatorMethod, object : XC_MethodHook(PRIORITY_LOWEST) {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.hasThrowable()) return
                    val flagPackage = param.args.getOrNull(0) as? String ?: return
                    val flagName = param.args.getOrNull(1) as? String ?: return
                    if (DebugLogging.isEnabled() && seenFlags.add("$flagPackage/$flagName")) {
                        log("Flag lookup: $flagPackage -> $flagName")
                    }
                    val flag = PhoneFlag.getOrNull(flagPackage, flagName) ?: return
                    val original = param.result ?: return
                    try {
                        param.result = holders.isolate(flag, original)
                        if (isolatedFlags.add(flag)) {
                            log(
                                "Isolated ${flag.name} ($flagPackage/$flagName, pcsManaged=${flag.isPcsManaged}), " +
                                    "original holder=${System.identityHashCode(original)}"
                            )
                        }
                    } catch (e: Exception) {
                        if (isolationFailures.add(flag)) {
                            log("Unable to isolate ${flag.name}: $e")
                        }
                    }
                }
            })
        }
    }

    private fun hookFlagValueHolder(
        flagValueHolder: Class<*>,
        protoMethod: Method,
        settings: PhoneSettings,
        holders: FlagValueHolders<PhoneFlag>
    ) {
        val hookMethod: (Method) -> Unit = { method: Method ->
            // PRIORITY_HIGHEST afterHookedMethod runs AFTER official PCS (PRIORITY_DEFAULT), so PCS's
            // resolved values (such as XATU_MODELS and DOBBY_DUPLEX_FILES) are present on param.result.
            XposedBridge.hookMethod(method, object : XC_MethodHook(PRIORITY_HIGHEST) {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val flag = holders.flagFor(param.thisObject) ?: run {
                        if (DebugLogging.isEnabled()) {
                            logUnassociatedRead(param.thisObject, method)
                        }
                        return
                    }
                    capturePcsState(flag, param.result)
                    val override = try {
                        flag.getValueOrNull(param.result, settings)
                    } catch (e: Throwable) {
                        if (missingFlags.add(flag)) {
                            log("Failed to build override value for ${flag.name}: $e")
                        }
                        null
                    }
                    if (override == null) {
                        if (!flag.isPcsManaged && flag.expectsOverride(settings) && missingFlags.add(flag)) {
                            log("No override value for ${flag.name}")
                        }
                        return
                    }
                    if (!method.returnType.accepts(override)) {
                        if (typeMismatches.add(flag)) {
                            log("Cannot apply ${flag.name} to ${method.name}(): ${method.returnType.name}")
                        }
                        return
                    }
                    param.result = override
                    if (appliedFlags.add(flag)) {
                        log(
                            "Applied override value for ${flag.name} via ${method.name}(), " +
                                "value: ${override.describeValue()}"
                        )
                    }
                }
            })
        }
        (flagValueHolder.declaredMethods.filter {
            it.parameterCount == 0 &&
                !Modifier.isStatic(it.modifiers) &&
                it.returnType != Void.TYPE &&
                it.name != "toString"
        } + protoMethod).distinct().forEach(hookMethod)
    }

    private fun capturePcsState(flag: PhoneFlag, value: Any?) {
        if (!flag.isPcsManaged) return
        if (value != null) {
            pcsFlagValues[flag] = value
        }
        when (flag) {
            PhoneFlag.DOBBY_DUPLEX_FILES -> if (value != null) {
                dobbyDuplexProtoClass.compareAndSet(null, value.javaClass)
                value.serializeProto()?.takeIf { it.isNotEmpty() }?.let { dobbyDuplexFilesCache.set(it) }
            }
            PhoneFlag.XATU_MODELS -> if (value != null) {
                value.serializeProto()?.takeIf { it.isNotEmpty() }?.let { bytes ->
                    XATU_MODEL_URL.find(bytes.toString(Charsets.ISO_8859_1))
                        ?.value
                        ?.substringAfterLast('/')
                        ?.let { xatuZipFileName.set(it) }
                }
            }
            else -> Unit
        }
    }

    private fun Any.describeValue(): String = toString().take(200)

    private fun logUnassociatedRead(holder: Any, method: Method) {
        val key = "${holder.javaClass.name}.${method.name}()"
        if (unassociatedReads.add(key)) {
            val caller = try {
                getCallingInformation()?.let { "${it.first}.${it.second}" }
            } catch (_: Throwable) {
                null
            }
            log("Unassociated read from $key, caller $caller")
        }
    }

    private fun Class<*>.accepts(value: Any): Boolean {
        if (isInstance(value)) return true
        return when (this) {
            java.lang.Boolean.TYPE -> value is Boolean
            java.lang.Long.TYPE -> value is Long
            java.lang.Integer.TYPE -> value is Int
            java.lang.Double.TYPE -> value is Double
            java.lang.Float.TYPE -> value is Float
            java.lang.Short.TYPE -> value is Short
            java.lang.Byte.TYPE -> value is Byte
            java.lang.Character.TYPE -> value is Char
            else -> false
        }
    }

    private fun LoadPackageParam.hookSharpieCountry(dexKit: DexKitBridge, settings: PhoneSettings) {
        val mode = settings.sharpieCountryMode
        if (mode == SharpieCountryMode.DIALER_DEFAULT) {
            log("Leaving Dialer's Scam Detection country check alone")
            return
        }
        val allowlist = SHARPIE_ALLOWLIST_STRINGS.firstNotNullOfOrNull { strings ->
            dexKit.findClass {
                matcher { usingStrings(*strings) }
            }.singleOrNull()
        }?.getInstance(classLoader) ?: run {
            log("Unable to find SharpieCountryAllowlist")
            return
        }
        val isSimCountryAllowed = allowlist.declaredMethods.firstOrNull {
            it.parameterCount == 2 && it.returnType == java.lang.Boolean.TYPE &&
                (it.parameterTypes[0] == String::class.java || it.parameterTypes[0].isEnum)
        } ?: run {
            log("Unable to find SharpieCountryAllowlist method")
            return
        }
        XposedBridge.hookMethod(isSimCountryAllowed, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (pcsFlagValues[PhoneFlag.SHARPIE_ENABLED] == false) return
                val country = when (val arg = param.args[0]) {
                    is String -> arg
                    is Enum<*> -> arg.name
                    else -> return
                }
                val allowed = settings.getSharpieCountryOverride(country) ?: return
                if (param.result != allowed) {
                    log("Scam Detection country override for $country: allowed=$allowed")
                    param.result = allowed
                }
            }
        })
        log("Overriding the Scam Detection country check in ${allowlist.name} ($mode)")
    }

    private fun LoadPackageParam.hookSharpieLocale(
        dexKit: DexKitBridge,
        settings: PhoneSettings,
        application: Application
    ) {
        if (!settings.sharpiePhoneLanguage) return
        val locales = Resources.getSystem().configuration.locales
        val phoneLocale = (if (!locales.isEmpty) locales.get(0) else null) ?: return
        val provider = dexKit.findClass {
            matcher { usingStrings("using system locale %s for Sharpie") }
        }.singleOrNull()?.getInstance(classLoader) ?: run {
            log("Unable to find SharpieLocaleProvider")
            return
        }
        val methods = provider.declaredMethods.filter {
            !Modifier.isStatic(it.modifiers) && it.parameterCount == 1 && it.returnType == Any::class.java
        }
        if (methods.isEmpty()) {
            log("Unable to find SharpieLocaleProvider method")
            return
        }
        val speechSupport = OnDeviceSpeechSupport(tag, phoneLocale).apply { start(application) }
        val hook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (pcsFlagValues[PhoneFlag.SHARPIE_ENABLED] == false) return
                val selected = param.result as? Locale ?: return
                if (selected == phoneLocale || !speechSupport.isSupported) return
                log("Scam Detection listening in $phoneLocale instead of $selected")
                param.result = phoneLocale
            }
        }
        methods.forEach { XposedBridge.hookMethod(it, hook) }
        log("Overriding the Scam Detection locale in ${provider.name} (${methods.size} methods)")
    }

    private fun LoadPackageParam.hookCallScreen(dexKit: DexKitBridge, settings: PhoneSettings) {
        val mode = settings.effectiveCallScreenMode
        if (mode != CallScreenMode.DUPLEX) {
            log("Leaving legacy Duplex Call Screen entry disabled for $mode mode")
            return
        }
        val callScreenEnabledFn = dexKit.findClass {
            matcher { usingStrings("feature disabled by tidepods call screen flag") }
        }.singleOrNull()?.getInstance(classLoader) ?: run {
            log("Unable to find CallScreenEnabledFn")
            return
        }
        val isEnabledMethod = callScreenEnabledFn.declaredMethods.firstOrNull {
            it.parameterCount == 0 && it.returnType == java.lang.Boolean.TYPE
        } ?: run {
            log("Unable to find CallScreenEnabledFn method")
            return
        }
        log("Enabling Call Screen via ${callScreenEnabledFn.name}.${isEnabledMethod.name}()")
        XposedBridge.hookMethod(isEnabledMethod, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (pcsFlagValues[PhoneFlag.DOBBY_ENABLED] == false) return
                param.result = true
            }
        })
    }

    private fun LoadPackageParam.hookDobbyModel(
        dexKit: DexKitBridge,
        settings: PhoneSettings
    ): DobbyModelPicker? {
        val mode = settings.effectiveCallScreenMode
        if (mode == CallScreenMode.DIALER_DEFAULT && !settings.dobbyPhoneLanguage) {
            log("Leaving Dialer's Call Screen model choice alone ($mode mode)")
            return null
        }
        val picker = try {
            DobbyModelPicker.find(dexKit, classLoader)
        } catch (error: Exception) {
            log("Unable to resolve Dobby model picker: $error")
            return null
        }
        hookDobbyModel(picker, settings)
        return picker
    }

    private fun LoadPackageParam.hookDobbyModel(picker: DobbyModelPicker, settings: PhoneSettings) {
        val mode = settings.effectiveCallScreenMode
        val constructor = picker.constructor
        val flagType = picker.flagType
        val disabled = flagType.constantProvider(false)
        val enabled = flagType.constantProvider(true)
        val agentic = flagType.constantProvider(mode == CallScreenMode.FORCE_AGENTIC)
        XposedBridge.hookMethod(constructor, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (settings.dobbyPhoneLanguage) {
                    picker.overrideProviders(param.args, agentic, 0, enabled, disabled)
                } else {
                    picker.overrideAgentic(param.args, agentic)
                }
            }
        })
        log(
            "Forcing the ${if (mode == CallScreenMode.FORCE_AGENTIC) "agentic" else "non-agentic"} " +
                "Call Screen model (phoneLang=${settings.dobbyPhoneLanguage}, " +
                "dynamicLocale=${picker.hasDynamicLocale}) in " +
                "${constructor.declaringClass.name} (${constructor.parameterCount} dependencies)"
        )
    }

    private fun LoadPackageParam.hookDobbySettings(dexKit: DexKitBridge, settings: PhoneSettings) {
        if (settings.effectiveCallScreenMode != CallScreenMode.DUPLEX) {
            log("Leaving Dialer's GACS banner flags alone (agentic/default mode active)")
            return
        }
        val dataSource = dexKit.findClass {
            matcher {
                usingStrings(
                    "enableLlmSmartReplyConsentFlow",
                    "enableUnconditionalResourcesBanner",
                    "enableDobbyGemini"
                )
            }
        }.singleOrNull()?.getInstance(classLoader) ?: run {
            log("Unable to find Dobby settings data source")
            return
        }
        val constructor = dataSource.declaredConstructors.firstOrNull {
            it.parameterCount in 20..22 && it.parameterTypes.drop(14).distinct().size == 1
        } ?: run {
            log("Unable to find Dobby settings data source constructor")
            return
        }
        val flagType = constructor.parameterTypes[15]
        if (!flagType.isInterface) {
            log("Unexpected Dobby settings data source signature in ${dataSource.name}")
            return
        }
        val disabled = flagType.constantProvider(false)
        XposedBridge.hookMethod(constructor, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                log("Applying GACS banner overrides to ${dataSource.name}")
                param.args[15] = disabled
                param.args[constructor.parameterCount - 1] = disabled
                if (constructor.parameterCount > 20) {
                    param.args[constructor.parameterCount - 2] = disabled
                }
            }
        })
        log("Disabling the GACS resources banner in ${dataSource.name}")
    }

    private fun Class<*>.constantProvider(value: Any): Any {
        return Proxy.newProxyInstance(classLoader, arrayOf(this)) { proxy, method, args ->
            when {
                method.name == "equals" && method.parameterTypes.contentEquals(
                    arrayOf(Any::class.java)
                ) -> args?.firstOrNull() === proxy
                method.name == "hashCode" && method.parameterCount == 0 ->
                    System.identityHashCode(proxy)
                method.name == "toString" && method.parameterCount == 0 ->
                    "PixelUnbound constant provider ($value)"
                method.parameterCount == 0 && method.returnType.accepts(value) -> value
                else -> throw UnsupportedOperationException("Unsupported provider method: $method")
            }
        }
    }

    private fun LoadPackageParam.hookXatuModelDownload(dexKit: DexKitBridge) {
        val dataSource = dexKit.findClass {
            matcher { usingStrings("XatuSettingsKey") }
        }.singleOrNull()?.getInstance(classLoader) ?: run {
            log("Unable to find XatuSettingsDataSource")
            return
        }
        val downloaderCandidates = dexKit.findClass {
            matcher { usingStrings("com/android/dialer/xatu/impl/pipeline/XatuPipelineModelDownloader") }
        }.mapNotNull {
            try {
                it.getInstance(classLoader)
            } catch (_: Throwable) {
                null
            }
        }
        val downloaderField = dataSource.declaredFields.firstOrNull { field ->
            downloaderCandidates.any { it == field.type }
        } ?: run {
            log("Unable to find the Xatu model downloader in ${dataSource.name}")
            return
        }
        val downloader = downloaderField.type
        val downloadMethod = downloader.declaredMethods.singleOrNull {
            it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) &&
                !it.isBridge && !it.isSynthetic &&
                Future::class.java.isAssignableFrom(it.returnType)
        } ?: run {
            log("Unable to uniquely identify the Xatu model download trigger in ${downloader.name}")
            return
        }
        val loadMethod = dataSource.declaredMethods.singleOrNull {
            it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) &&
                !it.isBridge && !it.isSynthetic &&
                it.returnType == downloadMethod.returnType
        }
        val trigger = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (pcsFlagValues[PhoneFlag.XATU_ENABLED] == false) return
                val now = System.currentTimeMillis()
                val last = lastXatuDownloadAttempt.get()
                if (now - last < XATU_DOWNLOAD_RETRY_DELAY) return
                if (!lastXatuDownloadAttempt.compareAndSet(last, now)) return
                try {
                    val downloaderInstance = downloaderField.apply {
                        isAccessible = true
                    }.get(param.thisObject) ?: return
                    downloadMethod.isAccessible = true
                    log("Triggering the Direct My Call model download")
                    downloadMethod.invoke(downloaderInstance)
                } catch (e: Throwable) {
                    log("Failed to trigger the Direct My Call model download: $e")
                }
            }
        }
        dataSource.declaredConstructors.forEach { XposedBridge.hookMethod(it, trigger) }
        loadMethod?.let { XposedBridge.hookMethod(it, trigger) }
        log(
            "Triggering the Direct My Call model download from ${dataSource.name}" +
                (loadMethod?.let { ".${it.name}()" } ?: "")
        )
    }

    private fun LoadPackageParam.hookXatuMddConnectivity(
        dexKit: DexKitBridge,
        settings: PhoneSettings
    ) {
        if (!settings.xatuAllowMetered) {
            log("Leaving Dialer's MDD connectivity requirement alone")
            return
        }
        val downloadQueue = dexKit.findClass {
            matcher { usingStrings("requests pending connectivity") }
        }.singleOrNull()?.getInstance(classLoader) ?: run {
            log("Unable to find the MDD download queue")
            return
        }
        val connectivityCheck = downloadQueue.declaredMethods.firstOrNull {
            it.parameterCount == 1 && it.returnType == java.lang.Boolean.TYPE &&
                it.parameterTypes[0].isEnum
        } ?: run {
            log("Unable to find the MDD connectivity check")
            return
        }
        val requirementType = connectivityCheck.parameterTypes[0]
        val request = downloadQueue.declaredMethods.asSequence()
            .filter { it.parameterCount == 1 && !Modifier.isStatic(it.modifiers) }
            .map { it.parameterTypes[0] }
            .distinct()
            .firstOrNull { type ->
                type.declaredMethods.any {
                    it.parameterCount == 0 && it.returnType == requirementType
                }
            } ?: run {
            log("Unable to find the MDD download request")
            return
        }
        val requirementGetter = request.declaredMethods.firstOrNull {
            it.parameterCount == 0 && it.returnType == requirementType
        } ?: run {
            log("Unable to find the MDD request connectivity requirement")
            return
        }
        XposedBridge.hookMethod(requirementGetter, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val modelFileName = xatuZipFileName.get() ?: return
                val requirement = param.result as? Enum<*> ?: return
                if (requirement.name != "WIFI_ONLY") return
                if (!param.thisObject.isRequestFor(modelFileName)) return
                val satisfied = requirementType.enumConstants
                    ?.firstOrNull { (it as? Enum<*>)?.name == "NONE" } ?: return
                log("Allowing the Direct My Call model download on the current network ($modelFileName)")
                param.result = satisfied
            }
        })
        log("Installed dynamic MDD connectivity relaxation for Direct My Call")
    }

    private fun Any?.isRequestFor(fileName: String): Boolean {
        if (this == null) return false
        return javaClass.declaredFields.any { field ->
            if (field.type != String::class.java) return@any false
            try {
                field.isAccessible = true
                (field.get(this) as? String)?.contains(fileName) == true
            } catch (_: Throwable) {
                false
            }
        }
    }

    private fun readPhoneCountry(application: Application): String? {
        return runCatching {
            application.getSystemService(TelephonyManager::class.java)?.let { telephony ->
                telephony.simCountryIso.takeIf { !it.isNullOrBlank() } ?: telephony.networkCountryIso
            }?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT)
        }.getOrNull()
    }

    private fun resolvePhoneCountry(): String? {
        phoneCountry?.let { return it }
        val app = dialerApplication ?: return null
        return readPhoneCountry(app)?.also { phoneCountry = it }
    }

    private fun withEveryNumber(originalValue: Any?): Any? {
        val original = originalValue ?: return null
        val country = resolvePhoneCountry() ?: return null
        return original.serializeProto()
            ?.let { NumberAllowlist.withEveryNumber(it, country) }
            ?.reflectParseProto(original.javaClass)
    }

    private fun PhoneFlag.expectsOverride(settings: PhoneSettings): Boolean = when (this) {
        PhoneFlag.DOBBY_AGENTIC_ENABLED,
        PhoneFlag.DOBBY_GACS_MANUAL_ENABLED,
        PhoneFlag.DOBBY_GACS_MANUAL_PROMPT -> settings.effectiveCallScreenMode != CallScreenMode.DIALER_DEFAULT
        PhoneFlag.DOBBY_GACS_FALLBACK_TO_NGCS,
        PhoneFlag.CALL_SCREEN_I18N_TIDEPODS -> settings.effectiveCallScreenMode == CallScreenMode.FORCE_AGENTIC
        PhoneFlag.XATU_SODA_LOCALE,
        PhoneFlag.XATU_CONFIDENCE_MAPPING,
        PhoneFlag.XATU_SUPPORTED_SPEECH_VERSIONS -> xatuLanguageTag != null
        PhoneFlag.FERMAT_SUMMARY_LOW_CONFIDENCE_THRESHOLD,
        PhoneFlag.FERMAT_LOW_CONFIDENCE_UTTERANCES_THRESHOLD -> fermatBypassLowConfidence
        PhoneFlag.ATLAS_ALLOWLISTED_PREFIXES -> settings.atlasEveryNumber
        PhoneFlag.XATU_ALLOWLISTED_PREFIXES -> settings.xatuEveryNumber
        PhoneFlag.CALL_RECORDING_BEEP_AVAILABLE -> settings.callRecordingBeep
        PhoneFlag.NAUTILUS_BYPASS_DISCLAIMER_AVAILABILITY,
        PhoneFlag.EXPRESSO_UI_ENABLED,
        PhoneFlag.EXPRESSO_CONTROLLER_ENABLED,
        PhoneFlag.PATRICK_CONTACTS_YOUR_INFO -> settings.extraFeatureGates
        PhoneFlag.DOBBY_MODELS -> false
        else -> false
    }

    private fun PhoneFlag.getValueOrNull(originalValue: Any?, settings: PhoneSettings): Any? {
        return when (this) {
            PhoneFlag.DOBBY_MODELS -> {
                if (settings.effectiveCallScreenMode != CallScreenMode.DUPLEX) return null
                val originalBytes = originalValue?.serializeProto()
                val originalEmpty = originalValue == null ||
                    originalBytes == null ||
                    !CallScreenModelFiles.hasFiles(originalBytes)
                if (!originalEmpty) return null
                val cached = dobbyDuplexFilesCache.get()?.takeIf { it.isNotEmpty() } ?: return null
                val targetClass = originalValue?.javaClass ?: dobbyDuplexProtoClass.get() ?: return null
                cached.reflectParseProto(targetClass)
            }
            PhoneFlag.DOBBY_IS_USER_IN_US -> if (settings.dobbyPhoneLanguage) true else null
            PhoneFlag.DOBBY_IS_USER_IN_UK,
            PhoneFlag.DOBBY_IS_USER_IN_JP,
            PhoneFlag.DOBBY_IS_USER_IN_CA,
            PhoneFlag.DOBBY_IS_USER_IN_IE,
            PhoneFlag.DOBBY_IS_USER_IN_AU,
            PhoneFlag.DOBBY_IS_USER_IN_IN -> if (settings.dobbyPhoneLanguage) false else null
            PhoneFlag.DOBBY_AGENTIC_ENABLED,
            PhoneFlag.DOBBY_GACS_MANUAL_ENABLED,
            PhoneFlag.DOBBY_GACS_MANUAL_PROMPT -> when (settings.effectiveCallScreenMode) {
                CallScreenMode.FORCE_AGENTIC -> true
                CallScreenMode.DUPLEX -> false
                CallScreenMode.DIALER_DEFAULT -> null
            }
            PhoneFlag.DOBBY_GACS_FALLBACK_TO_NGCS,
            PhoneFlag.CALL_SCREEN_I18N_TIDEPODS ->
                if (settings.effectiveCallScreenMode == CallScreenMode.FORCE_AGENTIC) true else null
            PhoneFlag.XATU_MODELS -> {
                val tag = xatuLanguageTag ?: return null
                if (pcsFlagValues[PhoneFlag.XATU_ENABLED] == false) return null
                val original = originalValue ?: return null
                val bytes = original.serializeProto()?.takeIf { it.isNotEmpty() } ?: return null
                val enriched = DirectMyCallFlags.groupWithLocale(bytes, tag)
                if (enriched.contentEquals(bytes)) null else enriched.reflectParseProto(original.javaClass)
            }
            PhoneFlag.XATU_SODA_LOCALE ->
                xatuLanguageTag?.takeIf { pcsFlagValues[PhoneFlag.XATU_ENABLED] != false }
            PhoneFlag.XATU_CONFIDENCE_MAPPING ->
                if (xatuLanguageTag != null && pcsFlagValues[PhoneFlag.XATU_ENABLED] != false) false else null
            PhoneFlag.XATU_SUPPORTED_SPEECH_VERSIONS ->
                if (xatuLanguageTag != null && pcsFlagValues[PhoneFlag.XATU_ENABLED] != false) {
                    val original = originalValue ?: return null
                    original.serializeProto()
                        ?.let(DirectMyCallFlags::supportedVersionsWithAny)
                        ?.reflectParseProto(original.javaClass)
                } else null
            PhoneFlag.ATLAS_ALLOWLISTED_PREFIXES ->
                if (settings.atlasEveryNumber) withEveryNumber(originalValue) else null
            PhoneFlag.XATU_ALLOWLISTED_PREFIXES ->
                if (settings.xatuEveryNumber) withEveryNumber(originalValue) else null
            PhoneFlag.FERMAT_SUMMARY_LOW_CONFIDENCE_THRESHOLD,
            PhoneFlag.FERMAT_LOW_CONFIDENCE_UTTERANCES_THRESHOLD ->
                if (fermatBypassLowConfidence && pcsFlagValues[PhoneFlag.FERMAT_ENABLED] != false) {
                    FERMAT_BYPASS_CONFIDENCE_THRESHOLD
                } else {
                    null
                }
            PhoneFlag.CALL_RECORDING_BEEP_AVAILABLE ->
                if (settings.callRecordingBeep) true else null
            PhoneFlag.NAUTILUS_BYPASS_DISCLAIMER_AVAILABILITY,
            PhoneFlag.EXPRESSO_UI_ENABLED,
            PhoneFlag.EXPRESSO_CONTROLLER_ENABLED,
            PhoneFlag.PATRICK_CONTACTS_YOUR_INFO ->
                if (settings.extraFeatureGates) true else null
            else -> null
        }
    }

}
