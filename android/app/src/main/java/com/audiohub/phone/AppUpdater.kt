package com.audiohub.phone

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Checks GitHub Releases for newer Audio Hub Android APK versions, caches the verified APK
 * in filesDir/updates so reloads/restarts never re-download it, and opens Android's native
 * package installer via [ApkFileProvider]. Zero third-party dependencies.
 */
object AppUpdater {
    const val REPO_OWNER = "Samy335"
    const val REPO_NAME = "AudioHub"
    const val LATEST_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"
    private const val PREFS_NAME = "audiohub_updates"

    data class UpdateInfo(
        val tagName: String,
        val remoteVersionText: String,
        val currentVersionText: String,
        val releaseNotes: String,
        val releaseUrl: String,
        val assetName: String,
        val downloadUrl: String,
        val expectedSize: Long,
        val expectedSha256: String?,
        val isUpdateAvailable: Boolean,
        val isAlreadyDownloaded: Boolean = false
    )

    fun currentVersionName(context: Context): String = try {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.versionName ?: "2.3.3"
    } catch (_: Exception) {
        "2.3.3"
    }

    /** Returns true if the APK for [info] is already saved on disk and passes integrity checks. */
    fun isCachedUpdateReady(context: Context, info: UpdateInfo): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cachedTag = prefs.getString("cached_tag", "") ?: ""
        if (!cachedTag.equals(info.tagName, ignoreCase = true)) return false

