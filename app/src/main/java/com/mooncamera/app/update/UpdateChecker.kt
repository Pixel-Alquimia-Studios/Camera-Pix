package com.mooncamera.app.update

import android.os.Build
import android.util.Log
import com.mooncamera.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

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
 * Outcome of an update check. [Error] carries a human-readable message so the UI can show the
 * real cause ("Sin conexión a internet", "Error HTTP 403"…) instead of pretending the app is
 * up to date.
 */
sealed class UpdateCheckResult {
    data class UpdateAvailable(val info: UpdateInfo) : UpdateCheckResult()
    data object UpToDate : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * Update checker against GitHub Releases (no external dependencies).
 *
 * Queries `releases/latest` on [RELEASES_API_URL] using HttpURLConnection on Dispatchers.IO with
 * the mandatory GitHub API headers (User-Agent + Accept), compares [BuildConfig.VERSION_NAME]
 * against the release `tag_name` (stripping the "v"/"V" prefix) and extracts the `.apk` asset
 * download URL (falling back to the release `html_url`). Network errors, HTTP failures and parse
 * errors are surfaced as [UpdateCheckResult.Error] with a readable message — never swallowed.
 */
object UpdateChecker {

    private const val TAG = "UpdateChecker"

    private const val RELEASES_API_URL =
        "https://api.github.com/repos/Pixel-Alquimia-Studios/Camera-Pix/releases/latest"
    private const val REPO_URL = "https://github.com/Pixel-Alquimia-Studios/Camera-Pix/releases/latest"

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000

    /**
     * Runs the check. Never throws: any failure is returned as [UpdateCheckResult.Error].
     */
    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            fetchLatestRelease(currentVersion)
        } catch (e: Exception) {
            Log.d(TAG, "Update check failed: ${e.message}")
            UpdateCheckResult.Error(friendlyError(e))
        }
    }

    private fun fetchLatestRelease(currentVersion: String): UpdateCheckResult {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                // Mandatory GitHub API headers
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Camera-Pix-App")
            }

            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                val hint = when (code) {
                    403 -> " (límite de peticiones de la API de GitHub, reintenta en unos minutos)"
                    404 -> " (release no publicado todavía)"
                    else -> ""
                }
                return UpdateCheckResult.Error("Error HTTP $code$hint")
            }

            val payload = connection.inputStream.bufferedReader().use { it.readText() }
            val json = try {
                JSONObject(payload)
            } catch (e: JSONException) {
                return UpdateCheckResult.Error("Respuesta inválida de GitHub")
            }

            val tagName = json.optString("tag_name").trim()
            val latestVersion = tagName.removePrefix("v").removePrefix("V")
            if (latestVersion.isEmpty()) {
                return UpdateCheckResult.Error("Respuesta inválida de GitHub (sin tag_name)")
            }
            if (!isNewerVersion(latestVersion, currentVersion)) {
                return UpdateCheckResult.UpToDate
            }

            // Prefer the .apk asset; fall back to the release page if the asset is missing.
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
            val releaseUrl = json.optString("html_url", REPO_URL).ifBlank { REPO_URL }

            return UpdateCheckResult.UpdateAvailable(
                UpdateInfo(
                    latestVersion = latestVersion,
                    releaseNotes = json.optString("body").orEmpty().trim(),
                    apkUrl = apkUrl.ifBlank { releaseUrl },
                    releaseUrl = releaseUrl
                )
            )
        } catch (e: IOException) {
            return UpdateCheckResult.Error(friendlyError(e))
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Maps low-level failures to short, actionable Spanish messages.
     */
    private fun friendlyError(e: Exception): String = when (e) {
        is UnknownHostException -> "Sin conexión a internet"
        is SocketTimeoutException -> "Tiempo de espera agotado"
        is ConnectException -> "No se pudo conectar con GitHub"
        is SocketException -> "Conexión bloqueada (¿falta el permiso de INTERNET?)"
        is SSLException -> "Error de conexión segura (SSL)"
        else -> "Error de red: ${e.message ?: e.javaClass.simpleName}"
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
