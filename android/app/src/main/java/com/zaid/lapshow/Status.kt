package com.zaid.lapshow

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** One reading of the laptop, as the agent last wrote it. */
data class Status(
    val at: Long,
    val host: String,
    val platform: String,
    val uptimeSec: Long,
    val locked: Boolean,
    val cpuLoad: Double?,
    val cores: Int?,
    val tempC: Double?,
    val ramUsedGb: Double?,
    val ramTotalGb: Double?,
    val ramPct: Int?,
    val battPct: Int?,
    val battCharging: Boolean,
    val battOnAc: Boolean,
    val battMinutesLeft: Int?,
    val diskFreeGb: Double?,
    val diskTotalGb: Double?,
    val diskPct: Int?,
    val netIface: String?,
    val netIp: String?,
    val gpu: String?,
    val gpuTempC: Double?,
    val gpuUtilPct: Int?,
    val gpuWatts: Double?,
    val fans: Fans?,
    val topProcesses: List<Proc>,
    val lastCommand: CommandResult?,
) {
    /** The agent pushes every minute, so nothing newer than ~3 min means the laptop is away. */
    fun isAwake(now: Long = System.currentTimeMillis()) = now - at < 3 * 60_000L
}

data class Proc(val name: String, val mb: Int, val cpu: Double, val pid: Int)

/** Fan speeds and mode, when the laptop exposes them. */
data class Fans(
    val mode: String?,
    val cpuRpm: Int?,
    val gpuRpm: Int?,
    val cpuDutyPct: Int?,
    val powerMode: String?,
) {
    val isMax get() = mode == "max"
}

/** What the laptop made of the last command the phone sent. */
data class CommandResult(val id: String, val ok: Boolean, val message: String)

object StatusStore {
    private const val PREFS = "lapshow"
    private const val KEY_GIST = "gistId"
    private const val KEY_OWNER = "owner"
    private const val KEY_TOKEN = "token"
    private const val KEY_CACHE = "cache"
    private const val KEY_CACHE_AT = "cacheAt"

    fun gistId(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_GIST, null)
            ?.trim()?.takeIf { it.isNotEmpty() }

