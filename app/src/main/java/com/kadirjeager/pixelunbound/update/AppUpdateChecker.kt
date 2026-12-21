package com.kadirjeager.pixelunbound.update

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.kadirjeager.pixelunbound.BuildConfig
import java.net.HttpURLConnection
import java.net.URL

/**
 * Metadata for an available GitHub release newer than the currently installed build.
 */
data class AppUpdate(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?
) {
    /** Direct APK asset URL if attached, otherwise the GitHub release page URL. */
    val preferredDownloadUrl: String
        get() = apkDownloadUrl ?: releaseUrl
}

/**
 * Checks GitHub Releases (`KadirJeager/PixelUnbound`) for newer stable versions using the
 * platform [HttpURLConnection] and Gson (no additional network libraries required).
 */
object AppUpdateChecker {

    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/KadirJeager/PixelUnbound/releases/latest"
    const val RELEASES_PAGE_URL =
        "https://github.com/KadirJeager/PixelUnbound/releases"

    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 5_000
    private const val MAX_NOTES_LENGTH = 800

    private val gson = Gson()

    private class ReleasePayload(
        @SerializedName("tag_name") val tagName: String? = null,
        @SerializedName("html_url") val htmlUrl: String? = null,
        @SerializedName("body") val body: String? = null,
        @SerializedName("draft") val draft: Boolean = false,
        @SerializedName("prerelease") val prerelease: Boolean = false,
        @SerializedName("assets") val assets: List<AssetPayload>? = null
    )

    private class AssetPayload(
        @SerializedName("name") val name: String? = null,
        @SerializedName("browser_download_url") val downloadUrl: String? = null
    )

    /**
     * Fetches the latest GitHub release and returns an [AppUpdate] if a newer stable release exists,
     * `null` if the app is already up to date, or throws on network/HTTP errors.
     */
    fun fetchLatest(
        currentVersion: String = BuildConfig.VERSION_NAME,
        endpoint: String = LATEST_RELEASE_API_URL
    ): AppUpdate? {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "PixelUnbound/$currentVersion")
        }
        return try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("GitHub API returned HTTP $code")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseLatestRelease(body, currentVersion)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Parses a GitHub Releases `/releases/latest` JSON payload and returns an [AppUpdate] only when
     * the release is published, non-prerelease, and strictly newer than [currentVersion].
     */
    fun parseLatestRelease(json: String, currentVersion: String): AppUpdate? {
        val payload = runCatching { gson.fromJson(json, ReleasePayload::class.java) }.getOrNull()
            ?: return null
        if (payload.draft || payload.prerelease) return null
        val rawTag = payload.tagName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val versionName = normalizeVersion(rawTag)
        if (!isNewerVersion(versionName, currentVersion)) return null

        val releaseUrl = payload.htmlUrl?.trim()?.takeIf {
            it.startsWith("https://", ignoreCase = true)
        } ?: "$RELEASES_PAGE_URL/tag/$rawTag"

        val apkUrl = payload.assets
            .orEmpty()
            .firstOrNull { asset ->
                val name = asset.name?.trim().orEmpty()
                val url = asset.downloadUrl?.trim().orEmpty()
                name.endsWith(".apk", ignoreCase = true) &&
                    url.startsWith("https://", ignoreCase = true)
            }
            ?.downloadUrl
            ?.trim()

        val notes = payload.body
            .orEmpty()
            .replace("\r\n", "\n")
            .trim()
            .let { text ->
                if (text.length <= MAX_NOTES_LENGTH) text
                else text.take(MAX_NOTES_LENGTH).trimEnd() + "…"
            }

        return AppUpdate(
            versionName = versionName,
            tagName = rawTag,
            releaseNotes = notes,
            releaseUrl = releaseUrl,
            apkDownloadUrl = apkUrl
        )
    }

    /** Strips a leading `v` or `V` prefix from a version tag (e.g. `v1.0.5` -> `1.0.5`). */
    fun normalizeVersion(version: String): String =
        version.trim().removePrefix("v").removePrefix("V")

    /**
     * Returns `true` when [remote] represents a strictly newer semantic version than [current].
     *
     * Numeric core segments (`major.minor.patch...`) are compared numerically. If numeric cores
     * match, a stable release (`1.0.5`) is considered newer than a pre-release (`1.0.5-beta1`).
     */
    fun isNewerVersion(remote: String, current: String): Boolean {
        val r = parseVersion(remote) ?: return false
        val c = parseVersion(current) ?: return false
        val maxLen = maxOf(r.numbers.size, c.numbers.size)
        for (i in 0 until maxLen) {
            val rv = r.numbers.getOrElse(i) { 0 }
            val cv = c.numbers.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return when {
            r.qualifier == null && c.qualifier != null -> true
            r.qualifier != null && c.qualifier == null -> false
            r.qualifier != null && c.qualifier != null -> r.qualifier > c.qualifier
            else -> false
        }
    }

    private data class ParsedVersion(val numbers: List<Int>, val qualifier: String?)

    private fun parseVersion(raw: String): ParsedVersion? {
        val cleaned = normalizeVersion(raw).substringBefore('+')
        if (cleaned.isBlank()) return null
        val dashIndex = cleaned.indexOf('-')
        val core = if (dashIndex >= 0) cleaned.substring(0, dashIndex) else cleaned
        val qualifier = if (dashIndex >= 0) {
            cleaned.substring(dashIndex + 1).takeIf { it.isNotBlank() }
        } else {
            null
        }
        val parts = core.split('.')
        if (parts.isEmpty()) return null
        val numbers = parts.map { it.toIntOrNull() ?: return null }
        return ParsedVersion(numbers, qualifier)
    }

}
