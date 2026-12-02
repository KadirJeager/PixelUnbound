package com.kadirjeager.pixelunbound.voicepack

import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PHONE
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.VARINT
import java.io.File
import java.util.Base64
import java.util.Locale
import java.util.Properties

/**
 * Shared disk layout for localised voice packs inside Google Phone's data directory, used by the
 * pack builder repositories and the Phone Xposed hooks.
 */
object VoicePackLayout {

    const val PHONE_PACKAGE = PACKAGE_NAME_PHONE
    const val MARKER = "pcs_voice_pack.properties"

    /** Phone's MDD metadata: each group as a Base64 protobuf in a shared preference. */
    const val MDD_GROUPS = "gms_icing_mdd_groups.xml"
    private val MDD_GROUP_VALUE = Regex("<string name=\"[^\"]*\">([A-Za-z0-9+/=\\s]+)</string>")

    private const val GROUP_FIELD_NAME = 1
    private const val GROUP_FIELD_FILE = 2
    private const val GROUP_FIELD_VERSION = 10
    private const val FILE_FIELD_SIZE = 4
    private const val FILE_FIELD_CHECKSUM = 5

    private const val KEY_VERSION = "version"
    private const val KEY_CHECKSUM = "checksum"
    private const val KEY_LOCALE = "locale"
    private const val KEY_TRANSLATION = "translation"
    private const val KEY_VOICE = "voice"

    private val SHA1 = Regex("[0-9a-f]{40}")

    /** The parts of a feature's MDD group that identify its zip. */
    data class Group(val version: Long, val checksum: String, val size: Long) {
        val sourceId: String get() = sourceId(version, checksum)
    }

    /**
     * Reads an MDD DataFileGroup (`1` = name, `2` = files, `10` = version; file: `4` = size,
     * `5` = SHA-1). Returns null for groups other than [pack]'s or without exactly one file.
     */
    fun parseGroup(pack: VoicePack, bytes: ByteArray): Group? {
        val fields = ProtoWire.parseOrNull(bytes) ?: return null
        val name = fields.firstOrNull { it.number == GROUP_FIELD_NAME }?.let(ProtoWire::text)
        if (name != pack.groupName) return null
        val version = fields.firstOrNull {
            it.number == GROUP_FIELD_VERSION && it.wireType == VARINT
        }?.value as? Long ?: return null
        val file = fields.filter { it.number == GROUP_FIELD_FILE && it.wireType == LENGTH_DELIMITED }
            .singleOrNull()?.let { ProtoWire.parseOrNull(it.bytes) } ?: return null
        val checksum = file.firstOrNull { it.number == FILE_FIELD_CHECKSUM }?.let(ProtoWire::text)
            ?.lowercase(Locale.ROOT)?.takeIf { it.matches(SHA1) } ?: return null
        val size = file.firstOrNull {
            it.number == FILE_FIELD_SIZE && it.wireType == VARINT
        }?.value as? Long ?: return null
        return Group(version, checksum, size)
    }

    /** Returns [pack]'s distinct groups parsed from Phone's [MDD_GROUPS] XML. */
    fun readMddGroups(pack: VoicePack, xml: String): List<Group> =
        MDD_GROUP_VALUE.findAll(xml).mapNotNull { match ->
            val bytes = try {
                Base64.getMimeDecoder().decode(match.groupValues[1])
            } catch (_: IllegalArgumentException) {
                return@mapNotNull null
            }
            parseGroup(pack, bytes)
        }.distinctBy { it.sourceId }.toList()

    /**
     * Returns the zip Phone runs for a [requested] group: the downloaded group itself, or the
     * newest download meeting the requested minimum version. Null if none is installed.
     */
    fun runningGroup(requested: Group, downloaded: List<Group>): Group? =
        downloaded.firstOrNull { it.sourceId == requested.sourceId }
            ?: downloaded.filter { it.version >= requested.version }.maxByOrNull { it.version }

    fun sourceId(version: Long, checksum: String): String = "${version}_$checksum"

    data class Marker(
        val version: Long,
        val checksum: String,
        val locale: String,
        val translation: String,
        val voice: String
    ) {
        val sourceId: String get() = sourceId(version, checksum)

        fun write(): String = buildString {
            append("$KEY_VERSION=$version\n")
            append("$KEY_CHECKSUM=$checksum\n")
            append("$KEY_LOCALE=$locale\n")
            append("$KEY_TRANSLATION=$translation\n")
            append("$KEY_VOICE=$voice\n")
        }

        companion object {
            /** Parses a marker file, returning null if any required field is missing. */
            fun read(text: String): Marker? {
                val properties = Properties().apply { load(text.reader()) }
                return Marker(
                    version = properties.getProperty(KEY_VERSION)?.toLongOrNull() ?: return null,
                    checksum = properties.getProperty(KEY_CHECKSUM) ?: return null,
                    locale = properties.getProperty(KEY_LOCALE) ?: return null,
                    translation = properties.getProperty(KEY_TRANSLATION) ?: return null,
                    voice = properties.getProperty(KEY_VOICE).orEmpty()
                )
            }
        }
    }

    fun packRoot(filesDir: File, pack: VoicePack): File = File(filesDir, pack.packDirectory)

    fun packDirectory(filesDir: File, pack: VoicePack, locale: Locale, sourceId: String): File =
        File(File(packRoot(filesDir, pack), locale.toLanguageTag()), sourceId)

    class Pack(val locale: Locale, val version: Long, val directory: File)

    /**
     * Returns the ready localised pack matching [phoneLocale]'s language for [group], or null.
     */
    fun findReadyPack(filesDir: File, pack: VoicePack, phoneLocale: Locale, group: Group): Pack? {
        val locales = packRoot(filesDir, pack).listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .map { Locale.forLanguageTag(it.name) }
            .filter { it.language == phoneLocale.language }
            .sortedByDescending { it.country == phoneLocale.country }
        return locales.firstNotNullOfOrNull { locale ->
            readyPack(filesDir, pack, locale, group)?.let { Pack(locale, group.version, it) }
        }
    }

    fun readyPack(filesDir: File, pack: VoicePack, locale: Locale, group: Group): File? {
        val directory = packDirectory(filesDir, pack, locale, group.sourceId)
        val marker = File(directory, MARKER).takeIf { it.isFile }?.readText()?.let(Marker::read)
            ?: return null
        if (marker.version != group.version || marker.checksum != group.checksum) return null
        if (marker.locale != locale.toLanguageTag()) return null
        return directory.takeIf { File(it, pack.specs).isFile }
    }

}
