package com.v2ray.ang.handler

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object KianNetFreeQuotaManager {
    data class RemoteStartResult(val started: Boolean, val message: String = "")

    private const val API_BASE = "https://kiannet-control-api-production.up.railway.app"
    private const val IDENTITY_PREFS = "kiannet_stage5_identity"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_DEVICE_SECRET = "device_secret"
    private const val KEY_DATE = "KIANET_FREE_QUOTA_DATE"
    private const val KEY_USED = "KIANET_FREE_QUOTA_USED_MS"
    private const val KEY_ENABLED = "KIANET_FREE_QUOTA_ENABLED"
    private const val KEY_TOTAL_MINUTES = "KIANET_FREE_QUOTA_TOTAL_MINUTES"
    private const val KEY_FIRST_MINUTES = "KIANET_FREE_QUOTA_FIRST_MINUTES"
    private const val DEFAULT_TOTAL_MINUTES = 70L
    private const val DEFAULT_FIRST_MINUTES = 40L
    private const val TICK_MS = 1000L
    private const val HEARTBEAT_MS = 20_000L
    private const val MAX_HEARTBEAT_FAILURES = 2

    private val lock = Any()
    private val handler = Handler(Looper.getMainLooper())
    private val remoteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private var active = false
    private var baseUsed = 0L
    private var startedAt = 0L
    private var callback: ((Boolean) -> Unit)? = null
    private var ticker: Runnable? = null
    private var heartbeatJob: Job? = null
    private var remoteSessionStarted = false
    private var appContext: Context? = null
    @Volatile private var serverRemainingMs: Long? = null
    @Volatile private var serverUpdatedAtElapsed: Long = 0L

    private fun totalLimitMs(): Long =
        MmkvManager.decodeSettingsLong(KEY_TOTAL_MINUTES, DEFAULT_TOTAL_MINUTES)
            .coerceIn(2L, 1440L) * 60_000L

    private fun firstLimitMs(): Long {
        val totalMinutes = totalLimitMs() / 60_000L
        return MmkvManager.decodeSettingsLong(KEY_FIRST_MINUTES, DEFAULT_FIRST_MINUTES)
            .coerceIn(1L, (totalMinutes - 1L).coerceAtLeast(1L)) * 60_000L
    }

    fun isEnabled(): Boolean = MmkvManager.decodeSettingsBool(KEY_ENABLED, true)

    fun configure(enabled: Boolean, totalMinutes: Int, firstSessionMinutes: Int) {
        val total = totalMinutes.toLong().coerceIn(2L, 1440L)
        val first = firstSessionMinutes.toLong().coerceIn(1L, total - 1L)
        synchronized(lock) {
            MmkvManager.encodeSettings(KEY_ENABLED, enabled)
            MmkvManager.encodeSettings(KEY_TOTAL_MINUTES, total)
            MmkvManager.encodeSettings(KEY_FIRST_MINUTES, first)
            val limit = total * 60_000L
            val used = MmkvManager.decodeSettingsLong(KEY_USED, 0L).coerceAtLeast(0L)
            if (used > limit) MmkvManager.encodeSettings(KEY_USED, limit)
            if (active && baseUsed > limit) baseUsed = limit
        }
    }

    private fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Tehran")
        }.format(Date())

    private fun resetDayLocked() {
        val date = today()
        if (MmkvManager.decodeSettingsString(KEY_DATE) != date) {
            MmkvManager.encodeSettings(KEY_DATE, date)
            MmkvManager.encodeSettings(KEY_USED, 0L)
            baseUsed = 0L
            if (active) startedAt = SystemClock.elapsedRealtime()
        }
    }

    private fun usedLocked(): Long {
        resetDayLocked()
        return MmkvManager.decodeSettingsLong(KEY_USED, 0L).coerceIn(0L, totalLimitMs())
    }

    fun remainingMs(): Long {
        if (!isEnabled()) return 0L
        val remote = serverRemainingMs
        if (remote != null) {
            val elapsed = if (remoteSessionStarted) {
                (SystemClock.elapsedRealtime() - serverUpdatedAtElapsed).coerceAtLeast(0L)
            } else 0L
            return (remote - elapsed).coerceAtLeast(0L)
        }
        synchronized(lock) {
            val used = if (active) {
                resetDayLocked()
                val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
                (baseUsed + elapsed).coerceAtMost(totalLimitMs())
            } else usedLocked()
            return (totalLimitMs() - used).coerceAtLeast(0L)
        }
    }

    private fun updateServerRemaining(result: JSONObject?) {
        if (result == null || result.has("_httpCode")) return
        if (result.has("remainingMs")) {
            serverRemainingMs = result.optLong("remainingMs", 0L).coerceIn(0L, DEFAULT_TOTAL_MINUTES * 60_000L)
            serverUpdatedAtElapsed = SystemClock.elapsedRealtime()
        }
    }

    // The server is authoritative for KianNet Free. Other folders are never restricted here.
    fun canStart(guid: String): Boolean =
        !MmkvManager.isKianNetFreeServer(guid) || isEnabled()

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun identity(context: Context): Pair<String, String> {
        val prefs = context.getSharedPreferences(IDENTITY_PREFS, Context.MODE_PRIVATE)
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ).orEmpty()

        if (androidId.isNotBlank()) {
            // Hash the app-scoped Android ID. The raw platform value never leaves the phone.
            // This keeps the same pseudonymous identity across ordinary app reinstalls.
            val namespace = "com.kiannet.vpn:free-quota:v1"
            val id = "KN" + sha256("device:$namespace:$androidId").take(32)
            val secret = sha256("proof:$namespace:$androidId")
            prefs.edit().putString(KEY_DEVICE_ID, id).putString(KEY_DEVICE_SECRET, secret).apply()
            return id to secret
        }

        var id = prefs.getString(KEY_DEVICE_ID, "").orEmpty()
        var secret = prefs.getString(KEY_DEVICE_SECRET, "").orEmpty()
        if (id.isBlank() || secret.length < 32) {
            id = "KN" + UUID.randomUUID().toString().replace("-", "")
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            secret = Base64.encodeToString(
                bytes,
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            prefs.edit().putString(KEY_DEVICE_ID, id).putString(KEY_DEVICE_SECRET, secret).apply()
        }
        return id to secret
    }

    private fun request(
        path: String,
        method: String,
        device: Pair<String, String>? = null,
        payload: JSONObject? = null
    ): JSONObject? {
        return try {
            val builder = Request.Builder().url(API_BASE + path)
            device?.let {
                builder.header("X-Device-Id", it.first)
                builder.header("X-Device-Secret", it.second)
            }
            if (method == "GET") builder.get()
            else builder.method(
                method,
                (payload ?: JSONObject()).toString().toRequestBody(jsonType)
            )
            http.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val result = if (raw.isBlank()) JSONObject() else JSONObject(raw)
                if (!response.isSuccessful) result.put("_httpCode", response.code)
                result
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun registerDevice(device: Pair<String, String>): JSONObject? {
        val payload = JSONObject()
            .put("deviceId", device.first)
            .put("deviceSecret", device.second)
        return request("/v1/register", "POST", payload = payload)
    }

    fun startRemote(context: Context, guid: String): RemoteStartResult {
        if (!MmkvManager.isKianNetFreeServer(guid)) return RemoteStartResult(true)
        if (!isEnabled()) return RemoteStartResult(false, "سهمیه پوشه رایگان غیرفعال است")
        appContext = context.applicationContext

        var device = identity(context)
        var registration = registerDevice(device)
        if (registration == null) {
            return RemoteStartResult(false, "سرور سهمیه در دسترس نیست؛ اتصال رایگان فعلاً ممکن نیست")
        }
        if (registration.optInt("_httpCode") == 403) {
            return RemoteStartResult(false, "این دستگاه از دسترسی پوشه رایگان غیرفعال شده است")
        }
        if (registration.optInt("_httpCode") == 409) {
            return RemoteStartResult(false, "تأیید هویت این دستگاه ناموفق بود؛ اطلاعات برنامه را پاک نکنید")
        }
        if (!registration.optBoolean("registered", false)) {
            return RemoteStartResult(false, "ثبت امن دستگاه انجام نشد")
        }

        val status = request("/v1/status", "GET", device)
            ?: return RemoteStartResult(false, "دریافت سهمیه از سرور ممکن نشد؛ اتصال رایگان فعلاً متوقف شد")
        if (status.has("_httpCode")) {
            return RemoteStartResult(false, "تأیید سهمیه دستگاه ناموفق بود")
        }
        updateServerRemaining(status)
        if (status.optLong("remainingMs", 0L) <= 0L) {
            return RemoteStartResult(false, "سهمیه روزانه پوشه رایگان KianNet تمام شده است")
        }

        val started = request("/v1/start", "POST", device, JSONObject())
            ?: return RemoteStartResult(false, "ارتباط با سرور سهمیه برقرار نشد")
        if (!started.optBoolean("started", false)) {
            updateServerRemaining(started)
            val error = started.optString("error")
            val message = if (error == "daily_quota_exhausted") {
                "سهمیه روزانه پوشه رایگان KianNet تمام شده است"
            } else if (error == "already_connected") {
                "نشست قبلی هنوز فعال است؛ چند لحظه بعد دوباره تلاش کنید"
            } else {
                "شروع سهمیه رایگان ناموفق بود"
            }
            return RemoteStartResult(false, message)
        }
        updateServerRemaining(started)
        synchronized(lock) { remoteSessionStarted = true }
        return RemoteStartResult(true)
    }

    private fun startHeartbeat(context: Context, onLimitReached: (Boolean) -> Unit) {
        heartbeatJob?.cancel()
        val device = identity(context)
        heartbeatJob = remoteScope.launch {
            var failures = 0
            while (isActive) {
                delay(HEARTBEAT_MS)
                val result = request("/v1/heartbeat", "POST", device, JSONObject())
                if (result?.optInt("_httpCode") == 401 || result?.optInt("_httpCode") == 403) {
                    handler.post { onLimitReached(false) }
                    break
                }
                if (result == null || result.optBoolean("active", false).not() &&
                    !result.optBoolean("limitReached", false)
                ) {
                    failures++
                    if (failures >= MAX_HEARTBEAT_FAILURES) {
                        handler.post { onLimitReached(false) }
                        break
                    }
                    continue
                }
                failures = 0
                updateServerRemaining(result)
                if (result.optBoolean("limitReached", false)) {
                    val exhausted = result.optLong("remainingMs", 0L) <= 0L
                    handler.post { onLimitReached(exhausted) }
                    break
                }
            }
        }
    }

    fun stopRemote(context: Context) {
        heartbeatJob?.cancel()
        heartbeatJob = null
        val shouldStop = synchronized(lock) {
            val wasStarted = remoteSessionStarted
            remoteSessionStarted = false
            wasStarted
        }
        if (shouldStop) {
            val stopped = request("/v1/stop", "POST", identity(context), JSONObject())
            updateServerRemaining(stopped)
        }
    }

    fun start(guid: String, onLimitReached: (Boolean) -> Unit) {
        if (!MmkvManager.isKianNetFreeServer(guid) || !isEnabled()) return
        val context = appContext
        if (context != null) startHeartbeat(context, onLimitReached)

        synchronized(lock) {
            if (active) return
            val current = usedLocked()
            if (current >= totalLimitMs()) return
            active = true
            baseUsed = current
            startedAt = SystemClock.elapsedRealtime()
            callback = onLimitReached

            val task = object : Runnable {
                override fun run() {
                    var reached: Boolean? = null
                    var reachedCallback: ((Boolean) -> Unit)? = null
                    synchronized(lock) {
                        if (!active) return
                        resetDayLocked()
                        val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
                        val total = (baseUsed + elapsed).coerceAtMost(totalLimitMs())
                        MmkvManager.encodeSettings(KEY_USED, total)
                        val dailyLimit = totalLimitMs()
                        val firstLimit = firstLimitMs()
                        val limit = if (baseUsed < firstLimit) firstLimit else dailyLimit
                        if (total >= limit) {
                            MmkvManager.encodeSettings(KEY_USED, limit)
                            reached = limit >= dailyLimit
                            reachedCallback = callback
                            stopLocked()
                        } else handler.postDelayed(this, TICK_MS)
                    }
                    reached?.let { reachedCallback?.invoke(it) }
                }
            }
            ticker = task
            handler.postDelayed(task, TICK_MS)
        }
    }

    fun stop() {
        synchronized(lock) {
            if (active) {
                resetDayLocked()
                val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
                val total = (baseUsed + elapsed).coerceAtMost(totalLimitMs())
                MmkvManager.encodeSettings(KEY_USED, total)
            }
            stopLocked()
        }
    }

    private fun stopLocked() {
        ticker?.let { handler.removeCallbacks(it) }
        ticker = null
        active = false
        baseUsed = 0L
        startedAt = 0L
        callback = null
    }
}
