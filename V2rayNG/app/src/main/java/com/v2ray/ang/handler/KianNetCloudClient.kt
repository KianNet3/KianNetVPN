package com.v2ray.ang.handler

import android.content.Context
import android.provider.Settings
import com.v2ray.ang.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class KianNetQuotaSnapshot(
    val remainingMs: Long,
    val dailyLimitMs: Long,
    val active: Boolean = false,
    val exhausted: Boolean = false,
    val sessionEnded: Boolean = false,
    val policyBlocked: Boolean = false,
    val enabled: Boolean = true,
    val unlimited: Boolean = false
)

object KianNetCloudClient {
    private const val TOKEN_KEY = "KIANNET_CLOUD_DEVICE_TOKEN"
    private const val DEVICE_KEY = "KIANNET_CLOUD_DEVICE_ID"
    private const val API_URL_KEY = "KIANNET_CLOUD_API_URL"
    private const val API_URL_TIME_KEY = "KIANNET_CLOUD_API_URL_TIME"
    // Bootstrap configuration is hosted by the 2.4.6 admin panel; its apiUrl points to the shared admin/device API.
    private const val CONFIG_URL = "https://kiannet3.github.io/KianNet-Panel-2.4.6/api-config.json"
    private const val POLICY_URL = "https://raw.githubusercontent.com/KianNet3/KianNet-Panel-2.4.6/main/policy-2.4.6.json"
    private const val API_VERSION_CODE = "769"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    fun isConfigured(): Boolean = true

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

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
            json.optString("apiUrl").ifBlank { json.optString("workerUrl") }.trim().trimEnd('/')
        }
        check(remote.startsWith("https://")) { "سرور KianNet هنوز در فایل تنظیمات پنل معرفی نشده است." }
        MmkvManager.encodeSettings(API_URL_KEY, remote)
        MmkvManager.encodeSettings(API_URL_TIME_KEY, System.currentTimeMillis())
        return remote
    }

    private fun androidId(context: Context): String {
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        check(!id.isNullOrBlank()) { "شناسه امن دستگاه در دسترس نیست." }
        return id
    }

    private fun identity(context: Context): Pair<String, String> {
        val rawId = androidId(context)
        // Stable across reinstall on the same Android installation; the server stores only hashes.
        val id = "kn246_" + sha256("kiannet-device-id:" + rawId).take(32)
        val secret = sha256("kiannet-246-device-secret:" + rawId)
        return id to secret
    }

    private fun requiredServerLong(data: JSONObject, key: String): Long {
        check(data.has(key) && !data.isNull(key)) { "پاسخ سرور KianNet فاقد مقدار دقیق $key است؛ تایمر محلی جایگزین نمی‌شود." }
        return data.getLong(key).also { check(it >= 0L) { "مقدار نامعتبر $key از سرور KianNet دریافت شد." } }
    }

    private fun request(
        path: String,
        method: String,
        body: JSONObject? = null,
        deviceId: String? = null,
        deviceSecret: String? = null
    ): JSONObject {
        val builder = Request.Builder().url(baseUrl() + path)
            .header("Accept", "application/json")
            .header("X-KianNet-Version-Code", API_VERSION_CODE)
        if (deviceId != null) builder.header("X-Device-ID", deviceId)
        if (deviceSecret != null) builder.header("X-Device-Secret", deviceSecret)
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
                        "daily_quota_exhausted", "quota_exhausted" -> "سهمیه روزانه شما تمام شده است."
                        "app_update_required" -> "برای ادامه، برنامه را به‌روزرسانی کن."
                        "device_disabled", "device_auth_failed" -> "دسترسی این دستگاه مسدود شده است."
                        else -> "خطای سرور KianNet: HTTP ${response.code}"
                    }
                }
                error(message)
            }
            return data
        }
    }

    private fun auth(context: Context): Pair<String, String> {
        // Android ID is stable across ordinary uninstall/reinstall for the same app signing identity.
        // Verify restored backup credentials against this handset so a copied backup cannot clone a device.
        val (id, secret) = identity(context)
        val restoredId = MmkvManager.decodeSettingsString(DEVICE_KEY).orEmpty().trim()
        val restoredSecret = MmkvManager.decodeSettingsString(TOKEN_KEY).orEmpty().trim()
        if (restoredId == id && restoredSecret == secret) return id to secret

        // First install, cleared app data, or factory reset: enroll this handset's derived identity.
        val registered = request(
            "/v1/register",
            "POST",
            JSONObject().put("deviceId", id).put("deviceSecret", secret)
        )
        check(registered.optBoolean("registered")) { "ثبت دستگاه در سرور KianNet انجام نشد." }
        MmkvManager.encodeSettings(DEVICE_KEY, id)
        MmkvManager.encodeSettings(TOKEN_KEY, secret)
        return id to secret
    }

    fun bootstrap(): JSONObject {
        // Read maintenance, announcements and ad settings directly from the active
        // panel policy. These UI controls must not disappear during a device-API outage.
        // Quota enforcement itself still uses the authenticated API.
        val policy = client.newCall(
            Request.Builder().url(POLICY_URL)
                .header("Cache-Control", "no-cache")
                .get().build()
        ).execute().use { response ->
            check(response.isSuccessful) { "تنظیمات پنل KianNet دریافت نشد: HTTP ${response.code}" }
            JSONObject(response.body?.string().orEmpty())
        }
        check(policy.optString("targetVersionName") == "2.4.6") {
            "نسخه تنظیمات پنل با برنامه ۲.۴.۶ سازگار نیست."
        }
        // Apply every live quota/configuration value before exposing policy to the UI.
        check(policy.has("freeQuotaEnabled") &&
            policy.has("freeQuotaTotalMinutes") &&
            policy.has("freeQuotaFirstSessionMinutes") &&
            policy.has("freeConfigRefreshMinutes")) {
            "دستور از پنل"
        }
        val panelTotal = policy.getLong("freeQuotaTotalMinutes")
        val panelFirst = policy.getLong("freeQuotaFirstSessionMinutes")
        val panelConfigWindow = policy.getLong("freeConfigRefreshMinutes")
        check(panelTotal in 0L..999L && panelFirst in 0L..panelTotal &&
            panelConfigWindow in 0L..999L) { "دستور از پنل نامعتبر است." }
        KianNetFreeQuotaManager.configure(
            policy.getBoolean("freeQuotaEnabled"),
            panelTotal,
            panelFirst
        )
        KianNetRemoteSettings.configureFreeConfigRefreshMinutes(
            panelConfigWindow.toInt()
        )
        val settings = JSONObject()
            .put("serviceEnabled", policy.optBoolean("enabled", true))
            .put("maintenance", policy.optBoolean("maintenance", false))
            .put("publicBlocked", policy.optBoolean("blocked", false))
            .put("publicMessage", policy.optString("message"))
            .put("maintenanceMessage", policy.optString("maintenanceMessage").ifBlank { policy.optString("message") })
            .put("forceUpdate", policy.optBoolean("forceUpdate", false))
            .put("minimumVersion", policy.optString("minimumVersion", "2.4.6"))
            .put("updateUrl", policy.optString("updateUrl"))
        val broadcasts = JSONArray()
        if (policy.optBoolean("announcementEnabled", false)) {
            val message = policy.optString("announcementText")
            if (message.isNotBlank()) broadcasts.put(JSONObject().put("title", policy.optString("announcementTitle").ifBlank { "اطلاعیه KianNet" }).put("message", message))
        }
        val ads = JSONArray()
        if (policy.optBoolean("adEnabled", false)) {
            val body = policy.optString("adText")
            val image = policy.optString("adImageUrl")
            val now = System.currentTimeMillis()
            val startsAt = policy.optLong("adStartAtMs", 0L)
            val endsAt = policy.optLong("adEndAtMs", 0L)
            val inSchedule = (startsAt <= 0L || now >= startsAt) &&
                (endsAt <= 0L || now <= endsAt)
            val placement = policy.optString("adPlacement", "home")
            if (inSchedule && placement == "home" && (body.isNotBlank() || image.isNotBlank())) {
                ads.put(JSONObject().put("id", 1).put("title", policy.optString("adTitle").ifBlank { "KianNet" })
                    .put("body", body).put("image_url", image).put("placement", placement)
                    .put("duration_seconds", policy.optInt("adDurationSeconds", 8))
                    .put("repeat_minutes", policy.optInt("adRepeatMinutes", 0)))
            }
        }
        return JSONObject().put("settings", settings).put("broadcasts", broadcasts)
            .put("ads", ads).put("serverTime", System.currentTimeMillis().toString())
    }

    fun deviceCode(context: Context): String = auth(context).first.let { id ->
        val suffix = id.substringAfter('_', id).takeLast(12).uppercase()
        "KN-$suffix"
    }

    fun quotaStatus(context: Context): KianNetQuotaSnapshot {
        // Quota reads use the authenticated device API directly. Panel presentation/config
        // policy is refreshed separately by bootstrap(); a GitHub policy fetch must never
        // become a prerequisite for opening or recovering a VPN quota session.
        val (id, secret) = auth(context)
        val data = request("/v1/status", "GET", deviceId = id, deviceSecret = secret)
        val remaining = requiredServerLong(data, "remainingMs")
        val total = requiredServerLong(data, "totalMs")
        val active = data.optBoolean("active")
        val enabled = data.optBoolean("enabled", true)
        if (enabled) KianNetFreeQuotaManager.syncFromCloud(remaining, total, active)
        return KianNetQuotaSnapshot(remaining, total, active = active,
            exhausted = remaining <= 0L, enabled = enabled)
    }

    fun startQuota(context: Context): KianNetQuotaSnapshot {
        // The device API is authoritative for quota enforcement. Do not gate VPN startup
        // on the separate GitHub-hosted UI/config policy document; bootstrap() refreshes it
        // independently and may be temporarily unavailable.
        val (id, secret) = auth(context)
        val data = try {
            request("/v1/start", "POST", JSONObject(), id, secret)
        } catch (startError: Exception) {
            // Older API deployments may reject a second start while this device already
            // owns a live session. Recover that session through status instead of failing
            // the VPN startup and leaving the user stuck on "already active".
            val current = runCatching { quotaStatus(context) }.getOrNull()
            if (current != null && current.active && current.remainingMs > 0L) {
                return current
            }
            throw startError
        }
        if (!data.optBoolean("started")) {
            when (data.optString("error")) {
                "daily_quota_exhausted" -> error("سهمیه روزانه شما تمام شده است.")
                "already_connected" -> {
                    // Older Railway deployments may keep an active DB session but reject
                    // /start. A heartbeat refreshes that existing session and charges its
                    // final bounded interval; only then fall back to a read-only status check.
                    val recovered = runCatching { heartbeat(context) }.getOrNull()
                    if (recovered != null && recovered.active && recovered.remainingMs > 0L) return recovered
                    val current = runCatching { quotaStatus(context) }.getOrNull()
                    if (current != null && current.active && current.remainingMs > 0L) return current
                    error("نشست قبلی در سرور فعال نیست یا سهمیه آن تمام شده؛ وضعیت سرور باید همگام‌سازی شود.")
                }
                else -> error("شروع سهمیه از سرور تأیید نشد.")
            }
        }
        val remaining = requiredServerLong(data, "remainingMs")
        val total = requiredServerLong(data, "totalMs")
        val unlimited = data.optBoolean("unlimited", false)
        if (!unlimited) KianNetFreeQuotaManager.syncFromCloud(remaining, total, true)
        return KianNetQuotaSnapshot(remaining, total,
            active = !unlimited, enabled = !unlimited, unlimited = unlimited)
    }

    fun heartbeat(context: Context): KianNetQuotaSnapshot {
        val (id, secret) = auth(context)
        val data = request("/v1/heartbeat", "POST", JSONObject(), id, secret)
        val remaining = requiredServerLong(data, "remainingMs")
        val total = requiredServerLong(data, "totalMs")
        val active = data.optBoolean("active")
        KianNetFreeQuotaManager.syncFromCloud(remaining, total, active)
        return KianNetQuotaSnapshot(remaining, total, active = active,
            exhausted = remaining <= 0L, sessionEnded = data.optBoolean("limitReached"),
            policyBlocked = data.optBoolean("policyBlocked"))
    }

    fun stopQuota(context: Context) {
        runCatching {
            val (id, secret) = auth(context)
            request("/v1/stop", "POST", JSONObject(), id, secret)
        }
    }
}
