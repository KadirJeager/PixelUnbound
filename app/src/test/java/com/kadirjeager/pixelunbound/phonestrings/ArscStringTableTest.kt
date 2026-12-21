package com.kadirjeager.pixelunbound.phonestrings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArscStringTableTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `parses UTF-8 global pool with normal 32-bit offsets and skips complex and non-string entries`() {
        val longText = "A".repeat(200) + " — ♪♫"
        val globalPool = buildStringPool(
            listOf("Missed call", "Spam Survey", longText, "Localized Turkish"),
            utf8 = true
        )
        val typePool = buildStringPool(listOf("drawable", "string"), utf8 = false)

        val entries = listOf(
            TypeEntry.StringEntry(index = 0, stringIndex = 0),
            TypeEntry.Missing(index = 1),
            TypeEntry.ComplexEntry(index = 2),
            TypeEntry.IntEntry(index = 3, intValue = 42),
            TypeEntry.StringEntry(index = 4, stringIndex = 1),
            TypeEntry.StringEntry(index = 5, stringIndex = 0), // duplicate value
            TypeEntry.StringEntry(index = 6, stringIndex = 2)  // >127-byte UTF-8 string
        )
        val defaultStringsChunk = buildTypeChunk(
            typeId = 2,
            flags = 0,
            entries = entries,
            language = "\u0000\u0000",
            country = "\u0000\u0000"
        )
        val turkishStringsChunk = buildTypeChunk(
            typeId = 2,
            flags = 0,
            entries = listOf(TypeEntry.StringEntry(index = 0, stringIndex = 3)),
            language = "tr",
            country = "\u0000\u0000"
        )
        val drawableChunk = buildTypeChunk(
            typeId = 1,
            flags = 0,
            entries = listOf(TypeEntry.StringEntry(index = 0, stringIndex = 1)),
            language = "\u0000\u0000",
            country = "\u0000\u0000"
        )
        val pkg7f = buildPackageChunk(
            packageId = 0x7f,
            typePool = typePool,
            typeChunks = listOf(drawableChunk, defaultStringsChunk, turkishStringsChunk)
        )
        val pkg7e = buildPackageChunk(
            packageId = 0x7e,
            typePool = typePool,
            typeChunks = listOf(
                buildTypeChunk(
                    typeId = 2,
                    flags = 0,
                    entries = listOf(TypeEntry.StringEntry(index = 0, stringIndex = 1)),
                    language = "\u0000\u0000",
                    country = "\u0000\u0000"
                )
            )
        )
        val arsc = buildTable(globalPool, listOf(pkg7e, pkg7f))

        val parsed = ArscStringTable.parse(arsc)

        assertEquals(listOf(0x7f020000, 0x7f020005), parsed["Missed call"])
        assertEquals(listOf(0x7f020004), parsed["Spam Survey"])
        assertEquals(listOf(0x7f020006), parsed[longText])
        assertEquals(null, parsed["Localized Turkish"])
        assertEquals(3, parsed.size)
    }

    @Test
    fun `parses UTF-16 string pool`() {
        val globalPool = buildStringPool(listOf("Who’s calling?", "Wait Times"), utf8 = false)
        val typePool = buildStringPool(listOf("string"), utf8 = true)
        val chunk = buildTypeChunk(
            typeId = 1,
            flags = 0,
            entries = listOf(
                TypeEntry.StringEntry(index = 0, stringIndex = 0),
                TypeEntry.StringEntry(index = 1, stringIndex = 1)
            )
        )
        val arsc = buildTable(globalPool, listOf(buildPackageChunk(0x7f, typePool, listOf(chunk))))

        val parsed = ArscStringTable.parse(arsc)

        assertEquals(listOf(0x7f010000), parsed["Who’s calling?"])
        assertEquals(listOf(0x7f010001), parsed["Wait Times"])
    }

    @Test
    fun `parses OFFSET16 entry table`() {
        val globalPool = buildStringPool(listOf("Hold Detected", "Show the menu"), utf8 = true)
        val typePool = buildStringPool(listOf("string"), utf8 = false)
        val chunk = buildTypeChunk(
            typeId = 1,
            flags = 0x02, // FLAG_OFFSET16
            entries = listOf(
                TypeEntry.Missing(index = 0),
                TypeEntry.StringEntry(index = 1, stringIndex = 0),
                TypeEntry.Missing(index = 2),
                TypeEntry.StringEntry(index = 3, stringIndex = 1)
            )
        )
        val arsc = buildTable(globalPool, listOf(buildPackageChunk(0x7f, typePool, listOf(chunk))))

        val parsed = ArscStringTable.parse(arsc)

        assertEquals(listOf(0x7f010001), parsed["Hold Detected"])
        assertEquals(listOf(0x7f010003), parsed["Show the menu"])
    }

    @Test
    fun `parses SPARSE entry table and compact entries`() {
        val globalPool = buildStringPool(listOf("Call Reason", "Turn off"), utf8 = true)
        val typePool = buildStringPool(listOf("string"), utf8 = false)
        val chunk = buildTypeChunk(
            typeId = 1,
            flags = 0x01, // FLAG_SPARSE
            entries = listOf(
                TypeEntry.StringEntry(index = 7, stringIndex = 0),
                TypeEntry.CompactStringEntry(index = 42, stringIndex = 1)
            )
        )
        val arsc = buildTable(globalPool, listOf(buildPackageChunk(0x7f, typePool, listOf(chunk))))

        val parsed = ArscStringTable.parse(arsc)

        assertEquals(listOf(0x7f010007), parsed["Call Reason"])
        assertEquals(listOf(0x7f01002a), parsed["Turn off"])
    }

    @Test
    fun `filters out non-default locale country and deduplicates repeated default-config IDs`() {
        val globalPool = buildStringPool(listOf("Close", "Close US"), utf8 = true)
        val typePool = buildStringPool(listOf("string"), utf8 = true)
        val def1 = buildTypeChunk(
            typeId = 1,
            flags = 0,
            entries = listOf(TypeEntry.StringEntry(index = 0, stringIndex = 0))
        )
        val def2 = buildTypeChunk(
            typeId = 1,
            flags = 0,
            entries = listOf(TypeEntry.StringEntry(index = 0, stringIndex = 0))
        )
        val countryOnly = buildTypeChunk(
            typeId = 1,
            flags = 0,
            entries = listOf(TypeEntry.StringEntry(index = 1, stringIndex = 1)),
            language = "\u0000\u0000",
            country = "US"
        )
        val arsc = buildTable(
            globalPool,
            listOf(buildPackageChunk(0x7f, typePool, listOf(def1, def2, countryOnly)))
        )

        val parsed = ArscStringTable.parse(arsc)

        assertEquals(listOf(0x7f010000), parsed["Close"])
        assertEquals(null, parsed["Close US"])
    }

    @Test
    fun `fromApk reads resources arsc from zip archive and handles missing or invalid files`() {
        val globalPool = buildStringPool(listOf("Not junk"), utf8 = true)
        val typePool = buildStringPool(listOf("string"), utf8 = true)
        val chunk = buildTypeChunk(
            typeId = 1,
            flags = 0,
            entries = listOf(TypeEntry.StringEntry(index = 3, stringIndex = 0))
        )
        val arsc = buildTable(globalPool, listOf(buildPackageChunk(0x7f, typePool, listOf(chunk))))

        val apk = tempFolder.newFile("dialer.apk")
        ZipOutputStream(FileOutputStream(apk)).use { zip ->
            zip.putNextEntry(ZipEntry("resources.arsc"))
            zip.write(arsc)
            zip.closeEntry()
        }

        assertEquals(mapOf("Not junk" to listOf(0x7f010003)), ArscStringTable.fromApk(apk))
        assertTrue(ArscStringTable.fromApk(File(tempFolder.root, "missing.apk")).isEmpty())

        val badZip = tempFolder.newFile("not-a-zip.apk").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        assertTrue(ArscStringTable.fromApk(badZip).isEmpty())
    }

    @Test
    fun `corrupt and truncated inputs never throw`() {
        val globalPool = buildStringPool(listOf("Wait Times"), utf8 = true)
        val typePool = buildStringPool(listOf("string"), utf8 = false)
        val chunk = buildTypeChunk(
            typeId = 1,
            flags = 0,
            entries = listOf(TypeEntry.StringEntry(index = 0, stringIndex = 0))
        )
        val valid = buildTable(globalPool, listOf(buildPackageChunk(0x7f, typePool, listOf(chunk))))

        // Every truncated prefix must return cleanly without throwing.
        for (len in 0 until valid.size) {
            val res = ArscStringTable.parse(valid.copyOf(len))
            assertTrue("Truncated length $len should not throw", res.size <= 1)
        }

        // Completely malformed headers / huge sizes.
        assertTrue(ArscStringTable.parse(ByteArray(0)).isEmpty())
        assertTrue(ArscStringTable.parse(ByteArray(64) { 0xFF.toByte() }).isEmpty())
        assertTrue(ArscStringTable.parse(ByteArray(64) { 0x00 }).isEmpty())
    }

    @Test
    fun `selectCandidateIds filters duplicate English values to untranslated IDs only`() {
        // Single candidate is returned directly.
        assertEquals(
            listOf(0x7f140001),
            ArscStringTable.selectCandidateIds(listOf(0x7f140001), "Spam Survey") { "Spam Anketi" }
        )

        // Multiple candidates: only the untranslated ID (whose current string == English) is picked.
        val localized = mapOf(
            0x7f140171 to "Cevapsız arama",
            0x7f14087d to "Cevapsız çağrı",
            0x7f14088f to "Missed call"
        )
        assertEquals(
            listOf(0x7f14088f),
            ArscStringTable.selectCandidateIds(
                listOf(0x7f140171, 0x7f14087d, 0x7f14088f),
                "Missed call"
            ) { localized[it] }
        )

        // Multiple untranslated copies (e.g. paired Close strings) are all returned.
        val closeLocalized = mapOf(
            0x7f140149 to "Kapat",
            0x7f140d35 to "Close",
            0x7f140d50 to "Close"
        )
        assertEquals(
            listOf(0x7f140d35, 0x7f140d50),
            ArscStringTable.selectCandidateIds(
                listOf(0x7f140149, 0x7f140d35, 0x7f140d50),
                "Close"
            ) { closeLocalized[it] }
        )

        // When every duplicate is already translated, returns empty to avoid clobbering unrelated UI.
        assertEquals(
            emptyList<Int>(),
            ArscStringTable.selectCandidateIds(
                listOf(0x7f140171, 0x7f14087d),
                "Missed call"
            ) { localized[it] }
        )

        assertEquals(
            emptyList<Int>(),
            ArscStringTable.selectCandidateIds(emptyList(), "Anything") { null }
        )
    }

    // --- Synthetic resources.arsc builders ---

    private sealed class TypeEntry(val index: Int) {
        class Missing(index: Int) : TypeEntry(index)
        class StringEntry(index: Int, val stringIndex: Int) : TypeEntry(index)
        class CompactStringEntry(index: Int, val stringIndex: Int) : TypeEntry(index)
        class ComplexEntry(index: Int) : TypeEntry(index)
        class IntEntry(index: Int, val intValue: Int) : TypeEntry(index)
    }

    private fun buildTable(globalPool: ByteArray, packages: List<ByteArray>): ByteArray {
        val body = ByteArrayOutputStream().apply {
            write(globalPool)
            packages.forEach { write(it) }
        }.toByteArray()
        val headerSize = 12
        val totalSize = headerSize + body.size
        return ByteArrayOutputStream().apply {
            writeU16(0x0002) // RES_TABLE_TYPE
            writeU16(headerSize)
            writeU32(totalSize)
            writeU32(packages.size)
            write(body)
        }.toByteArray()
    }

    private fun buildPackageChunk(
        packageId: Int,
        typePool: ByteArray,
        typeChunks: List<ByteArray>
    ): ByteArray {
        val headerSize = 288
        val keyPool = buildStringPool(listOf("0_resource_name_obfuscated"), utf8 = true)
        val typeStringsOffset = headerSize
        val keyStringsOffset = headerSize + typePool.size
        val body = ByteArrayOutputStream().apply {
            write(typePool)
            write(keyPool)
            typeChunks.forEach { write(it) }
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            writeU16(0x0200) // RES_TABLE_PACKAGE_TYPE
            writeU16(headerSize)
            writeU32(headerSize + body.size)
            writeU32(packageId)
            write(ByteArray(256)) // package name UTF-16[128]
            writeU32(typeStringsOffset)
            writeU32(0) // lastPublicType
            writeU32(keyStringsOffset)
            writeU32(0) // lastPublicKey
            writeU32(0) // typeIdOffset
            write(body)
        }.toByteArray()
    }

    private fun buildTypeChunk(
        typeId: Int,
        flags: Int,
        entries: List<TypeEntry>,
        language: String = "\u0000\u0000",
        country: String = "\u0000\u0000"
    ): ByteArray {
        val configSize = 64
        val headerSize = 20 + configSize
        val isSparse = (flags and 0x01) != 0
        val isOffset16 = (flags and 0x02) != 0

        val entriesData = ByteArrayOutputStream()
        val offsets = ByteArrayOutputStream()

        fun writeEntryBytes(entry: TypeEntry): Int {
            // Ensure 4-byte alignment for OFFSET16 / SPARSE offset scaling.
            while (entriesData.size() % 4 != 0) entriesData.write(0)
            val relOffset = entriesData.size()
            when (entry) {
                is TypeEntry.StringEntry -> {
                    entriesData.writeU16(8) // entry size
                    entriesData.writeU16(0) // flags
                    entriesData.writeU32(0) // key index
                    entriesData.writeU16(8) // Res_value size
                    entriesData.write(0)    // res0
                    entriesData.write(0x03) // TYPE_STRING
                    entriesData.writeU32(entry.stringIndex)
                }
                is TypeEntry.CompactStringEntry -> {
                    entriesData.writeU16(0) // key index (16-bit)
                    entriesData.writeU16(0x0008 or (0x03 shl 8)) // FLAG_COMPACT | (TYPE_STRING << 8)
                    entriesData.writeU32(entry.stringIndex)
                }
                is TypeEntry.ComplexEntry -> {
                    entriesData.writeU16(16)     // map entry size
                    entriesData.writeU16(0x0001) // FLAG_COMPLEX
                    entriesData.writeU32(0)      // key index
                    entriesData.writeU32(0)      // parent
                    entriesData.writeU32(0)      // count
                }
                is TypeEntry.IntEntry -> {
                    entriesData.writeU16(8)
                    entriesData.writeU16(0)
                    entriesData.writeU32(0)
                    entriesData.writeU16(8)
                    entriesData.write(0)
                    entriesData.write(0x10) // TYPE_INT_DEC
                    entriesData.writeU32(entry.intValue)
                }
                is TypeEntry.Missing -> error("Missing entry has no data")
            }
            return relOffset
        }

        val entryCount: Int
        if (isSparse) {
            val present = entries.filterNot { it is TypeEntry.Missing }
            entryCount = present.size
            for (e in present) {
                val rel = writeEntryBytes(e)
                offsets.writeU16(e.index)
                offsets.writeU16(rel / 4)
            }
        } else {
            val maxIndex = entries.maxOfOrNull { it.index } ?: -1
            entryCount = maxIndex + 1
            val byIndex = entries.associateBy { it.index }
            for (i in 0 until entryCount) {
                val e = byIndex[i]
                if (e == null || e is TypeEntry.Missing) {
                    if (isOffset16) offsets.writeU16(0xFFFF) else offsets.writeU32(-1)
                } else {
                    val rel = writeEntryBytes(e)
                    if (isOffset16) offsets.writeU16(rel / 4) else offsets.writeU32(rel)
                }
            }
        }
        // Pad offset table to 4 bytes before entriesStart.
        while (offsets.size() % 4 != 0) offsets.write(0)
        val offsetBytes = offsets.toByteArray()
        val entryBytes = entriesData.toByteArray()
        val entriesStart = headerSize + offsetBytes.size
        val totalSize = entriesStart + entryBytes.size

        return ByteArrayOutputStream().apply {
            writeU16(0x0201) // RES_TABLE_TYPE_TYPE
            writeU16(headerSize)
            writeU32(totalSize)
            write(typeId)
            write(flags)
            writeU16(0) // reserved
            writeU32(entryCount)
            writeU32(entriesStart)
            // ResTable_config (64 bytes)
            writeU32(configSize)
            writeU16(0) // mcc
            writeU16(0) // mnc
            write(language[0].code)
            write(language[1].code)
            write(country[0].code)
            write(country[1].code)
            write(ByteArray(configSize - 12))
            write(offsetBytes)
            write(entryBytes)
        }.toByteArray()
    }

    private fun buildStringPool(strings: List<String>, utf8: Boolean): ByteArray {
        val headerSize = 28
        val offsets = ByteArrayOutputStream()
        val data = ByteArrayOutputStream()
        for (s in strings) {
            offsets.writeU32(data.size())
            if (utf8) {
                writeUtf8Len(data, s.length)
                val encoded = s.toByteArray(Charsets.UTF_8)
                writeUtf8Len(data, encoded.size)
                data.write(encoded)
                data.write(0)
            } else {
                writeUtf16Len(data, s.length)
                data.write(s.toByteArray(Charsets.UTF_16LE))
                data.writeU16(0)
            }
        }
        while (data.size() % 4 != 0) data.write(0)
        val offsetBytes = offsets.toByteArray()
        val dataBytes = data.toByteArray()
        val stringsStart = headerSize + offsetBytes.size
        val totalSize = stringsStart + dataBytes.size

        return ByteArrayOutputStream().apply {
            writeU16(0x0001) // RES_STRING_POOL_TYPE
            writeU16(headerSize)
            writeU32(totalSize)
            writeU32(strings.size)
            writeU32(0) // styleCount
            writeU32(if (utf8) (1 shl 8) else 0)
            writeU32(stringsStart)
            writeU32(0) // stylesStart
            write(offsetBytes)
            write(dataBytes)
        }.toByteArray()
    }

    private fun writeUtf8Len(out: ByteArrayOutputStream, len: Int) {
        if (len > 0x7F) {
            out.write(((len shr 8) and 0x7F) or 0x80)
            out.write(len and 0xFF)
        } else {
            out.write(len and 0x7F)
        }
    }

    private fun writeUtf16Len(out: ByteArrayOutputStream, len: Int) {
        if (len > 0x7FFF) {
            out.writeU16(((len shr 16) and 0x7FFF) or 0x8000)
            out.writeU16(len and 0xFFFF)
        } else {
            out.writeU16(len and 0x7FFF)
        }
    }

    private fun ByteArrayOutputStream.writeU16(value: Int) {
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeU32(value: Int) {
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
        write((value ushr 16) and 0xFF)
        write((value ushr 24) and 0xFF)
    }

}
