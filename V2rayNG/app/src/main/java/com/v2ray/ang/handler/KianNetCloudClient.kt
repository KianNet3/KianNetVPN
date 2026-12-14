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
    val exhausted: Boolean = false,
    val sessionEnded: Boolean = false,
    val policyBlocked: Boolean = false
)

object KianNetCloudClient {
    private const val TOKEN_KEY = "KIANNET_CLOUD_DEVICE_TOKEN"
    private const val DEVICE_KEY = "KIANNET_CLOUD_ANDROID_ID"
    private const val API_URL_KEY = "KIANNET_CLOUD_API_URL"
    private const val API_URL_TIME_KEY = "KIANNET_CLOUD_API_URL_TIME"
    private const val CONFIG_URL = "https://kiannet3.github.io/KianNet-Panel-2.4.6/api-config.json"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    fun isConfigured(): Boolean = true

    private fun baseUrl(): String {
        val compiled = BuildConfig.KIANNET_API_BASE_URL.trim().trimEnd('/')
        if (compiled.startsWith("https://")) return compiled
        val cached = MmkvManager.decodeSettingsString(API_URL_KEY).orEmpty().trim().trimEnd('/')
        val cachedAt = MmkvManager.decodeSettingsLong(API_URL_TIME_KEY, 0L)
        if (cached.startsWith("https://") && System.currentTimeMillis() - cachedAt < 300_000L) return cached
        val configRequest = Request.Builder().url(CONFIG_URL).get().build()
        val remote = client.newCall(configRequest).execute().use { response ->
            check(response.isSuccessful) { "تنظیمات اتصال KianNet دریافت نشد." }
            val json = JSONObject(response.body?.string().orEmpty())
            json.optString("workerUrl").trim().trimEnd('/')
        }
        check(remote.startsWith("https://")) { "سرور سهمیه KianNet هنوز منتشر یا تنظیم نشده است." }
        MmkvManager.encodeSettings(API_URL_KEY, remote)
        MmkvManager.encodeSettings(API_URL_TIME_KEY, System.currentTimeMillis())
        return remote
    }

    private fun androidId(context: Context): String {
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        check(!id.isNullOrBlank()) { "شناسه امن دستگاه در دسترس نیست." }
        return id
    }

    private fun request(path: String, method: String, body: JSONObject?, token: String? = null, id: String? = null): JSONObject {
        val builder = Request.Builder().url(baseUrl() + path)
            .header("Accept", "application/json")
            .header("X-App-Version", BuildConfig.VERSION_NAME)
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
        MmkvManager.encodeSettings(DEVICE_KEY, id)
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
            exhausted = data.optBoolean("exhausted") || data.optLong("remainingMs") <= 0L,
            sessionEnded = data.optBoolean("sessionEnded"),
            policyBlocked = data.optBoolean("policyBlocked")
        )
    }

    fun stopQuota(context: Context) {
        runCatching {
            val (id, token) = auth(context)
            request("/api/v1/quota/stop", "POST", JSONObject(), token, id)
        }
    }
}
