package com.mpls.salattv

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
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
    private var approval by mutableStateOf<Intent?>(null)
    private var activeSession by mutableStateOf<Int?>(null)

    val buttonLabel: String
        get() = when {
            approval != null -> "Continue installation"
            needsPermission -> "Allow app updates"
            activeSession != null -> "Waiting for Android…"
            pendingVersion > 0 -> "Install update"
            else -> "Check for update"
        }
    val canAct: Boolean get() = !busy && (activeSession == null || approval != null)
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
            if (activeSession != null || pendingApk?.isFile == true) return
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
                val finalFile = File(context.cacheDir, "marhaba-update-${update.version}.apk")
                val partial = File(context.cacheDir, "marhaba-update-partial.apk")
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
        val cached = context.cacheDir.listFiles().orEmpty().mapNotNull { file ->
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
        if (pendingVersion == 0 || activeSession != null) return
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
        approval?.let { confirmation ->
            try {
                context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                status = "Approve the update in Android’s installer."
            } catch (e: Exception) {
                status = "Could not open Android’s installer: ${e.message.orEmpty()}"
            }
            return
        }
        refreshInstallPermission(context)
        val apk = pendingApk
        when {
            needsPermission -> openInstallPermission(context)
            apk?.isFile == true -> stageInstall(context, apk)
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

    private suspend fun stageInstall(context: Context, apk: File) {
        busy = true
        status = "Preparing build $pendingVersion in Android’s installer…"
        val installer = context.packageManager.packageInstaller
        var sessionId: Int? = null
        var committed = false
        try {
            // Discard this app's abandoned update sessions from earlier process runs.
            withContext(Dispatchers.IO) {
                installer.mySessions.filter { it.appPackageName == context.packageName }.forEach {
                    runCatching { installer.abandonSession(it.sessionId) }
                }
            }
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apk.length())
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
            val id = installer.createSession(params)
            sessionId = id
            activeSession = id
            withContext(Dispatchers.IO) {
                installer.openSession(id).use { session ->
                    session.openWrite("base.apk", 0, apk.length()).use { output ->
                        apk.inputStream().use { it.copyTo(output) }
                        session.fsync(output)
                    }
                    val receiver = Intent(context, UpdateInstallReceiver::class.java)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    val callback = PendingIntent.getBroadcast(context, id, receiver, flags)
                    session.commit(callback.intentSender)
                    committed = true
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = "Update downloaded. Android could not prepare installation: ${e.message.orEmpty()}"
        } finally {
            if (!committed) {
                sessionId?.let { runCatching { installer.abandonSession(it) } }
                activeSession = null
            }
            busy = false
        }
    }

    internal fun onInstallResult(intent: Intent) {
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (id != activeSession) return
        val result = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (result == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            approval = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            if (approval != null) {
                status = "Build $pendingVersion is downloaded. Select Continue installation."
                return
            }
        }
        approval = null
        activeSession = null
        val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            ?.replace(Regex("[\\r\\n]+"), " ")?.take(240)?.takeIf { it.isNotBlank() }
        status = when {
            result == PackageInstaller.STATUS_SUCCESS -> "Update installed."
            detail?.contains("INSTALL_FAILED_VERIFICATION_FAILURE") == true ->
                "Update downloaded. Android’s security check blocked installation."
            result == PackageInstaller.STATUS_FAILURE_ABORTED -> "Update downloaded. Android stopped or canceled installation."
            result == PackageInstaller.STATUS_FAILURE_BLOCKED -> "Update downloaded. Android blocked installation."
            result == PackageInstaller.STATUS_FAILURE_STORAGE -> "Update downloaded. Free up space on this device and try again."
            result == PackageInstaller.STATUS_FAILURE_CONFLICT -> "Update downloaded. Android found a conflict with the installed app."
            else -> "Update downloaded. Android could not install it."
        }
        if (detail != null && result != PackageInstaller.STATUS_SUCCESS) status += " $detail"
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        UpdateChecker.onInstallResult(intent)
    }
}
