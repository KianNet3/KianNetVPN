package com.v2ray.ang.handler

import android.content.Context
import android.provider.Settings
import com.v2ray.ang.extension.toast
import com.v2ray.ang.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture

data class KianNetCloudQuota(
    val remainingMs: Long,
    val totalMs: Long,
    val active: Boolean,
    val enabled: Boolean
)

object KianNetCloudClient {
    private const val DEVICE_KEY = "KIANNET_CLOUD_DEVICE_ID"
    private const val SECRET_KEY = "KIANNET_CLOUD_DEVICE_SECRET"
    private const val VERSION_CODE = "768"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val heartbeatLock = Any()
    private var heartbeatExecutor: ScheduledExecutorService? = null
    private var heartbeatTask: ScheduledFuture<*>? = null
    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun baseUrl(): String {
        val value = BuildConfig.KIANNET_API_BASE_URL.trim().trimEnd('/')
        check(value.startsWith("https://")) { "نشانی امن سرور KianNet تنظیم نشده است." }
        return value
    }

    private fun identity(context: Context): Pair<String, String> {
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        check(!androidId.isNullOrBlank()) { "شناسه امن دستگاه در دسترس نیست." }
        val id = "kn246_" + sha256("kiannet-device-id:" + androidId).take(32)
        val secret = sha256("kiannet-246-device-secret:" + androidId)
        return id to secret
    }

    private fun call(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        device: Pair<String, String>? = null
    ): JSONObject {
        val builder = Request.Builder().url(baseUrl() + path)
            .header("Accept", "application/json")
            .header("X-KianNet-Version-Code", VERSION_CODE)
        if (device != null) {
            builder.header("X-Device-ID", device.first)
            builder.header("X-Device-Secret", device.second)
        }
        if (method == "POST") {
            builder.post((body ?: JSONObject()).toString().toRequestBody(jsonType))
        } else builder.get()
        client.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val data = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
            if (!response.isSuccessful) {
                val message = data.optString("message").ifBlank { data.optString("error") }
                error(if (message.isBlank()) "خطای سرور KianNet: HTTP ${response.code}" else message)
            }
            return data
        }
    }

    private fun auth(context: Context): Pair<String, String> {
        val (id, secret) = identity(context)
        val savedId = MmkvManager.decodeSettingsString(DEVICE_KEY).orEmpty()
        val savedSecret = MmkvManager.decodeSettingsString(SECRET_KEY).orEmpty()
        if (savedId == id && savedSecret == secret) return id to secret
        val result = call(
            "/v1/register", "POST",
            JSONObject().put("deviceId", id).put("deviceSecret", secret)
        )
        check(result.optBoolean("registered")) { "ثبت دستگاه در سرور KianNet تأیید نشد." }
        MmkvManager.encodeSettings(DEVICE_KEY, id)
        MmkvManager.encodeSettings(SECRET_KEY, secret)
        return id to secret
    }

    /** Registers this device for administration without opening or charging a quota session. */
    fun registerDevice(context: Context) { auth(context) }

    /** Stable device code shown in the app and associated with the server-side quota record. */
    fun deviceId(context: Context): String = identity(context).first

    fun bootstrap(): JSONObject = call("/v1/bootstrap")

    fun versionCheck(): JSONObject =
        call("/app/version-check?version=" + BuildConfig.VERSION_NAME)

    fun start(context: Context): KianNetCloudQuota {
        val device = auth(context)
        val data = call("/v1/start", "POST", JSONObject(), device)
        val remaining = data.getLong("remainingMs").coerceAtLeast(0L)
        val total = data.getLong("totalMs").coerceAtLeast(0L)
        val active = data.optBoolean("active", true)
        KianNetFreeQuotaManager.syncFromCloud(remaining, total, active)
        if (active && remaining > 0L) beginHeartbeat(context.applicationContext) else endHeartbeat()
        return KianNetCloudQuota(remaining, total, active, total > 0L)
    }

    fun status(context: Context): KianNetCloudQuota {
        val data = call("/v1/status", device = auth(context))
        val remaining = data.getLong("remainingMs").coerceAtLeast(0L)
        val total = data.getLong("totalMs").coerceAtLeast(0L)
        KianNetFreeQuotaManager.syncFromCloud(remaining, total, data.optBoolean("active"))
        return KianNetCloudQuota(remaining, total, data.optBoolean("active"), data.optBoolean("enabled", true))
    }

    fun heartbeat(context: Context): KianNetCloudQuota {
        val data = call("/v1/heartbeat", "POST", JSONObject(), auth(context))
        val remaining = data.getLong("remainingMs").coerceAtLeast(0L)
        val total = data.getLong("totalMs").coerceAtLeast(0L)
        KianNetFreeQuotaManager.syncFromCloud(remaining, total, data.optBoolean("active"))
        return KianNetCloudQuota(remaining, total, data.optBoolean("active"), data.optBoolean("enabled", true))
    }

    private fun beginHeartbeat(context: Context) {
        synchronized(heartbeatLock) {
            heartbeatTask?.cancel(false)
            heartbeatExecutor?.shutdownNow()
            val executor = Executors.newSingleThreadScheduledExecutor()
            heartbeatExecutor = executor
            heartbeatTask = executor.scheduleAtFixedRate({
                try {
                    val quota = heartbeat(context)
                    if (!quota.active || quota.remainingMs <= 0L) {
                        endHeartbeat()
                        com.v2ray.ang.core.LauncherManager.stopService(context)
                        context.toast(
                            if (quota.remainingMs > 0L) "زمان این نشست رایگان تمام شد؛ برای ادامه دوباره متصل شوید"
                            else "سهمیه رایگان روزانه تمام شد"
                        )
                    }
                } catch (_: Exception) {
                    // The next heartbeat retries; server-side settlement remains authoritative.
                }
            }, 20, 20, TimeUnit.SECONDS)
        }
    }

    private fun endHeartbeat() {
        synchronized(heartbeatLock) {
            heartbeatTask?.cancel(false)
            heartbeatTask = null
            heartbeatExecutor?.shutdownNow()
            heartbeatExecutor = null
        }
    }

    fun stop(context: Context) {
        endHeartbeat()
        runCatching { call("/v1/stop", "POST", JSONObject(), auth(context)) }
    }
}
