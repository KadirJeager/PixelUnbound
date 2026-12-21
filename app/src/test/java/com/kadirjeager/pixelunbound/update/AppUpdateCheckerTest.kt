package com.kadirjeager.pixelunbound.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun `isNewerVersion compares semantic versions numerically`() {
        assertTrue(AppUpdateChecker.isNewerVersion("1.0.5", "1.0.4"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.0.10", "1.0.2"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.1.0", "1.0.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("2.0.0", "1.9.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.0.5", "1.0.5-beta1"))

        assertFalse(AppUpdateChecker.isNewerVersion("1.0.5", "1.0.5"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.0.5", "1.0.5"))
        assertFalse(AppUpdateChecker.isNewerVersion("1.0.4", "1.0.5"))
        assertFalse(AppUpdateChecker.isNewerVersion("1.0.5-beta1", "1.0.5"))
        assertFalse(AppUpdateChecker.isNewerVersion("not-a-version", "1.0.5"))
        assertFalse(AppUpdateChecker.isNewerVersion("", "1.0.5"))
    }

    @Test
    fun `parseLatestRelease returns update with APK asset when remote is newer`() {
        val json = """
            {
              "tag_name": "v1.0.6",
              "html_url": "https://github.com/KadirJeager/PixelUnbound/releases/tag/v1.0.6",
              "body": "Fixes Dialer 251\r\nAdds update checker",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/KadirJeager/PixelUnbound/releases/download/v1.0.6/checksums.txt"
                },
                {
                  "name": "PixelUnbound-v1.0.6.apk",
                  "browser_download_url": "https://github.com/KadirJeager/PixelUnbound/releases/download/v1.0.6/PixelUnbound-v1.0.6.apk"
                }
              ]
            }
        """.trimIndent()

        val update = AppUpdateChecker.parseLatestRelease(json, "1.0.5")
        assertNotNull(update)
        assertEquals("1.0.6", update!!.versionName)
        assertEquals("v1.0.6", update.tagName)
        assertEquals("Fixes Dialer 251\nAdds update checker", update.releaseNotes)
        assertEquals(
            "https://github.com/KadirJeager/PixelUnbound/releases/download/v1.0.6/PixelUnbound-v1.0.6.apk",
            update.apkDownloadUrl
        )
        assertEquals(update.apkDownloadUrl, update.preferredDownloadUrl)
    }

    @Test
    fun `parseLatestRelease ignores same version, older version, drafts, and prereleases`() {
        val same = """{"tag_name":"v1.0.5","html_url":"https://github.com/x/y","draft":false,"prerelease":false}"""
        val older = """{"tag_name":"v1.0.4","html_url":"https://github.com/x/y","draft":false,"prerelease":false}"""
        val draft = """{"tag_name":"v1.0.6","html_url":"https://github.com/x/y","draft":true,"prerelease":false}"""
        val prerelease = """{"tag_name":"v1.0.6","html_url":"https://github.com/x/y","draft":false,"prerelease":true}"""

        assertNull(AppUpdateChecker.parseLatestRelease(same, "1.0.5"))
        assertNull(AppUpdateChecker.parseLatestRelease(older, "1.0.5"))
        assertNull(AppUpdateChecker.parseLatestRelease(draft, "1.0.5"))
        assertNull(AppUpdateChecker.parseLatestRelease(prerelease, "1.0.5"))
        assertNull(AppUpdateChecker.parseLatestRelease("{invalid", "1.0.5"))
    }

    @Test
    fun `parseLatestRelease falls back to release URL when no APK asset is attached`() {
        val json = """
            {
              "tag_name": "v1.0.6",
              "html_url": "https://github.com/KadirJeager/PixelUnbound/releases/tag/v1.0.6",
              "body": "",
              "draft": false,
              "prerelease": false,
              "assets": []
            }
        """.trimIndent()

        val update = AppUpdateChecker.parseLatestRelease(json, "1.0.5")
        assertNotNull(update)
        assertNull(update!!.apkDownloadUrl)
        assertEquals(update.releaseUrl, update.preferredDownloadUrl)
    }

}
