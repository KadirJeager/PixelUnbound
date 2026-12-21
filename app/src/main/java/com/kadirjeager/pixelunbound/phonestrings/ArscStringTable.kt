package com.kadirjeager.pixelunbound.phonestrings

import java.io.File
import java.util.zip.ZipFile

/**
 * Minimal pure-Kotlin parser for Android `resources.arsc` files.
 *
 * Extracts default-configuration (`language == 0 && country == 0`) `string` resource entries for a
 * target package (default `0x7f`) and indexes them by their literal string value -> list of
 * resource IDs. Used as a fallback when an APK's resource entry names have been collapsed
 * (`0_resource_name_obfuscated`) and `Resources.getIdentifier` returns `0`.
 */
object ArscStringTable {

    const val DEFAULT_PACKAGE_ID = 0x7f

    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_TABLE_TYPE = 0x0002
    private const val RES_TABLE_PACKAGE_TYPE = 0x0200
    private const val RES_TABLE_TYPE_TYPE = 0x0201

    private const val UTF8_FLAG = 1 shl 8
    private const val TYPE_FLAG_SPARSE = 0x01
    private const val TYPE_FLAG_OFFSET16 = 0x02
    private const val ENTRY_FLAG_COMPLEX = 0x0001
    private const val ENTRY_FLAG_COMPACT = 0x0008
    private const val VALUE_TYPE_STRING = 0x03

    private const val NO_ENTRY_32 = -1
    private const val NO_ENTRY_16 = 0xFFFF

    /**
     * Reads `resources.arsc` from [apk] and returns a map of default-config string value ->
     * matching resource IDs for [packageId]. Returns an empty map if the APK or resource table
     * cannot be read or is malformed.
     */
    fun fromApk(apk: File, packageId: Int = DEFAULT_PACKAGE_ID): Map<String, List<Int>> {
        if (!apk.isFile) return emptyMap()
        return runCatching {
            ZipFile(apk).use { zip ->
                val entry = zip.getEntry("resources.arsc") ?: return emptyMap()
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                parse(bytes, packageId)
            }
        }.getOrElse { emptyMap() }
    }

    /**
     * Parses raw `resources.arsc` [bytes] and returns a map of default-config string value ->
     * matching resource IDs for [packageId]. Never throws on truncated or corrupt input.
     */
    fun parse(bytes: ByteArray, packageId: Int = DEFAULT_PACKAGE_ID): Map<String, List<Int>> {
        if (bytes.size < 12) return emptyMap()
        val tableType = u16(bytes, 0)
        val tableHeaderSize = u16(bytes, 2)
        val tableSize = u32(bytes, 4)
        if (tableType != RES_TABLE_TYPE || tableHeaderSize < 12 || tableSize < tableHeaderSize) {
            return emptyMap()
        }
        val tableEnd = minOf(tableSize, bytes.size.toLong()).toInt()
        if (tableHeaderSize > tableEnd) return emptyMap()

        var globalPool: StringPool? = null
        val packageChunks = ArrayList<ChunkBounds>(2)

        var pos = tableHeaderSize
        while (pos + 8 <= tableEnd) {
            val chunkType = u16(bytes, pos)
            val headerSize = u16(bytes, pos + 2)
            val chunkSize = u32(bytes, pos + 4)
            if (headerSize < 8 || chunkSize < headerSize || pos.toLong() + chunkSize > tableEnd.toLong()) {
                break
            }
            val chunkEnd = (pos.toLong() + chunkSize).toInt()
            when (chunkType) {
                RES_STRING_POOL_TYPE -> if (globalPool == null) {
                    globalPool = StringPool.parse(bytes, pos, chunkEnd)
                }
                RES_TABLE_PACKAGE_TYPE -> {
                    packageChunks.add(ChunkBounds(pos, headerSize, chunkEnd))
                }
            }
            pos = chunkEnd
        }

        val pool = globalPool ?: return emptyMap()
        val result = LinkedHashMap<String, MutableList<Int>>()
        for (pkg in packageChunks) {
            parsePackage(bytes, pkg.start, pkg.headerSize, pkg.end, packageId, pool, result)
        }
        return result
    }

    /**
     * Selects which resource IDs to map for a collapsed-name string entry.
     *
     * When only a single resource ID matches [englishValue], it is returned directly. When
     * multiple resource IDs share the same English default text (for example `"Missed call"`),
     * returns only IDs whose current localized text from [currentString] still equals
     * [englishValue], avoiding overwriting unrelated resources the app already translated.
     */
    fun selectCandidateIds(
        candidates: List<Int>,
        englishValue: String,
        currentString: (Int) -> String?
    ): List<Int> {
        if (candidates.size <= 1) return candidates
        return candidates.filter { id -> currentString(id) == englishValue }
    }

    private class ChunkBounds(val start: Int, val headerSize: Int, val end: Int)