    fun setGistId(ctx: Context, id: String) {
        // A new id means a different gist, so the cached owner and reading no longer apply.
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_GIST, id.trim())
            .remove(KEY_OWNER)
            .remove(KEY_CACHE)
            .remove(KEY_CACHE_AT)
            .apply()
    }

    // --- control ------------------------------------------------------------
    // Reading needs nothing. Writing a command into the gist needs a GitHub token
    // with the `gist` scope, which stays on the phone and never goes in the repo.

    fun token(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TOKEN, null)
            ?.trim()?.takeIf { it.isNotEmpty() }

    fun setToken(ctx: Context, value: String) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (value.isBlank()) prefs.remove(KEY_TOKEN) else prefs.putString(KEY_TOKEN, value.trim())
        prefs.apply()
    }

    fun canControl(ctx: Context) = token(ctx) != null

    /**
     * Ask the laptop to end a process. Blocking.
     *
     * Returns the command id; the agent reports the outcome in the next reading's
     * `lastCommand`, so the caller watches for that id to come back.
     */
    fun sendKill(ctx: Context, proc: Proc): Result<String> =
        send(ctx) { it.put("action", "kill").put("pid", proc.pid).put("name", proc.name) }

    /**
     * Ask the laptop to take a reading now rather than waiting for its next push.
     * Without this a refresh only re-reads whatever the laptop last wrote.
     */
    fun requestRefresh(ctx: Context): Result<String> = send(ctx) { it.put("action", "refresh") }

    /**
     * Lock the laptop's session. There is deliberately no unlock: Windows will not
     * release a locked session without the password, and nothing can change that.
     */
    fun sendLock(ctx: Context): Result<String> = send(ctx) { it.put("action", "lock") }

    /** Only auto and max — the vendor DLL's custom-curve path writes raw firmware tables. */
    fun sendFanMode(ctx: Context, mode: String): Result<String> =
        send(ctx) { it.put("action", "fan").put("mode", mode) }

    private fun send(ctx: Context, fill: (JSONObject) -> JSONObject): Result<String> {
        val id = gistId(ctx) ?: return Result.failure(IllegalStateException("No gist id set"))
        val tok = token(ctx)
            ?: return Result.failure(IllegalStateException("Add a GitHub token in settings first"))
        val commandId = UUID.randomUUID().toString()
        val command = fill(JSONObject().put("id", commandId))
            .put("at", System.currentTimeMillis())
        return runCatching {
            val body = JSONObject().put(
                "files",
                JSONObject().put("command.json", JSONObject().put("content", command.toString())),
            )
            patch("https://api.github.com/gists/$id", tok, body.toString())
            commandId
        }
    }

    private fun patch(url: String, token: String, body: String) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            // Android's HttpURLConnection is OkHttp-backed and takes PATCH directly,
            // unlike the desktop JDK's.
            requestMethod = "PATCH"
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "lapshow-android")
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                error(if (code == 401 || code == 403) "Token rejected ($code)" else "HTTP $code $err")
            }
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    /** Last good reading, so the widget and a cold start have something to show at once. */
    fun cached(ctx: Context): Status? {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CACHE, null)
        return raw?.let { runCatching { parse(it) }.getOrNull() }
    }

    fun cachedAt(ctx: Context): Long =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_CACHE_AT, 0L)

    private fun cache(ctx: Context, raw: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_CACHE, raw)
            .putLong(KEY_CACHE_AT, System.currentTimeMillis())
            .apply()
    }

    /**
     * Blocking; call it off the main thread.
     *
     * Two routes. The raw gist URL has no rate limit, so routine polling goes there — but it
     * needs the owner's login, which the id alone doesn't give us. So the first fetch goes
     * through the API (60/hour unauthenticated, plenty for one call), learns the owner, and
     * every fetch after that uses the raw URL with a cache-buster.
     */
    fun fetch(ctx: Context): Result<Status> {
        val id = gistId(ctx) ?: return Result.failure(IllegalStateException("No gist id set yet"))
        val owner = owner(ctx)
        if (owner != null) {
            rawFetch(owner, id).onSuccess { content ->
                cache(ctx, content)
                return runCatching { parse(content) }
            }
            // Raw failed — the gist may have moved or the CDN is unhappy. Fall through to the API.
        }
        return runCatching {
            val body = get("https://api.github.com/gists/$id", json = true)
            val o = JSONObject(body)
            o.optJSONObject("owner")?.optString("login")?.takeIf { it.isNotEmpty() }
                ?.let { setOwner(ctx, it) }
            val content = o.getJSONObject("files").getJSONObject("status.json").getString("content")
            cache(ctx, content)
            parse(content)
        }
    }

    private fun rawFetch(owner: String, id: String): Result<String> = runCatching {
        val bust = System.currentTimeMillis()
        get("https://gist.githubusercontent.com/$owner/$id/raw/status.json?t=$bust", json = false)
    }

    private fun get(url: String, json: Boolean): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            if (json) setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "lapshow-android")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun owner(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_OWNER, null)

    private fun setOwner(ctx: Context, login: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_OWNER, login).apply()
    }

    fun parse(raw: String): Status {
        val o = JSONObject(raw)
        val cpu = o.optJSONObject("cpu")
        val mem = o.optJSONObject("memory")
        val bat = o.optJSONObject("battery")
        val disk = o.optJSONObject("disk")
        val net = o.optJSONObject("network")
        val procs = o.optJSONArray("topProcesses")
        return Status(
            at = parseIso(o.optString("at")),
            host = o.optString("host", "laptop"),
            platform = o.optString("platform", ""),
            uptimeSec = o.optLong("uptimeSec"),
            locked = o.optBoolean("locked", false),
            cpuLoad = cpu?.optDoubleOrNull("loadPct"),
            cores = cpu?.optIntOrNull("cores"),
            tempC = cpu?.optDoubleOrNull("tempC"),
            ramUsedGb = mem?.optDoubleOrNull("usedGb"),
            ramTotalGb = mem?.optDoubleOrNull("totalGb"),
            ramPct = mem?.optIntOrNull("usedPct"),
            battPct = bat?.optIntOrNull("pct"),
            battCharging = bat?.optBoolean("charging") ?: false,
            battOnAc = bat?.optBoolean("onAc") ?: false,
            battMinutesLeft = bat?.optIntOrNull("minutesLeft"),
            diskFreeGb = disk?.optDoubleOrNull("freeGb"),
            diskTotalGb = disk?.optDoubleOrNull("totalGb"),
            diskPct = disk?.optIntOrNull("usedPct"),
            netIface = net?.optStringOrNull("iface"),
            netIp = net?.optStringOrNull("ip4"),
            gpu = o.optStringOrNull("gpu"),
            gpuTempC = o.optJSONObject("gpuSensors")?.optDoubleOrNull("tempC"),
            gpuUtilPct = o.optJSONObject("gpuSensors")?.optIntOrNull("utilPct"),
            gpuWatts = o.optJSONObject("gpuSensors")?.optDoubleOrNull("watts"),
            fans = o.optJSONObject("fans")?.let {
                Fans(
                    mode = it.optStringOrNull("mode"),
                    cpuRpm = it.optIntOrNull("cpuRpm"),
                    gpuRpm = it.optIntOrNull("gpuRpm"),
                    cpuDutyPct = it.optIntOrNull("cpuDutyPct"),
                    powerMode = it.optStringOrNull("powerMode"),
                )
            },
            topProcesses = buildList {
                for (i in 0 until (procs?.length() ?: 0)) {
                    val p = procs!!.optJSONObject(i) ?: continue
                    add(Proc(p.optString("name"), p.optInt("mb"), p.optDouble("cpu", 0.0), p.optInt("pid")))
                }
            },
            lastCommand = o.optJSONObject("lastCommand")?.let {
                CommandResult(it.optString("id"), it.optBoolean("ok"), it.optString("message"))
            },
        )
    }

    private fun JSONObject.optDoubleOrNull(k: String) = if (isNull(k)) null else optDouble(k)
    private fun JSONObject.optIntOrNull(k: String) = if (isNull(k)) null else optInt(k)
    private fun JSONObject.optStringOrNull(k: String) =
        if (isNull(k)) null else optString(k).takeIf { it.isNotEmpty() }

    private fun parseIso(s: String): Long = runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .parse(s)!!.time
    }.getOrElse { 0L }
}

fun ago(ms: Long): String {
    if (ms <= 0) return "never"
    val s = (System.currentTimeMillis() - ms) / 1000
    return when {
        s < 10 -> "just now"
        s < 60 -> "${s}s ago"
        s < 3600 -> "${s / 60}m ago"
        s < 86400 -> "${s / 3600}h ago"
        else -> SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(ms))
    }
}

fun uptime(sec: Long): String {
    val d = sec / 86400
    val h = (sec % 86400) / 3600
    val m = (sec % 3600) / 60
    return when {
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        else -> "${m}m"
    }
}