        val file = ApkFileProvider.getUpdateFile(context)
        return isValidApk(file, info.expectedSize, info.expectedSha256)
    }

    private fun saveCachedMeta(context: Context, tagName: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("cached_tag", tagName)
            .apply()
    }

    private fun clearCachedUpdate(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove("cached_tag")
            .apply()
        try {
            val old = ApkFileProvider.getUpdateFile(context)
            if (old.exists()) old.delete()
        } catch (_: Exception) {
        }
    }

    /** Blocking network call: run from a background thread. */
    fun checkForUpdate(context: Context): UpdateInfo {
        val current = currentVersionName(context)
        val conn = (URL(LATEST_API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", "AudioHub-Android/$current")
            setRequestProperty("Accept", "application/vnd.github+json")
        }

        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("GitHub returned HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            val notes = json.optString("body", "").trim()
            val releaseUrl = json.optString("html_url", RELEASES_PAGE_URL).ifBlank { RELEASES_PAGE_URL }

            var assetName = ""
            var downloadUrl = ""
            var expectedSize = 0L
            var expectedSha256: String? = null

            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val name = a.optString("name", "")
                    if (!name.endsWith(".apk", ignoreCase = true)) continue
                    assetName = name
                    downloadUrl = a.optString("browser_download_url", "")
                    expectedSize = a.optLong("size", 0L)
                    val digest = a.optString("digest", "")
                    if (digest.startsWith("sha256:", ignoreCase = true)) {
                        expectedSha256 = digest.substring("sha256:".length).trim().lowercase()
                    }
                    if (name.contains("Audio", ignoreCase = true)) break
                }
            }

            val remoteClean = parseVersion(tagName)
            val currentClean = parseVersion(current)
            val isNewer = remoteClean != null && currentClean != null &&
                compareVersions(remoteClean, currentClean) > 0 &&
                downloadUrl.isNotBlank()

            val info = UpdateInfo(
                tagName = tagName.ifBlank { "v$current" },
                remoteVersionText = remoteClean?.joinToString(".") ?: tagName.removePrefix("v").removePrefix("V"),
                currentVersionText = current,
                releaseNotes = notes,
                releaseUrl = releaseUrl,
                assetName = assetName,
                downloadUrl = downloadUrl,
                expectedSize = expectedSize,
                expectedSha256 = expectedSha256,
                isUpdateAvailable = isNewer
            )

            if (!isNewer) {
                clearCachedUpdate(context)
                return info
            }

            val alreadyReady = isCachedUpdateReady(context, info)
            return info.copy(isAlreadyDownloaded = alreadyReady)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Returns the verified local APK if already downloaded for [info], otherwise downloads
     * and verifies it into filesDir/updates so reloads/restarts reuse it without re-downloading.
     */
    fun downloadApk(
        context: Context,
        info: UpdateInfo,
        onProgress: (percent: Int, status: String) -> Unit
    ): File {
        if (info.downloadUrl.isBlank()) {
            throw IllegalStateException("No APK asset found in the latest GitHub release.")
        }

        val target = ApkFileProvider.getUpdateFile(context)
        if (isCachedUpdateReady(context, info)) {
            onProgress(100, "Using downloaded ${info.tagName} APK...")
            return target
        }

        val part = File(target.parentFile, target.name + ".part")
        if (part.exists()) part.delete()

        onProgress(0, "Downloading ${info.tagName}...")

        var url = info.downloadUrl
        var redirects = 0
        var conn: HttpURLConnection? = null
        try {
            while (true) {
                val c = (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 12_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "AudioHub-Android/${info.currentVersionText}")
                }
                val code = c.responseCode
                if (code in listOf(301, 302, 303, 307, 308) && redirects < 6) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) throw IllegalStateException("Invalid redirect from GitHub.")
                    url = loc
                    redirects++
                    continue
                }
                conn = c
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP $code)")
                }
                break
            }

            val total = conn!!.contentLengthLong.takeIf { it > 0L } ?: info.expectedSize
            conn.inputStream.use { input ->
                FileOutputStream(part).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var received = 0L
                    var lastTick = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n <= 0) break
                        output.write(buffer, 0, n)
                        received += n
                        val now = SystemClock.uptimeMillis()
                        if (now - lastTick >= 80L || (total > 0L && received >= total)) {
                            lastTick = now
                            val pct = if (total > 0L) ((received * 100L) / total).toInt().coerceIn(0, 100) else 0
                            val mbDone = received / (1024.0 * 1024.0)
                            val label = if (total > 0L) {
                                val mbTotal = total / (1024.0 * 1024.0)
                                "Downloading ${info.tagName}... %.1f / %.1f MB".format(mbDone, mbTotal)
                            } else {
                                "Downloading ${info.tagName}... %.1f MB".format(mbDone)
                            }
                            onProgress(pct, label)
                        }
                    }
                    output.flush()
                }
            }
        } catch (e: Exception) {
            if (part.exists()) part.delete()
            throw e
        } finally {
            conn?.disconnect()
        }

        onProgress(100, "Verifying APK...")

        if (!isValidApk(part, info.expectedSize, info.expectedSha256)) {
            part.delete()
            throw IllegalStateException("Downloaded APK failed integrity check.")
        }

        if (target.exists()) target.delete()
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        saveCachedMeta(context, info.tagName)
        return target
    }

    private fun isValidApk(file: File, expectedSize: Long, expectedSha256: String?): Boolean {
        if (!file.exists() || file.length() < 100_000L) return false
        if (expectedSize > 0L && file.length() != expectedSize) return false

        // Verify ZIP/APK magic header ('PK')
        val magic = ByteArray(2)
        val readMagic = try { FileInputStream(file).use { it.read(magic) } } catch (_: Exception) { 0 }
        if (readMagic != 2 || magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte()) return false

        if (!expectedSha256.isNullOrBlank()) {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            val actualHex = md.digest().joinToString("") { "%02x".format(it) }
            if (!actualHex.equals(expectedSha256, ignoreCase = true)) return false
        }
        return true
    }

    fun canInstallPackages(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun launchInstaller(context: Context) {
        val uri = ApkFileProvider.getUpdateUri(context)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun parseVersion(raw: String): IntArray? {
        var clean = raw.trim()
        if (clean.startsWith("v", ignoreCase = true)) clean = clean.substring(1)
        val cut = clean.indexOfAny(charArrayOf('-', '+', ' '))
        if (cut > 0) clean = clean.substring(0, cut)
        if (clean.isEmpty()) return null
        val parts = clean.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.isEmpty()) return null
        return IntArray(3) { i -> parts.getOrElse(i) { 0 } }
    }

    private fun compareVersions(a: IntArray, b: IntArray): Int {
        for (i in 0 until 3) {
            val diff = a[i] - b[i]
            if (diff != 0) return diff
        }
        return 0
    }
}
