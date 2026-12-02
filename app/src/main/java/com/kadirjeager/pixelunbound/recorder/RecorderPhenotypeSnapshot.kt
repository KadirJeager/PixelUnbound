package com.kadirjeager.pixelunbound.recorder

import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.Field
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.VARINT
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Pure wire-format mutator for Google Pixel Recorder's Stable Phenotype snapshots.
 *
 * Supports both:
 * 1. **GMS Stable Phenotype v2 (`app_phenotype_shared`)**: 8-byte version header (`0x01` + 7 zero
 *    bytes), varint-prefixed metadata protobuf, varint-prefixed raw-Deflate flag table containing
 *    string-named and delta-encoded numeric flags.
 * 2. **Legacy app-local Phenotype v1 (`files/phenotype/shared/...pb`)**: plain protobuf `Snapshot`
 *    with repeated `Flag` entries in field 5.
 *
 * Mutating the on-disk snapshot + hooking `com.google.android.tts` (`TtsSodaHooks`) enables
 * Recorder features in the system language without injecting Xposed into
 * `com.google.android.apps.recorder` (avoiding `libpairipcore.so`).
 */
object RecorderPhenotypeSnapshot {

    private const val SNAPSHOT_FLAG_FIELD = 5
    private const val FLAG_NAME_FIELD = 1
    private const val FLAG_BOOL_FIELD = 3
    private const val FLAG_BYTES_FIELD = 6

    private const val V2_HEADER_SIZE = 8
    private const val V2_TYPE_BOOL_FALSE = 0
    private const val V2_TYPE_BOOL_TRUE = 1
    private const val V2_TYPE_LONG = 2
    private const val V2_TYPE_DOUBLE = 3
    private const val V2_TYPE_STRING = 4
    private const val V2_TYPE_BYTES = 5

    /**
     * Returns updated snapshot bytes (auto-detecting GMS v2 compressed vs legacy v1 protobuf)
     * with all enabled [config] flags applied for [locale], or `null` if malformed or already
     * up to date.
     */
    fun apply(
        snapshotBytes: ByteArray,
        config: RecorderFlags.FeatureConfig,
        locale: Locale
    ): ByteArray? {
        if (!config.anyEnabled || snapshotBytes.isEmpty()) return null
        return if (isGmsV2Snapshot(snapshotBytes)) {
            applyGmsV2(snapshotBytes, config, locale)
        } else {
            applyLegacyV1(snapshotBytes, config, locale)
        }
    }

    fun isGmsV2Snapshot(bytes: ByteArray): Boolean {
        if (bytes.size <= V2_HEADER_SIZE + 4) return false
        if (bytes[0] != 1.toByte()) return false
        for (i in 1 until V2_HEADER_SIZE) {
            if (bytes[i] != 0.toByte()) return false
        }
        return true
    }

