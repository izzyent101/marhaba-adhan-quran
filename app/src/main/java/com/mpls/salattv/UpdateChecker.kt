package com.mpls.salattv

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Release discovery only. The system browser or app store handles installation. */
object UpdateChecker {
    private const val RELEASE_PAGE = "https://github.com/izzyent101/marhaba-adhan-quran/releases"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/izzyent101/marhaba-adhan-quran/releases/latest"

    var status by mutableStateOf("Checking for an update…")
        private set
    var busy by mutableStateOf(false)
        private set
    private var availableVersion by mutableStateOf<Int?>(null)
    val buttonLabel: String get() = if (updateReady) "View update" else "Check for update"
    val canAct: Boolean get() = !busy
    val updateReady: Boolean get() = availableVersion != null

    internal fun releaseVersion(tag: String): Int? = tag.toIntOrNull()?.takeIf { it > 0 }

    suspend fun checkForUpdate() {
        if (busy) return
        busy = true
        try {
            val latest = withContext(Dispatchers.IO) {
                val connection = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "MarhabaTV/${BuildConfig.VERSION_CODE}")
                }
                try {
                    check(connection.responseCode == 200)
                    val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    releaseVersion(release.getString("tag_name")) ?: error("Invalid release version")
                } finally {
                    connection.disconnect()
                }
            }
            availableVersion = latest.takeIf { it > BuildConfig.VERSION_CODE }
            status = if (updateReady) "Build $latest is available."
                else "Marhaba ${BuildConfig.VERSION_NAME} is up to date."
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            status = "Couldn’t check for updates. Try again in a moment."
        } finally {
            busy = false
        }
    }

    suspend fun updateAction(context: Context) {
        val version = availableVersion
        if (version == null) {
            status = "Checking for an update…"
            checkForUpdate()
            return
        }
        val url = "$RELEASE_PAGE/tag/$version"
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: android.content.ActivityNotFoundException) {
            status = "This TV has no browser. Open the Marhaba GitHub releases page on another device."
        }
    }
}
