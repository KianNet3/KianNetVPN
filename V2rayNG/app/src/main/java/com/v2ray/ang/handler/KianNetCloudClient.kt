package com.v2ray.ang.handler

import android.content.Context
import android.provider.Settings
import com.v2ray.ang.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class KianNetQuotaSnapshot(
    val remainingMs: Long,
    val dailyLimitMs: Long,
    val active: Boolean = false,
    val exhausted: Boolean = false
)

object KianNetCloudClient {
    private const val TOKEN_KEY = "KIANNET_CLOUD_DEVICE_TOKEN"
    private const val DEVICE_KEY = "KIANNET_CLOUD_ANDROID_ID"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    fun isConfigured(): Boolean = BuildConfig.KIANNET_API_BASE_URL.trim().startsWith("https://")

    private fun baseUrl(): String {
        val value = BuildConfig.KIANNET_API_BASE_URL.trim().trimEnd('/')
        check(value.startsWith("https://")) { "آدرس سرور سهمیه در این نسخه تنظیم نشده است." }
        return value
    }

    private fun androidId(context: Context): String {
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        check(!id.isNullOrBlank()) { "شناسه امن دستگاه در دسترس نیست." }
        MmkvManager.encodeSettings(DEVICE_KEY, id)
        return id
    }

    private fun request(path: String, method: String, body: JSONObject?, token: String? = null, id: String? = null): JSONObject {
        val builder = Request.Builder().url(baseUrl() + path)
            .header("Accept", "application/json")
        if (token != null) builder.header("Authorization", "Bearer $token")
        if (id != null) builder.header("X-Android-ID", id)
        if (body != null) builder.header("Content-Type", "application/json")
        when (method) {
            "POST" -> builder.post((body ?: JSONObject()).toString().toRequestBody(jsonType))
            "GET" -> builder.get()
            else -> error("Unsupported method")
        }
        client.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val data = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
            if (!response.isSuccessful) {
                val message = data.optString("message").ifBlank {
                    when (data.optString("error")) {
                        "quota_exhausted" -> "سهمیه روزانه ۷۰ دقیقه‌ای تمام شده است."
                        "service_unavailable" -> "سرویس فعلاً غیرفعال یا در حال تعمیر است."
                        "unauthorized" -> "دسترسی این دستگاه مسدود شده است."
                        else -> "خطای سرور KianNet: HTTP ${response.code}"
                    }
                }
                error(message)
            }
            return data
        }
    }

    private fun register(context: Context): Pair<String, String> {
        val id = androidId(context)
        val data = request("/api/v1/quota/register", "POST", JSONObject().put("androidId", id))
        val token = data.optString("token")
        check(token.isNotBlank()) { "توکن دستگاه از سرور دریافت نشد." }
        MmkvManager.encodeSettings(TOKEN_KEY, token)
        return id to token
    }

    private fun auth(context: Context): Pair<String, String> {
        val id = androidId(context)
        val cachedId = MmkvManager.decodeSettingsString(DEVICE_KEY)
        var token = MmkvManager.decodeSettingsString(TOKEN_KEY)
        if (cachedId != id || token.isNullOrBlank()) return register(context)
        return id to token
    }

    fun bootstrap(): JSONObject = request("/api/v1/app/bootstrap", "GET", null)

    fun quotaStatus(context: Context): KianNetQuotaSnapshot {
        register(context)
        val (id, token) = auth(context)
        val data = request("/api/v1/quota/status", "POST", JSONObject(), token, id)
        return KianNetQuotaSnapshot(
            data.optLong("remainingMs"),
            data.optLong("dailyLimitMs", 4_200_000L),
            data.optBoolean("active")
        )
    }

    fun startQuota(context: Context): KianNetQuotaSnapshot {
        register(context)
        val (id, token) = auth(context)
        val data = request("/api/v1/quota/start", "POST", JSONObject(), token, id)
        return KianNetQuotaSnapshot(
            data.optLong("remainingMs"),
            data.optLong("dailyLimitMs", 4_200_000L),
            active = data.optBoolean("started")
        )
    }

    fun heartbeat(context: Context): KianNetQuotaSnapshot {
        val (id, token) = auth(context)
        val data = request("/api/v1/quota/heartbeat", "POST", JSONObject(), token, id)
        return KianNetQuotaSnapshot(
            data.optLong("remainingMs"),
            data.optLong("dailyLimitMs", 4_200_000L),
            active = data.optBoolean("active"),
            exhausted = data.optBoolean("exhausted") || data.optLong("remainingMs") <= 0L
        )
    }

    fun stopQuota(context: Context) {
        runCatching {
            val (id, token) = auth(context)
            request("/api/v1/quota/stop", "POST", JSONObject(), token, id)
        }
    }
}
