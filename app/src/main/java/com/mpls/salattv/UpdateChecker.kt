package com.mpls.salattv

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Downloads are automatic; Android still controls approval of app installation. */
object UpdateChecker {
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/izzyent101/marhaba-adhan-quran/releases/latest"
    var status by mutableStateOf("Updates check automatically every 15 minutes.")
        private set
    var busy by mutableStateOf(false)
        private set
    var needsPermission by mutableStateOf(false)
        private set
    private val lock = Mutex()
    private var pendingApk: File? = null
    private var pendingVersion by mutableStateOf(0)

    val buttonLabel: String
        get() = when {
            needsPermission -> "Allow app updates"
            pendingVersion > 0 -> "Install update"
            else -> "Check for update"
        }
    val canAct: Boolean get() = !busy
    val updateReady: Boolean get() = pendingVersion > 0

    internal fun releaseVersion(tag: String): Int? = tag.toIntOrNull()?.takeIf { it > 0 }

    private data class Update(val version: Int, val url: String, val size: Long)

    private fun request(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000
        readTimeout = 60_000
        useCaches = false
        setRequestProperty("User-Agent", "MarhabaTV/${BuildConfig.VERSION_CODE}")
        setRequestProperty("Accept", "application/vnd.github+json")
    }

    suspend fun checkForUpdate(context: Context) {
        if (!lock.tryLock()) return
        busy = true
        try {
            if (pendingApk?.isFile == true) return
            pendingApk = null
            pendingVersion = 0
            needsPermission = false
            val cached = withContext(Dispatchers.IO) { restoreCachedUpdate(context) }
            if (cached != null) {
                markReady(context, cached.first, cached.second)
                return
            }
            status = "Checking for an update…"
            val update = withContext(Dispatchers.IO) {
                val conn = request(LATEST_RELEASE_API)
                val json = try {
                    check(conn.responseCode in 200..299) { "Update server returned HTTP ${conn.responseCode}" }
                    JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                } finally { conn.disconnect() }
                val version = releaseVersion(json.optString("tag_name"))
                    ?: error("The latest release does not have a valid app version")
                if (version <= BuildConfig.VERSION_CODE) return@withContext null
                val assets = json.getJSONArray("assets")
                val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name") == "app-debug.apk" }
                    ?: error("The release APK is not available yet")
                val url = apk.getString("browser_download_url")
                check(url.startsWith("https://github.com/izzyent101/marhaba-adhan-quran/releases/download/")) { "Unexpected update download address" }
                Update(version, url, apk.getLong("size"))
            }
            if (update == null) {
                status = "Marhaba ${BuildConfig.VERSION_NAME} is up to date (build ${BuildConfig.VERSION_CODE})."
                needsPermission = false
                return
            }
            status = "Downloading build ${update.version}…"
            val apk = withContext(Dispatchers.IO) {
                val finalFile = File(updateDir(context), "marhaba-update-${update.version}.apk")
                val partial = File(updateDir(context), "marhaba-update-partial.apk")
                try {
                    val conn = request(update.url).apply { setRequestProperty("Accept", "application/octet-stream") }
                    try {
                        check(conn.responseCode in 200..299) { "Download returned HTTP ${conn.responseCode}" }
                        conn.inputStream.use { input -> partial.outputStream().use { input.copyTo(it) } }
                    } finally { conn.disconnect() }
                    check(partial.length() == update.size && update.size > 0) { "Incomplete download" }
                    verifyUpdate(context, partial, update.version)
                    check(partial.renameTo(finalFile)) { "Could not save the update" }
                    finalFile
                } finally { partial.delete() }
            }
            markReady(context, apk, update.version)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = "Update download not completed: ${e.message ?: "check the internet connection"}. Use Check for update to retry."
        } finally {
            busy = false
            lock.unlock()
        }
    }

    private fun restoreCachedUpdate(context: Context): Pair<File, Int>? {
        val cached = updateDir(context).listFiles().orEmpty().mapNotNull { file ->
            val version = Regex("marhaba-update-([0-9]+)\\.apk").matchEntire(file.name)
                ?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
            file to version
        }.sortedByDescending { it.second }
        for ((file, version) in cached) {
            if (version > BuildConfig.VERSION_CODE && runCatching { verifyUpdate(context, file, version) }.isSuccess) {
                return file to version
            }
            file.delete()
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun verifyUpdate(context: Context, file: File, version: Int) {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = checkNotNull(manager.getPackageArchiveInfo(file.absolutePath, flags)) { "Could not read the downloaded APK" }
        check(archive.packageName == context.packageName) { "Downloaded file is not the Marhaba app" }
        val actualVersion = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        check(actualVersion == version.toLong()) { "Downloaded app version does not match the release" }

        fun signers(info: PackageInfo) = (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners
            else info.signatures).orEmpty().toSet()
        val installed = manager.getPackageInfo(context.packageName, flags)
        val installedSigners = signers(installed)
        check(installedSigners.isNotEmpty() && signers(archive) == installedSigners) {
            "This update uses a different signing key than the installed app"
        }
    }

    private fun markReady(context: Context, apk: File, version: Int) {
        pendingApk = apk
        pendingVersion = version
        refreshInstallPermission(context)
    }

    fun refreshInstallPermission(context: Context) {
        if (pendingVersion == 0) return
        val wasBlocked = needsPermission
        needsPermission = Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()
        if (needsPermission) {
            status = "Build $pendingVersion is downloaded. Allow Marhaba to install updates in Android Settings."
        } else if (wasBlocked || busy) {
            status = "Build $pendingVersion downloaded and verified. Select Install update."
        }
    }

    suspend fun updateAction(context: Context) {
        if (!canAct) return
        refreshInstallPermission(context)
        val apk = pendingApk
        when {
            needsPermission -> openInstallPermission(context)
            apk?.isFile == true -> openInstaller(context, apk)
            else -> checkForUpdate(context)
        }
    }

    private fun openInstallPermission(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            status = "Open Android Settings → Apps → Special access → Install unknown apps, then allow Marhaba."
        }
    }

    private fun updateDir(context: Context) = File(context.cacheDir, "updates").apply { mkdirs() }

    private fun openInstaller(context: Context, apk: File) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
            val install = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(install)
            status = "Confirm the update in Android’s installer."
        } catch (error: Exception) {
            status = "Couldn’t open Android’s installer. ${error.localizedMessage.orEmpty()}"
        }
    }
}
