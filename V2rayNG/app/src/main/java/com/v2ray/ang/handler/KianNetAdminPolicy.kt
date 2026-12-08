package com.v2ray.ang.handler

import com.v2ray.ang.BuildConfig

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Public, read-only policy published by the KianNet 2.4.5 admin panel.
 * A failed fetch never overwrites the last successfully loaded policy.
 */
object KianNetAdminPolicy {
    data class Policy(
        val enabled: Boolean = true,
        val maintenance: Boolean = false,
        val blocked: Boolean = false,
        val message: String = "کیان‌نت فعال است و آماده اتصال می‌باشد",
        val minVersionCode: Int = 0,
        val latestVersionName: String = "2.4.5",
        val updateUrl: String = "",
        val freeQuotaEnabled: Boolean = true,
        val freeQuotaTotalMinutes: Int = 70,
        val freeQuotaFirstSessionMinutes: Int = 40,
        val freeConfigRefreshMinutes: Int = 30,
        val adEnabled: Boolean = false,
        val adText: String = "",
        val adImageUrl: String = "",
        val adDurationSeconds: Int = 8,
        val announcementEnabled: Boolean = false,
        val announcementTitle: String = "",
        val announcementText: String = ""
    ) {
        val requiresUpdate: Boolean get() = BuildConfig.VERSION_CODE < minVersionCode
        val connectionAllowed: Boolean get() =
            enabled && !maintenance && !blocked && !requiresUpdate
    }

    private const val POLICY_URL =
        "https://raw.githubusercontent.com/KianNet3/KianNet-VPN-Admin/main/policy-2.4.5.json"

    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile private var current = Policy()

    fun current(): Policy = current

    suspend fun refresh(): Policy? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(POLICY_URL)
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val json = JSONObject(response.body?.string().orEmpty())
                if (json.optString("targetVersionName") != "2.4.5") {
                    return@withContext null
                }
                val total = json.optInt("freeQuotaTotalMinutes", 70).coerceIn(2, 1440)
                val first = json.optInt("freeQuotaFirstSessionMinutes", 40)
                    .coerceIn(1, total - 1)
                Policy(
                    enabled = json.optBoolean("enabled", true),
                    maintenance = json.optBoolean("maintenance", false),
                    blocked = json.optBoolean("blocked", false),
                    message = json.optString("message", "").ifBlank {
                        "وضعیت سرویس از پنل مدیریت دریافت شد"
                    },
                    minVersionCode = json.optInt("minVersionCode", 0).coerceAtLeast(0),
                    latestVersionName = json.optString("latestVersionName", "2.4.5"),
                    updateUrl = json.optString("updateUrl", "").trim(),
                    freeQuotaEnabled = json.optBoolean("freeQuotaEnabled", true),
                    freeQuotaTotalMinutes = total,
                    freeQuotaFirstSessionMinutes = first,
                    freeConfigRefreshMinutes = json.optInt("freeConfigRefreshMinutes", 30).coerceIn(5, 360),
                    adEnabled = json.optBoolean("adEnabled", false),
                    adText = json.optString("adText", ""),
                    adImageUrl = json.optString("adImageUrl", ""),
                    adDurationSeconds = json.optInt("adDurationSeconds", 8).coerceIn(1, 60),
                    announcementEnabled = json.optBoolean("announcementEnabled", false),
                    announcementTitle = json.optString("announcementTitle", ""),
                    announcementText = json.optString("announcementText", "")
                ).also { current = it }
            }
        } catch (_: Exception) {
            null
        }
    }
}
