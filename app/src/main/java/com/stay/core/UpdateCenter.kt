package com.stay.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class ReleaseInfo(
    val tag: String,
    val title: String,
    val body: String,
    val publishedAt: String,
    val htmlUrl: String,
)

enum class UpdateCheckResult {
    UPDATE_FOUND,
    UP_TO_DATE,
    FAILED,
}

object UpdateCenter {

    private const val API_BASE = "https://api.github.com/repos/diyiqiuye/Stay"
    private const val CACHE_PREFS = "stay_update_cache"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_LATEST = "latest_json"
    private const val KEY_HISTORY = "history_json"
    private const val KEY_ETAG = "latest_etag"
    private const val CHECK_INTERVAL_MS = 60 * 60 * 1000L
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    private val main = Handler(Looper.getMainLooper())

    var hasUpdate by mutableStateOf(false)
        private set
    var latestRelease by mutableStateOf<ReleaseInfo?>(null)
        private set
    var history by mutableStateOf<List<ReleaseInfo>>(emptyList())
        private set
    var checking by mutableStateOf(false)
        private set
    var historyLoading by mutableStateOf(false)
        private set
    var historyError by mutableStateOf(false)
        private set

    private fun cache(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)

    fun init(context: Context) {
        val prefs = cache(context)
        val current = currentVersionName(context)
        prefs.getString(KEY_LATEST, null)?.let { raw ->
            runCatching {
                val release = parseRelease(JSONObject(raw))
                latestRelease = release
                hasUpdate = isNewer(release.tag, current)
            }
        }
        prefs.getString(KEY_HISTORY, null)?.let { raw ->
            runCatching {
                history = parseReleaseArray(JSONArray(raw))
            }
        }
    }

    fun currentVersionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    }.getOrDefault("?")

    fun currentVersionCode(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    }.getOrDefault(0L)

    fun checkAuto(context: Context) {
        val app = context.applicationContext
        val prefs = cache(app)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        if (now - last < CHECK_INTERVAL_MS) return
        if (checking) return
        fetchLatest(app, prefs.getString(KEY_ETAG, null)) { }
    }

    fun checkManual(context: Context, onDone: (UpdateCheckResult) -> Unit) {
        val app = context.applicationContext
        if (checking) {
            onDone(UpdateCheckResult.FAILED)
            return
        }
        fetchLatest(app, cache(app).getString(KEY_ETAG, null), onDone)
    }

    private fun fetchLatest(
        context: Context,
        etag: String?,
        onDone: (UpdateCheckResult) -> Unit,
    ) {
        checking = true
        val prefs = cache(context)
        val startedAt = System.currentTimeMillis()
        prefs.edit().putLong(KEY_LAST_CHECK, startedAt).apply()
        val current = currentVersionName(context)
        val hadUpdate = hasUpdate
        Thread({
            var outcome = UpdateCheckResult.FAILED
            var release: ReleaseInfo? = null
            var raw: String? = null
            var newEtag: String? = null
            var code = -1
            var conn: HttpURLConnection? = null
            try {
                conn = open("$API_BASE/releases/latest", etag)
                code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    outcome = if (hadUpdate) UpdateCheckResult.UPDATE_FOUND else UpdateCheckResult.UP_TO_DATE
                } else if (code in 200..299) {
                    raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    release = parseRelease(JSONObject(raw))
                    newEtag = conn.getHeaderField("ETag")
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { conn?.disconnect() }
            }
            if (release != null && raw != null) {
                val found = isNewer(release.tag, current)
                val editor = prefs.edit()
                editor.putString(KEY_LATEST, raw)
                if (!newEtag.isNullOrBlank()) editor.putString(KEY_ETAG, newEtag)
                editor.apply()
                outcome = if (found) UpdateCheckResult.UPDATE_FOUND else UpdateCheckResult.UP_TO_DATE
                val finalRelease = release
                main.post {
                    latestRelease = finalRelease
                    hasUpdate = found
                    checking = false
                    onDone(outcome)
                }
            } else {
                val finalOutcome = outcome
                main.post {
                    checking = false
                    onDone(finalOutcome)
                }
            }
        }, "StayUpdateCheck").apply {
            isDaemon = true
            start()
        }
    }

    fun refreshHistory(context: Context, force: Boolean = true) {
        val app = context.applicationContext
        if (historyLoading) return
        if (!force && history.isNotEmpty()) return
        historyLoading = true
        historyError = false
        Thread({
            var list: List<ReleaseInfo>? = null
            var conn: HttpURLConnection? = null
            try {
                conn = open("$API_BASE/releases?per_page=30", null)
                if (conn.responseCode in 200..299) {
                    val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    list = parseReleaseArray(JSONArray(raw))
                    cache(app).edit().putString(KEY_HISTORY, raw).apply()
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { conn?.disconnect() }
            }
            val finalList = list
            main.post {
                historyLoading = false
                if (finalList != null) {
                    history = finalList
                    historyError = false
                } else {
                    historyError = history.isEmpty()
                }
            }
        }, "StayUpdateHistory").apply {
            isDaemon = true
            start()
        }
    }

    private fun open(url: String, etag: String?): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "Stay-Android")
        if (!etag.isNullOrBlank()) conn.setRequestProperty("If-None-Match", etag)
        return conn
    }

    private fun parseReleaseArray(arr: JSONArray): List<ReleaseInfo> {
        val out = ArrayList<ReleaseInfo>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            out.add(parseRelease(obj))
        }
        return out
    }

    private fun parseRelease(obj: JSONObject): ReleaseInfo {
        val tag = obj.optString("tag_name")
        return ReleaseInfo(
            tag = tag,
            title = obj.optString("name").takeIf { it.isNotBlank() } ?: tag,
            body = obj.optString("body"),
            publishedAt = obj.optString("published_at"),
            htmlUrl = obj.optString("html_url"),
        )
    }

    fun isNewer(candidate: String, current: String): Boolean {
        val a = versionParts(candidate)
        val b = versionParts(current)
        if (a.isEmpty() || b.isEmpty()) return false
        val count = maxOf(a.size, b.size)
        for (i in 0 until count) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun versionParts(value: String): List<Int> =
        value.trim().removePrefix("v").removePrefix("V").split('.', '-', '_')
            .mapNotNull { part -> part.takeWhile { it.isDigit() }.toIntOrNull() }

    fun formatDate(iso: String): String {
        if (iso.isBlank()) return ""
        return runCatching {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            parser.timeZone = TimeZone.getTimeZone("UTC")
            val date = parser.parse(iso) ?: return iso.take(10)
            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(date)
        }.getOrElse { iso.take(10) }
    }
}
