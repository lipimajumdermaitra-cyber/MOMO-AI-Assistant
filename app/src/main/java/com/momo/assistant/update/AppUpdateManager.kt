package com.momo.assistant.update

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app OTA updater for MOMO AI Assistant.
 * Checks GitHub Releases for `lipimajumdermaitra-cyber/MOMO-AI-Assistant`,
 * downloads the latest APK automatically when enabled, and launches Android's
 * package installer (non-root Android requires user confirmation on the installer sheet).
 */
object AppUpdateManager {
    private const val PREFS_NAME = "momo_updater_v1"
    private const val KEY_AUTO_UPDATE = "auto_update_enabled"
    private const val KEY_LAST_CHECK = "last_checked_ms"
    private const val GITHUB_LATEST_RELEASE =
        "https://api.github.com/repos/lipimajumdermaitra-cyber/MOMO-AI-Assistant/releases/latest"
    private const val GITHUB_RELEASES_PAGE =
        "https://github.com/lipimajumdermaitra-cyber/MOMO-AI-Assistant/releases"

    data class UpdateInfo(
        val currentVersion: String,
        val latestVersion: String,
        val hasUpdate: Boolean,
        val releaseNotes: String,
        val apkDownloadUrl: String?,
        val htmlUrl: String
    )

    fun isAutoUpdateEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_UPDATE, true)

    fun setAutoUpdateEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_AUTO_UPDATE, enabled)
            .apply()
    }

    fun currentAppVersion(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName ?: "1.6.0"
    }.getOrDefault("1.6.0")

    fun isNewerVersion(current: String, latest: String): Boolean {
        val curParts = current.trim().removePrefix("v").split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val latParts = latest.trim().removePrefix("v").split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(curParts.size, latParts.size)
        for (i in 0 until maxLen) {
            val c = curParts.getOrElse(i) { 0 }
            val l = latParts.getOrElse(i) { 0 }
            if (l > c) return true
            if (l < c) return false
        }
        return false
    }

    suspend fun checkForUpdates(context: Context): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        val current = currentAppVersion(context)
        runCatching {
            val conn = (URL(GITHUB_LATEST_RELEASE).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MOMO-AI-Assistant/$current")
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putLong(KEY_LAST_CHECK, System.currentTimeMillis())
                .apply()

            if (code == 404) {
                return@runCatching UpdateInfo(
                    currentVersion = current,
                    latestVersion = current,
                    hasUpdate = false,
                    releaseNotes = "You are on the latest build (v$current). No newer GitHub release published yet.",
                    apkDownloadUrl = null,
                    htmlUrl = GITHUB_RELEASES_PAGE
                )
            }
            if (code !in 200..299) {
                throw IllegalStateException("Update check HTTP $code")
            }

            val json = JSONObject(body)
            val tag = json.optString("tag_name", current).removePrefix("v")
            val notes = json.optString("body", "").ifBlank { "New MOMO AI release available." }
            val htmlUrl = json.optString("html_url", GITHUB_RELEASES_PAGE)
            val assets = json.optJSONArray("assets")
            var apkUrl: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url").takeIf { it.startsWith("https://") }
                        break
                    }
                }
            }

            UpdateInfo(
                currentVersion = current,
                latestVersion = tag,
                hasUpdate = isNewerVersion(current, tag),
                releaseNotes = notes,
                apkDownloadUrl = apkUrl,
                htmlUrl = htmlUrl
            )
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        downloadUrl: String,
        onProgress: (Float) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!downloadUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Only HTTPS APK downloads are allowed."))
        }
        runCatching {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
            val outFile = File(dir, "momo-ai-update.apk")
            val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 45_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "MOMO-AI-Assistant")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("Download failed (HTTP $code)")
            }
            val totalBytes = conn.contentLengthLong.coerceAtLeast(1L)
            var downloaded = 0L
            conn.inputStream.use { input ->
                outFile.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
            conn.disconnect()

            withContext(Dispatchers.Main) {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
            "Downloaded ${outFile.name} — Android installer opened."
        }
    }
}
