package com.kadirjeager.pixelunbound.utils

import java.io.File
import java.util.Properties

/**
 * Lightweight disk cache for DexKit-resolved `FlagValueHolder` and `FlagDataStore`
 * class/method descriptors in `com.google.android.dialer`.
 *
 * Keyed by APK fingerprint (`sourceDir`, `lastModified`, `length`) and module version code
 * so any Dialer or Pixel Unbound update automatically invalidates the cache.
 */
data class DialerFlagStoreDescriptors(
    val flagValueHolderClass: String,
    val protoMethodName: String,
    val protoMethodParamTypes: List<String>,
    val flagDataStoreClasses: List<String>,
    val fermatResolverClass: String? = null,
    val fermatModeMethod: String? = null,
    val dobbyPickerClass: String? = null,
    val dobbyPickerHasDynamicLocale: Boolean = false,
    val sonicCallableClass: String? = null,
    val sonicCallMethod: String? = null,
    val sonicXatuField: String? = null,
    val sonicAtlasField: String? = null
)

object DialerFlagStoreCache {

    private const val CACHE_FILE_NAME = "pixelunbound_dialer_flagstore_v2.properties"
    private const val KEY_FINGERPRINT = "fingerprint"
    private const val KEY_HOLDER_CLASS = "holder_class"
    private const val KEY_PROTO_METHOD = "proto_method"
    private const val KEY_PROTO_PARAMS = "proto_params"
    private const val KEY_DATA_STORES = "data_stores"
    private const val KEY_FERMAT_RESOLVER = "fermat_resolver"
    private const val KEY_FERMAT_MODE_METHOD = "fermat_mode_method"
    private const val KEY_DOBBY_PICKER = "dobby_picker"
    private const val KEY_DOBBY_PICKER_DYNAMIC_LOCALE = "dobby_picker_dynamic_locale"
    private const val KEY_SONIC_CALLABLE = "sonic_callable"
    private const val KEY_SONIC_CALL_METHOD = "sonic_call_method"
    private const val KEY_SONIC_XATU_FIELD = "sonic_xatu_field"
    private const val KEY_SONIC_ATLAS_FIELD = "sonic_atlas_field"

    fun fingerprint(sourceDir: String, moduleVersionCode: Int): String {
        val apk = File(sourceDir)
        return "$moduleVersionCode|${apk.absolutePath}|${apk.lastModified()}|${apk.length()}"
    }

    fun read(cacheDir: File, expectedFingerprint: String): DialerFlagStoreDescriptors? {
        val file = File(cacheDir, CACHE_FILE_NAME)
        if (!file.isFile) return null
        return runCatching {
            val props = Properties()
            file.inputStream().use { props.load(it) }
            if (props.getProperty(KEY_FINGERPRINT) != expectedFingerprint) return null
            val holderClass = props.getProperty(KEY_HOLDER_CLASS)?.takeIf { it.isNotBlank() } ?: return null
            val protoMethod = props.getProperty(KEY_PROTO_METHOD)?.takeIf { it.isNotBlank() } ?: return null
            val protoParamsRaw = props.getProperty(KEY_PROTO_PARAMS).orEmpty()
            val protoParams = if (protoParamsRaw.isBlank()) emptyList() else protoParamsRaw.split(',')
            val dataStores = props.getProperty(KEY_DATA_STORES)
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            if (dataStores.isEmpty()) return null
            DialerFlagStoreDescriptors(
                flagValueHolderClass = holderClass,
                protoMethodName = protoMethod,
                protoMethodParamTypes = protoParams,
                flagDataStoreClasses = dataStores,
                fermatResolverClass = props.getProperty(KEY_FERMAT_RESOLVER)?.takeIf { it.isNotBlank() },
                fermatModeMethod = props.getProperty(KEY_FERMAT_MODE_METHOD)?.takeIf { it.isNotBlank() },
                dobbyPickerClass = props.getProperty(KEY_DOBBY_PICKER)?.takeIf { it.isNotBlank() },
                dobbyPickerHasDynamicLocale = props.getProperty(KEY_DOBBY_PICKER_DYNAMIC_LOCALE)?.toBoolean() ?: false,
                sonicCallableClass = props.getProperty(KEY_SONIC_CALLABLE)?.takeIf { it.isNotBlank() },
                sonicCallMethod = props.getProperty(KEY_SONIC_CALL_METHOD)?.takeIf { it.isNotBlank() },
                sonicXatuField = props.getProperty(KEY_SONIC_XATU_FIELD)?.takeIf { it.isNotBlank() },
                sonicAtlasField = props.getProperty(KEY_SONIC_ATLAS_FIELD)?.takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    fun write(cacheDir: File, fingerprint: String, descriptors: DialerFlagStoreDescriptors) {
        runCatching {
            cacheDir.mkdirs()
            val props = Properties().apply {
                setProperty(KEY_FINGERPRINT, fingerprint)
                setProperty(KEY_HOLDER_CLASS, descriptors.flagValueHolderClass)
                setProperty(KEY_PROTO_METHOD, descriptors.protoMethodName)
                setProperty(KEY_PROTO_PARAMS, descriptors.protoMethodParamTypes.joinToString(","))
                setProperty(KEY_DATA_STORES, descriptors.flagDataStoreClasses.joinToString(","))
                descriptors.fermatResolverClass?.let { setProperty(KEY_FERMAT_RESOLVER, it) }
                descriptors.fermatModeMethod?.let { setProperty(KEY_FERMAT_MODE_METHOD, it) }
                descriptors.dobbyPickerClass?.let { setProperty(KEY_DOBBY_PICKER, it) }
                setProperty(KEY_DOBBY_PICKER_DYNAMIC_LOCALE, descriptors.dobbyPickerHasDynamicLocale.toString())
                descriptors.sonicCallableClass?.let { setProperty(KEY_SONIC_CALLABLE, it) }
                descriptors.sonicCallMethod?.let { setProperty(KEY_SONIC_CALL_METHOD, it) }
                descriptors.sonicXatuField?.let { setProperty(KEY_SONIC_XATU_FIELD, it) }
                descriptors.sonicAtlasField?.let { setProperty(KEY_SONIC_ATLAS_FIELD, it) }
            }
            val tmp = File(cacheDir, "$CACHE_FILE_NAME.tmp")
            val target = File(cacheDir, CACHE_FILE_NAME)
            tmp.outputStream().use { props.store(it, "PixelUnbound Dialer DexKit cache") }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

}
