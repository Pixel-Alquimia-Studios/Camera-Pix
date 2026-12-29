package com.mooncamera.app.update

import android.os.Build
import android.util.Log
import com.mooncamera.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Describes a newer release available on GitHub.
 */
data class UpdateInfo(
    val latestVersion: String,
    val releaseNotes: String,
    val apkUrl: String,
    val releaseUrl: String
)

/**
 * Lightweight update checker against GitHub Releases (no external dependencies).
 *
 * Queries `releases/latest` on [RELEASES_API_URL] using HttpURLConnection on Dispatchers.IO,
 * compares [BuildConfig.VERSION_NAME] against the release `tag_name` and extracts the APK asset
 * download URL. Network errors, malformed payloads and 404s fail silently returning `null`
 * so callers never crash.
 */
object UpdateChecker {

    private const val TAG = "UpdateChecker"

    private const val RELEASES_API_URL =
        "https://api.github.com/repos/Pixel-Alquimia-Studios/Camera-Pix/releases/latest"
    private const val REPO_URL = "https://github.com/Pixel-Alquimia-Studios/Camera-Pix/releases/latest"

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000

    /**
     * Returns [UpdateInfo] when a newer release exists, or `null` when the device is already
     * up to date or the check could not be completed.
     */
    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching { fetchLatestRelease(currentVersion) }
            .onFailure { Log.d(TAG, "Update check skipped: ${it.message}") }
            .getOrNull()
    }

    private fun fetchLatestRelease(currentVersion: String): UpdateInfo? {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Camera-Pix-Android")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null

            val payload = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(payload)

            val tagName = json.optString("tag_name").trim()
            val latestVersion = tagName.removePrefix("v").removePrefix("V")
            if (latestVersion.isEmpty() || !isNewerVersion(latestVersion, currentVersion)) return null

            var apkUrl = ""
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val url = asset.optString("browser_download_url")
                    if (url.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = url
                        break
                    }
                }
            }

            return UpdateInfo(
                latestVersion = latestVersion,
                releaseNotes = json.optString("body").orEmpty().trim(),
                apkUrl = apkUrl,
                releaseUrl = json.optString("html_url", REPO_URL).ifBlank { REPO_URL }
            )
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Compares dotted numeric versions ("3.10.1" is newer than "3.9.0").
     * Non-numeric segments are treated as 0 and missing segments as 0, so the
     * comparison never throws on unusual tags.
     */
    fun isNewerVersion(candidate: String, current: String): Boolean {
        val candidateParts = parseVersion(candidate)
        val currentParts = parseVersion(current)
        for (i in 0 until maxOf(candidateParts.size, currentParts.size)) {
            val a = candidateParts.getOrElse(i) { 0 }
            val b = currentParts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun parseVersion(version: String): List<Int> {
        val core = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        return core.split('.').map { segment -> segment.filter(Char::isDigit).toIntOrNull() ?: 0 }
    }
}
