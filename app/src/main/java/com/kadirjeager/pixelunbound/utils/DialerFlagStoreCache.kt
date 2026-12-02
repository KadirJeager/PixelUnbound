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
    val flagDataStoreClasses: List<String>
)

object DialerFlagStoreCache {

    private const val CACHE_FILE_NAME = "pixelunbound_dialer_flagstore_v1.properties"
    private const val KEY_FINGERPRINT = "fingerprint"
    private const val KEY_HOLDER_CLASS = "holder_class"
    private const val KEY_PROTO_METHOD = "proto_method"
    private const val KEY_PROTO_PARAMS = "proto_params"
    private const val KEY_DATA_STORES = "data_stores"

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
                flagDataStoreClasses = dataStores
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
