package com.example.stickerbridge

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Fetches update.json from the GitHub raw main branch link on app open.
 * Shows nothing on no internet or invalid JSON. Update pop-up always takes priority
 * over announcements and the support pop-up.
 */
object UpdateChecker {
    private const val PREFS = "stickit_updates"
    private const val KEY_SEEN_ANNOUNCEMENT = "seen_announcement_id"

    sealed class CheckResult {
        object None : CheckResult()
        data class UpdateAvailable(val versionName: String, val message: String, val url: String) : CheckResult()
        data class Announcement(val id: String, val message: String) : CheckResult()
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun installedVersionCode(context: Context): Long {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        } catch (_: Exception) {
            1L
        }
    }

    fun installedVersionName(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "2.0.0"
        } catch (_: Exception) {
            "2.0.0"
        }
    }

    fun markAnnouncementSeen(context: Context, id: String) {
        if (id.isNotBlank()) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SEEN_ANNOUNCEMENT, id)
                .apply()
        }
    }

    private fun seenAnnouncement(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SEEN_ANNOUNCEMENT, "") ?: ""

    fun check(context: Context, ignoreSeenAnnouncement: Boolean = false, onResult: (CheckResult) -> Unit) {
        val urlString = context.getString(R.string.update_json_url).trim()
        if (urlString.isEmpty()) {
            mainHandler.post { onResult(CheckResult.None) }
            return
        }
        val appContext = context.applicationContext
        val currentCode = installedVersionCode(appContext)
        val seenId = seenAnnouncement(appContext)

        executor.execute {
            val result = try {
                val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    requestMethod = "GET"
                    setRequestProperty("Cache-Control", "no-cache")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    CheckResult.None
                } else {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()
                    parse(body, currentCode, seenId, ignoreSeenAnnouncement)
                }
            } catch (_: Exception) {
                CheckResult.None
            }
            mainHandler.post { onResult(result) }
        }
    }

    private fun parse(
        raw: String,
        currentCode: Long,
        seenId: String,
        ignoreSeenAnnouncement: Boolean
    ): CheckResult {
        val json = JSONObject(raw)
        val remoteCode = json.optLong("versionCode", 0L)
        if (remoteCode > currentCode) {
            val versionName = json.optString("versionName", "New version")
            val message = json.optString("message", "A new version of Stickit is available.")
            val url = json.optString("url", "https://github.com/xivisizvm/Stickit/releases/latest")
            if (url.isNotBlank()) {
                return CheckResult.UpdateAvailable(versionName, message, url)
            }
        }

        val ann = json.optJSONObject("announcement")
        if (ann != null) {
            val id = ann.optString("id", "").trim()
            val message = ann.optString("message", "").trim()
            if (id.isNotEmpty() && message.isNotEmpty() && (ignoreSeenAnnouncement || id != seenId)) {
                return CheckResult.Announcement(id, message)
            }
        }
        return CheckResult.None
    }
}