    private fun applyGmsV2(
        snapshotBytes: ByteArray,
        config: RecorderFlags.FeatureConfig,
        locale: Locale
    ): ByteArray? {
        return runCatching {
            val (headerProtoLen, afterHeaderLen) = readVarint(snapshotBytes, V2_HEADER_SIZE)
            val compLenOffset = afterHeaderLen + headerProtoLen.toInt()
            if (compLenOffset >= snapshotBytes.size) return null
            val (compLen, compStart) = readVarint(snapshotBytes, compLenOffset)
            val compEnd = compStart + compLen.toInt()
            if (compEnd > snapshotBytes.size || compLen <= 0L) return null

            val decompressed = inflateRaw(snapshotBytes, compStart, compLen.toInt())
            val languageTag = RecorderFlags.formatLanguageTag(locale)

            val (flagCount, startPos) = readVarint(decompressed, 0)
            val out = ByteArrayOutputStream(decompressed.size + 256)
            writeVarint(out, flagCount)

            var pos = startPos
            var runningId = 0L
            var modified = false

            for (idx in 0 until flagCount.toInt()) {
                val (rawTag, afterTag) = readVarint(decompressed, pos)
                pos = afterTag
                var ftype = (rawTag and 7L).toInt()
                val delta = rawTag ushr 3

                val nameBytes: ByteArray?
                val flagName: String
                if (delta == 0L) {
                    val (nLen, afterNLen) = readVarint(decompressed, pos)
                    nameBytes = decompressed.copyOfRange(afterNLen, afterNLen + nLen.toInt())
                    pos = afterNLen + nLen.toInt()
                    flagName = String(nameBytes, Charsets.UTF_8)
                } else {
                    runningId += delta
                    flagName = runningId.toString()
                    nameBytes = null
                }

                var longVal = 0L
                var rawVal: ByteArray? = null

                when (ftype) {
                    V2_TYPE_BOOL_FALSE, V2_TYPE_BOOL_TRUE -> Unit
                    V2_TYPE_LONG -> {
                        val (lv, next) = readVarint(decompressed, pos)
                        longVal = lv
                        pos = next
                    }
                    V2_TYPE_DOUBLE -> {
                        rawVal = decompressed.copyOfRange(pos, pos + 8)
                        pos += 8
                    }
                    V2_TYPE_STRING, V2_TYPE_BYTES -> {
                        val (vLen, afterVLen) = readVarint(decompressed, pos)
                        rawVal = decompressed.copyOfRange(afterVLen, afterVLen + vLen.toInt())
                        pos = afterVLen + vLen.toInt()
                    }
                    else -> return null
                }

                // Apply overrides
                if (ftype == V2_TYPE_BOOL_FALSE || ftype == V2_TYPE_BOOL_TRUE) {
                    RecorderFlags.booleanOverride(flagName, config)?.let { targetBool ->
                        val targetType = if (targetBool) V2_TYPE_BOOL_TRUE else V2_TYPE_BOOL_FALSE
                        if (ftype != targetType) {
                            ftype = targetType
                            modified = true
                        }
                    }
                } else if (ftype == V2_TYPE_BYTES && rawVal != null) {
                    val currentBytes = rawVal
                    if (RecorderFlags.shouldRewriteProto45725480(flagName, config) && languageTag != null) {
                        RecorderFlags.rewriteProto45725480(currentBytes, languageTag)?.let { rewritten ->
                            rawVal = rewritten
                            modified = true
                        }
                    } else {
                        val entries = RecorderFlags.listEntriesFor(flagName, config, locale)
                        if (entries.isNotEmpty()) {
                            RecorderFlags.addStringListEntries(currentBytes, entries)?.let { rewritten ->
                                rawVal = rewritten
                                modified = true
                            }
                        }
                    }
                }

                writeVarint(out, (delta shl 3) or ftype.toLong())
                if (nameBytes != null) {
                    writeVarint(out, nameBytes.size.toLong())
                    out.write(nameBytes)
                }
                when (ftype) {
                    V2_TYPE_BOOL_FALSE, V2_TYPE_BOOL_TRUE -> Unit
                    V2_TYPE_LONG -> writeVarint(out, longVal)
                    V2_TYPE_DOUBLE -> out.write(rawVal!!)
                    V2_TYPE_STRING, V2_TYPE_BYTES -> {
                        writeVarint(out, rawVal!!.size.toLong())
                        out.write(rawVal!!)
                    }
                }
            }

            if (!modified || pos != decompressed.size) return null

            val recompressed = deflateRaw(out.toByteArray())
            val finalOut = ByteArrayOutputStream(compLenOffset + 8 + recompressed.size)
            finalOut.write(snapshotBytes, 0, compLenOffset)
            writeVarint(finalOut, recompressed.size.toLong())
            finalOut.write(recompressed)
            finalOut.toByteArray()
        }.getOrNull()
    }

    private fun applyLegacyV1(
        snapshotBytes: ByteArray,
        config: RecorderFlags.FeatureConfig,
        locale: Locale
    ): ByteArray? {
        val topFields = ProtoWire.parseOrNull(snapshotBytes) ?: return null
        val languageTag = RecorderFlags.formatLanguageTag(locale)

        var modified = false
        val updatedTopFields = topFields.map { field ->
            if (field.number != SNAPSHOT_FLAG_FIELD || field.wireType != LENGTH_DELIMITED) {
                return@map field
            }
            val updatedFlagBytes = mutateLegacyFlag(field.bytes, config, locale, languageTag)
            if (updatedFlagBytes != null) {
                modified = true
                Field(SNAPSHOT_FLAG_FIELD, LENGTH_DELIMITED, updatedFlagBytes)
            } else {
                field
            }
        }

        return if (modified) ProtoWire.encode(updatedTopFields) else null
    }