    private fun parsePackage(
        data: ByteArray,
        pkgStart: Int,
        headerSize: Int,
        pkgEnd: Int,
        targetPackageId: Int,
        globalPool: StringPool,
        out: MutableMap<String, MutableList<Int>>
    ) {
        if (headerSize < 284 || pkgStart.toLong() + headerSize > pkgEnd.toLong()) return
        val pkgId = i32(data, pkgStart + 8)
        if (pkgId != targetPackageId) return

        val typeStringsRel = u32(data, pkgStart + 268)
        if (typeStringsRel == 0L || pkgStart.toLong() + typeStringsRel + 8L > pkgEnd.toLong()) return
        val typePoolStart = (pkgStart.toLong() + typeStringsRel).toInt()
        val typePoolSize = u32(data, typePoolStart + 4)
        if (typePoolSize < 28L || typePoolStart.toLong() + typePoolSize > pkgEnd.toLong()) return
        val typePool = StringPool.parse(data, typePoolStart, (typePoolStart.toLong() + typePoolSize).toInt())
            ?: return

        val typeIdOffset = if (headerSize >= 288) i32(data, pkgStart + 284) else 0

        var pos = pkgStart + headerSize
        while (pos + 8 <= pkgEnd) {
            val chunkType = u16(data, pos)
            val chunkHeaderSize = u16(data, pos + 2)
            val chunkSize = u32(data, pos + 4)
            if (chunkHeaderSize < 8 || chunkSize < chunkHeaderSize || pos.toLong() + chunkSize > pkgEnd.toLong()) {
                break
            }
            val chunkEnd = (pos.toLong() + chunkSize).toInt()
            if (chunkType == RES_TABLE_TYPE_TYPE) {
                parseTypeChunk(
                    data = data,
                    chunkStart = pos,
                    headerSize = chunkHeaderSize,
                    chunkEnd = chunkEnd,
                    pkgId = pkgId,
                    typeIdOffset = typeIdOffset,
                    typePool = typePool,
                    globalPool = globalPool,
                    out = out
                )
            }
            pos = chunkEnd
        }
    }

    private fun parseTypeChunk(
        data: ByteArray,
        chunkStart: Int,
        headerSize: Int,
        chunkEnd: Int,
        pkgId: Int,
        typeIdOffset: Int,
        typePool: StringPool,
        globalPool: StringPool,
        out: MutableMap<String, MutableList<Int>>
    ) {
        // 20-byte ResTable_type prefix + at least 12 bytes of ResTable_config (through country[2]).
        if (headerSize < 32 || chunkStart.toLong() + headerSize > chunkEnd.toLong()) return
        val typeId = u8(data, chunkStart + 8)
        if (typeId == 0) return
        val flags = u8(data, chunkStart + 9)
        val entryCountLong = u32(data, chunkStart + 12)
        val entriesStartRel = u32(data, chunkStart + 16)
        val configSize = u32(data, chunkStart + 20)
        if (configSize < 12L || 20L + configSize > headerSize.toLong()) return

        // Default config only: language[2] == 0 && country[2] == 0.
        val language = u16(data, chunkStart + 28)
        val country = u16(data, chunkStart + 30)
        if (language != 0 || country != 0) return

        val typeIndex = typeId - 1 - typeIdOffset
        if (typePool.get(typeIndex) != "string") return

        if (entryCountLong == 0L || entryCountLong > Int.MAX_VALUE.toLong()) return
        val entryCount = entryCountLong.toInt()

        val offsetsBase = chunkStart + headerSize
        val entriesStart = chunkStart.toLong() + entriesStartRel
        if (entriesStart < offsetsBase.toLong() || entriesStart > chunkEnd.toLong()) return

        val isSparse = (flags and TYPE_FLAG_SPARSE) != 0
        val isOffset16 = (flags and TYPE_FLAG_OFFSET16) != 0
        val offsetStride = if (!isSparse && isOffset16) 2L else 4L
        if (offsetsBase.toLong() + entryCountLong * offsetStride > chunkEnd.toLong()) return

        for (i in 0 until entryCount) {
            val entryIndex: Int
            val entryRelOffset: Long
            if (isSparse) {
                val pairPos = offsetsBase + i * 4
                entryIndex = u16(data, pairPos)
                val off16 = u16(data, pairPos + 2)
                if (off16 == NO_ENTRY_16) continue
                entryRelOffset = off16.toLong() * 4L
            } else if (isOffset16) {
                val off16 = u16(data, offsetsBase + i * 2)
                if (off16 == NO_ENTRY_16) continue
                entryIndex = i
                entryRelOffset = off16.toLong() * 4L
            } else {
                val off32 = i32(data, offsetsBase + i * 4)
                if (off32 == NO_ENTRY_32) continue
                entryIndex = i
                entryRelOffset = off32.toLong() and 0xFFFFFFFFL
            }

            if (entryIndex !in 0..0xFFFF) continue
            val entryPosLong = entriesStart + entryRelOffset
            if (entryPosLong + 8L > chunkEnd.toLong()) continue
            val entryPos = entryPosLong.toInt()

            val entryFlags = u16(data, entryPos + 2)
            val valueType: Int
            val valueData: Int
            if ((entryFlags and ENTRY_FLAG_COMPACT) != 0) {
                valueType = (entryFlags ushr 8) and 0xFF
                valueData = i32(data, entryPos + 4)
            } else if ((entryFlags and ENTRY_FLAG_COMPLEX) != 0) {
                continue
            } else {
                val entrySize = u16(data, entryPos)
                if (entrySize < 8 || entryPosLong + entrySize.toLong() + 8L > chunkEnd.toLong()) {
                    continue
                }
                val valuePos = entryPos + entrySize
                valueType = u8(data, valuePos + 3)
                valueData = i32(data, valuePos + 4)
            }

            if (valueType != VALUE_TYPE_STRING) continue
            val value = globalPool.get(valueData) ?: continue
            val resId = ((pkgId and 0xFF) shl 24) or ((typeId and 0xFF) shl 16) or (entryIndex and 0xFFFF)
            val ids = out.getOrPut(value) { ArrayList(1) }
            if (resId !in ids) {
                ids.add(resId)
            }
        }
    }

