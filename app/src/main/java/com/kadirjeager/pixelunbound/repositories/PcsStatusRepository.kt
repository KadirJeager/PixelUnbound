package com.kadirjeager.pixelunbound.repositories

import android.content.Context
import android.content.pm.PackageManager
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_AGENT
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PCS
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PHONE
import com.kadirjeager.pixelunbound.utils.extensions.SystemProperties_getBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

enum class PcsProxy(val propertyName: String, val targetPackage: String) {
    PHONE("persist.phone.pcs_enabled", PACKAGE_NAME_PHONE),
    TTS("persist.tts.pcs_enabled", "com.google.android.tts"),
    AGENT("persist.agent.pcs_enabled", PACKAGE_NAME_AGENT)
}

enum class PcsPhoneFeature(val prefKey: String) {
    SHARPIE("phone_sharpie_enabled"),
    DOBBY("phone_dobby_enabled"),
    ATLAS("phone_atlas_enabled"),
    BEESLY("phone_beesly_enabled"),
    XATU("phone_xatu_enabled"),
    FERMAT("phone_fermat_enabled"),
    CALL_RECORDING("phone_call_recording_enabled"),
    EXPRESSO("phone_expresso_enabled"),
    NAUTILUS("phone_nautilus_enabled"),
    SONIC("phone_sonic_enabled")
}

data class PcsStatus(
    val installed: Boolean = false,
    val versionName: String? = null,
    val versionCode: Long? = null,
    val rootAvailable: Boolean = false,
    val manifestRepositoryConfigured: Boolean = false,
    val manifestRepositoryUrl: String? = null,
    val phoneProxyEnabled: Boolean = false,
    val ttsProxyEnabled: Boolean = false,
    val agentProxyEnabled: Boolean = false,
    val enabledPhoneFeatures: Set<PcsPhoneFeature> = emptySet(),
    val syncedPhoneManifests: Set<String> = emptySet()
)

interface PcsStatusRepository {
    suspend fun getStatus(): PcsStatus
    suspend fun setPhoneFeatureEnabled(feature: PcsPhoneFeature, enabled: Boolean): Boolean
    suspend fun setProxyEnabled(proxy: PcsProxy, enabled: Boolean): Boolean
}

object PcsPreferencesParser {

    val MANIFEST_KEYS = setOf(
        "phone_dobby_url",
        "phone_dobby_duplex_files",
        "phone_atlas_models",
        "phone_xatu_models",
        "phone_beesly"
    )

    data class ParsedPreferences(
        val enabledPhoneFeatures: Set<PcsPhoneFeature>,
        val syncedPhoneManifests: Set<String>
    )

    fun parse(xmlBytes: ByteArray): ParsedPreferences {
        if (xmlBytes.isEmpty()) {
            return ParsedPreferences(emptySet(), emptySet())
        }
        val factory = DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            isExpandEntityReferences = false
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val enabled = HashSet<PcsPhoneFeature>()
        val synced = HashSet<String>()
        val featureByKey = PcsPhoneFeature.entries.associateBy { it.prefKey }

        val mapElement = doc.documentElement ?: return ParsedPreferences(emptySet(), emptySet())
        val children = mapElement.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            val name = node.getAttribute("name")
            when (node.tagName) {
                "boolean" -> {
                    val value = node.getAttribute("value").equals("true", ignoreCase = true)
                    if (value) {
                        featureByKey[name]?.let { enabled.add(it) }
                    }
                }
                "string" -> {
                    if (name in MANIFEST_KEYS) {
                        val content = node.textContent?.trim().orEmpty()
                        if (content.isNotEmpty()) {
                            synced.add(name)
                        }
                    }
                }
            }
        }
        return ParsedPreferences(enabled, synced)
    }

    /**
     * Returns updated Android SharedPreferences XML bytes with `<boolean name="[key]" value="[value]" />`
     * updated in place or appended while preserving all other entries.
     */
    fun setBoolean(xmlBytes: ByteArray, key: String, value: Boolean): ByteArray {
        val factory = DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            isExpandEntityReferences = false
        }
        val builder = factory.newDocumentBuilder()
        val doc = if (xmlBytes.isEmpty()) {
            builder.newDocument().apply {
                appendChild(createElement("map"))
            }
        } else {
            builder.parse(ByteArrayInputStream(xmlBytes))
        }

        val mapElement = doc.documentElement ?: doc.createElement("map").also { doc.appendChild(it) }
        var updated = false
        val children = mapElement.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            if (node.tagName == "boolean" && node.getAttribute("name") == key) {
                node.setAttribute("value", value.toString())
                updated = true
                break
            }
        }
        if (!updated) {
            val element = doc.createElement("boolean").apply {
                setAttribute("name", key)
                setAttribute("value", value.toString())
            }
            mapElement.appendChild(element)
        }

        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "utf-8")
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.STANDALONE, "yes")
        }
        val output = ByteArrayOutputStream()
        transformer.transform(DOMSource(doc), StreamResult(output))
        return output.toByteArray()
    }

}

