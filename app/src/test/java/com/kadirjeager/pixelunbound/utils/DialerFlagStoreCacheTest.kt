package com.kadirjeager.pixelunbound.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DialerFlagStoreCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `round trips descriptors when fingerprint matches`() {
        val dir = tempFolder.newFolder("cache")
        val fp = "1|/data/app/dialer/base.apk|12345|99999"
        val descriptors = DialerFlagStoreDescriptors(
            flagValueHolderClass = "com.example.Holder",
            protoMethodName = "a",
            protoMethodParamTypes = listOf("java.lang.Object"),
            flagDataStoreClasses = listOf("asmi", "asmj"),
            fermatResolverClass = "pbr",
            fermatModeMethod = "d",
            dobbyPickerClass = "nkf",
            dobbyPickerHasDynamicLocale = true,
            sonicCallableClass = "wpv",
            sonicCallMethod = "call",
            sonicXatuField = "i",
            sonicAtlasField = "j"
        )

        DialerFlagStoreCache.write(dir, fp, descriptors)

        assertEquals(descriptors, DialerFlagStoreCache.read(dir, fp))
        assertNull(DialerFlagStoreCache.read(dir, "2|/data/app/dialer/base.apk|12345|99999"))
    }

    @Test
    fun `handles zero-arg proto method cleanly`() {
        val dir = tempFolder.newFolder("cache_empty_params")
        val fp = "1|apk|1|2"
        val descriptors = DialerFlagStoreDescriptors(
            flagValueHolderClass = "com.example.Holder",
            protoMethodName = "getProto",
            protoMethodParamTypes = emptyList(),
            flagDataStoreClasses = listOf("asmi")
        )

        DialerFlagStoreCache.write(dir, fp, descriptors)

        assertEquals(descriptors, DialerFlagStoreCache.read(dir, fp))
    }

}