    private fun mutateLegacyFlag(
        flagBytes: ByteArray,
        config: RecorderFlags.FeatureConfig,
        locale: Locale,
        languageTag: String?
    ): ByteArray? {
        val fields = ProtoWire.parseOrNull(flagBytes) ?: return null
        val nameField = fields.firstOrNull {
            it.number == FLAG_NAME_FIELD && it.wireType == LENGTH_DELIMITED
        } ?: return null
        val flagName = String(nameField.bytes, Charsets.UTF_8)

        RecorderFlags.booleanOverride(flagName, config)?.let { targetBool ->
            val targetVarint = if (targetBool) 1L else 0L
            val existing = fields.firstOrNull { it.number == FLAG_BOOL_FIELD && it.wireType == VARINT }
            if ((existing?.value as? Long) == targetVarint) return null
            val newFields = if (existing != null) {
                fields.map {
                    if (it.number == FLAG_BOOL_FIELD && it.wireType == VARINT) {
                        Field(FLAG_BOOL_FIELD, VARINT, targetVarint)
                    } else {
                        it
                    }
                }
            } else {
                fields + Field(FLAG_BOOL_FIELD, VARINT, targetVarint)
            }
            return ProtoWire.encode(newFields)
        }

        if (RecorderFlags.shouldRewriteProto45725480(flagName, config) && languageTag != null) {
            val bytesField = fields.firstOrNull {
                it.number == FLAG_BYTES_FIELD && it.wireType == LENGTH_DELIMITED
            } ?: return null
            val rewritten = RecorderFlags.rewriteProto45725480(bytesField.bytes, languageTag) ?: return null
            return replaceBytesField(fields, rewritten)
        }

        val entries = RecorderFlags.listEntriesFor(flagName, config, locale)
        if (entries.isNotEmpty()) {
            val bytesField = fields.firstOrNull {
                it.number == FLAG_BYTES_FIELD && it.wireType == LENGTH_DELIMITED
            } ?: return null
            val rewritten = RecorderFlags.addStringListEntries(bytesField.bytes, entries) ?: return null
            return replaceBytesField(fields, rewritten)
        }

        return null
    }

    private fun replaceBytesField(fields: List<Field>, newBytes: ByteArray): ByteArray {
        val updated = fields.map {
            if (it.number == FLAG_BYTES_FIELD && it.wireType == LENGTH_DELIMITED) {
                Field(FLAG_BYTES_FIELD, LENGTH_DELIMITED, newBytes)
            } else {
                it
            }
        }
        return ProtoWire.encode(updated)
    }

    private fun readVarint(buf: ByteArray, start: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var pos = start
        while (pos < buf.size) {
            val b = buf[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result to pos
            shift += 7
            if (shift >= 64) error("Varint overflow")
        }
        error("Truncated varint")
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (true) {
            val b = (v and 0x7FL).toInt()
            v = v ushr 7
            if (v != 0L) {
                out.write(b or 0x80)
            } else {
                out.write(b)
                break
            }
        }
    }

    private fun inflateRaw(input: ByteArray, offset: Int, length: Int): ByteArray {
        val inflater = Inflater(true)
        try {
            inflater.setInput(input, offset, length)
            val out = ByteArrayOutputStream(length * 2)
            val chunk = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(chunk)
                if (n > 0) {
                    out.write(chunk, 0, n)
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    break
                }
            }
            return out.toByteArray()
        } finally {
            inflater.end()
        }
    }

    private fun deflateRaw(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream(input.size)
            val chunk = ByteArray(4096)
            while (!deflater.finished()) {
                val n = deflater.deflate(chunk)
                if (n > 0) out.write(chunk, 0, n)
            }
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

}