class PcsStatusRepositoryImpl(
    private val context: Context,
    private val rootShell: RootShell,
    private val deviceConfigPropertiesRepository: DeviceConfigPropertiesRepository
) : PcsStatusRepository {

    companion object {
        private const val PCS_DEVICE_CONFIG_NAMESPACE = "device_personalization_services"
        private const val PCS_MANIFEST_REPOSITORY_FLAG = "PcsManifest__repository"
        private const val PROP_PHONE_PCS_ENABLED = "persist.phone.pcs_enabled"
        private const val PROP_TTS_PCS_ENABLED = "persist.tts.pcs_enabled"
        private const val PROP_AGENT_PCS_ENABLED = "persist.agent.pcs_enabled"
        private const val PREFS_DIR_DE =
            "/data/user_de/0/$PACKAGE_NAME_PCS/shared_prefs"
        private const val PREFS_FILE_DE =
            "$PREFS_DIR_DE/${PACKAGE_NAME_PCS}_prefs.xml"
        private const val PREFS_FILE_CE =
            "/data/data/$PACKAGE_NAME_PCS/shared_prefs/${PACKAGE_NAME_PCS}_prefs.xml"
        private const val PKG_DATA_DE =
            "/data/user_de/0/$PACKAGE_NAME_PCS"
    }

    override suspend fun getStatus(): PcsStatus = withContext(Dispatchers.IO) {
        val packageInfo = runCatching {
            context.packageManager.getPackageInfo(PACKAGE_NAME_PCS, 0)
        }.getOrNull()

        val rootAvailable = rootShell.isRootAvailable()
        val phoneProxy = SystemProperties_getBoolean(PROP_PHONE_PCS_ENABLED, false)
        val ttsProxy = SystemProperties_getBoolean(PROP_TTS_PCS_ENABLED, false)
        val agentProxy = SystemProperties_getBoolean(PROP_AGENT_PCS_ENABLED, false)

        if (packageInfo == null) {
            return@withContext PcsStatus(
                installed = false,
                rootAvailable = rootAvailable,
                phoneProxyEnabled = phoneProxy,
                ttsProxyEnabled = ttsProxy,
                agentProxyEnabled = agentProxy
            )
        }

        val repoUrl = if (rootAvailable) {
            deviceConfigPropertiesRepository.getConfigValue(
                PCS_DEVICE_CONFIG_NAMESPACE,
                PCS_MANIFEST_REPOSITORY_FLAG
            )
        } else {
            null
        }

        val parsedPrefs = if (rootAvailable) {
            readPcsPreferences()
        } else {
            PcsPreferencesParser.ParsedPreferences(emptySet(), emptySet())
        }

        PcsStatus(
            installed = true,
            versionName = packageInfo.versionName,
            versionCode = packageInfo.longVersionCode,
            rootAvailable = rootAvailable,
            manifestRepositoryConfigured = !repoUrl.isNullOrBlank(),
            manifestRepositoryUrl = repoUrl,
            phoneProxyEnabled = phoneProxy,
            ttsProxyEnabled = ttsProxy,
            agentProxyEnabled = agentProxy,
            enabledPhoneFeatures = parsedPrefs.enabledPhoneFeatures,
            syncedPhoneManifests = parsedPrefs.syncedPhoneManifests
        )
    }

    override suspend fun setProxyEnabled(
        proxy: PcsProxy,
        enabled: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        if (!rootShell.isRootAvailable()) return@withContext false
        deviceConfigPropertiesRepository.setProperty(proxy.propertyName, enabled.toString())
        if (proxy != PcsProxy.PHONE) {
            deviceConfigPropertiesRepository.forceStopPackage(proxy.targetPackage)
        }
        SystemProperties_getBoolean(proxy.propertyName, !enabled) == enabled
    }

    override suspend fun setPhoneFeatureEnabled(
        feature: PcsPhoneFeature,
        enabled: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        if (!rootShell.isRootAvailable()) return@withContext false

        // Force-stop PCS first so its in-memory SharedPreferences cannot overwrite our edit.
        deviceConfigPropertiesRepository.forceStopPackage(PACKAGE_NAME_PCS)

        val targetPath = resolveWritablePrefsPath()
        val targetDir = File(targetPath).parent ?: PREFS_DIR_DE
        val existingBytes = runCatching { rootShell.read(targetPath, context.cacheDir) }
            .getOrDefault(ByteArray(0))
        val updatedBytes = PcsPreferencesParser.setBoolean(existingBytes, feature.prefKey, enabled)

        val tempFile = File(context.cacheDir.apply { mkdirs() }, "pcs_prefs_write.tmp")
        tempFile.writeBytes(updatedBytes)
        try {
            val qTemp = RootShell.q(tempFile.path)
            val qDir = RootShell.q(targetDir)
            val qTarget = RootShell.q(targetPath)
            val qStaging = RootShell.q("$targetPath.tmp")
            val qPkgData = RootShell.q(PKG_DATA_DE)
            val cmd = buildString {
                append("OWNER=$(stat -c '%u:%g' $qPkgData 2>/dev/null || true); ")
                append("mkdir -p $qDir && ")
                append("cp $qTemp $qStaging && ")
                append("if [ -n \"\$OWNER\" ]; then chown \"\$OWNER\" $qDir $qStaging; fi && ")
                append("chmod 771 $qDir && chmod 660 $qStaging && ")
                append("mv $qStaging $qTarget && ")
                append("restorecon $qTarget >/dev/null 2>&1 || true")
            }
            rootShell.run(cmd).isSuccess
        } finally {
            tempFile.delete()
        }
    }

    private fun resolveWritablePrefsPath(): String {
        val deExists = rootShell.run("test -f ${RootShell.q(PREFS_FILE_DE)}").isSuccess
        if (deExists) return PREFS_FILE_DE
        val ceExists = rootShell.run("test -f ${RootShell.q(PREFS_FILE_CE)}").isSuccess
        return if (ceExists) PREFS_FILE_CE else PREFS_FILE_DE
    }

    private fun readPcsPreferences(): PcsPreferencesParser.ParsedPreferences {
        val bytes = runCatching { rootShell.read(PREFS_FILE_DE, context.cacheDir) }.getOrNull()
            ?: runCatching { rootShell.read(PREFS_FILE_CE, context.cacheDir) }.getOrNull()
            ?: return PcsPreferencesParser.ParsedPreferences(emptySet(), emptySet())
        return runCatching { PcsPreferencesParser.parse(bytes) }
            .getOrDefault(PcsPreferencesParser.ParsedPreferences(emptySet(), emptySet()))
    }

}