    private class StringPool(
        private val data: ByteArray,
        private val stringCount: Int,
        private val isUtf8: Boolean,
        private val offsetsStart: Int,
        private val stringsStart: Int,
        private val chunkEnd: Int
    ) {
        fun get(index: Int): String? {
            if (index < 0 || index >= stringCount) return null
            val relOffset = u32(data, offsetsStart + index * 4)
            val posLong = stringsStart.toLong() + relOffset
            if (posLong < stringsStart.toLong() || posLong >= chunkEnd.toLong()) return null
            var p = posLong.toInt()
            return if (isUtf8) {
                // Skip UTF-16 character length (1 or 2 bytes).
                val c0 = u8(data, p++)
                if ((c0 and 0x80) != 0) {
                    if (p >= chunkEnd) return null
                    p++
                }
                if (p >= chunkEnd) return null
                // Read UTF-8 byte length (1 or 2 bytes).
                var byteLen = u8(data, p++)
                if ((byteLen and 0x80) != 0) {
                    if (p >= chunkEnd) return null
                    byteLen = ((byteLen and 0x7F) shl 8) or u8(data, p++)
                }
                if (p.toLong() + byteLen.toLong() > chunkEnd.toLong()) return null
                String(data, p, byteLen, Charsets.UTF_8)
            } else {
                // Read UTF-16 code unit length (2 or 4 bytes).
                if (p + 2 > chunkEnd) return null
                var charLen = u16(data, p)
                p += 2
                if ((charLen and 0x8000) != 0) {
                    if (p + 2 > chunkEnd) return null
                    charLen = ((charLen and 0x7FFF) shl 16) or u16(data, p)
                    p += 2
                }
                val byteLen = charLen.toLong() * 2L
                if (byteLen < 0L || p.toLong() + byteLen > chunkEnd.toLong()) return null
                String(data, p, byteLen.toInt(), Charsets.UTF_16LE)
            }
        }

        companion object {
            fun parse(data: ByteArray, chunkStart: Int, chunkEnd: Int): StringPool? {
                if (chunkEnd - chunkStart < 28) return null
                val chunkType = u16(data, chunkStart)
                val headerSize = u16(data, chunkStart + 2)
                if (chunkType != RES_STRING_POOL_TYPE || headerSize < 28) return null
                if (chunkStart.toLong() + headerSize > chunkEnd.toLong()) return null

                val stringCountLong = u32(data, chunkStart + 8)
                if (stringCountLong > Int.MAX_VALUE.toLong()) return null
                val stringCount = stringCountLong.toInt()

                val flags = i32(data, chunkStart + 16)
                val stringsStartRel = u32(data, chunkStart + 20)
                val offsetsStart = chunkStart.toLong() + headerSize
                if (offsetsStart + stringCountLong * 4L > chunkEnd.toLong()) return null

                val stringsStart = chunkStart.toLong() + stringsStartRel
                if (stringCount > 0 && (stringsStart < chunkStart.toLong() || stringsStart > chunkEnd.toLong())) {
                    return null
                }
                return StringPool(
                    data = data,
                    stringCount = stringCount,
                    isUtf8 = (flags and UTF8_FLAG) != 0,
                    offsetsStart = offsetsStart.toInt(),
                    stringsStart = minOf(stringsStart, chunkEnd.toLong()).toInt(),
                    chunkEnd = chunkEnd
                )
            }
        }
    }

    private fun u8(data: ByteArray, offset: Int): Int = data[offset].toInt() and 0xFF

    private fun u16(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8)

    private fun i32(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)

    private fun u32(data: ByteArray, offset: Int): Long = i32(data, offset).toLong() and 0xFFFFFFFFL

}
