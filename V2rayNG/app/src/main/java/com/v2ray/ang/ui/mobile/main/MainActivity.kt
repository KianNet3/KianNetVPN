package com.v2ray.ang.ui.mobile.main

import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.KianNetFreeQuotaManager
import com.v2ray.ang.handler.KianNetCloudClient
import com.v2ray.ang.handler.KianNetRemoteSettings
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.PermissionType
import com.v2ray.ang.extension.toast
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.ui.mobile.AboutActivity
import com.v2ray.ang.ui.mobile.BackupActivity
import com.v2ray.ang.ui.mobile.base.HelperBaseComponentActivity
import com.v2ray.ang.ui.mobile.CheckUpdateActivity
import com.v2ray.ang.ui.mobile.LogcatActivity
import com.v2ray.ang.vm.MainViewModel
import com.v2ray.ang.ui.mobile.PerAppProxyActivity
import com.v2ray.ang.ui.mobile.RoutingSettingActivity
import com.v2ray.ang.ui.mobile.server.ProfileEditorResult
import com.v2ray.ang.ui.mobile.server.ServerCustomConfigActivity
import com.v2ray.ang.ui.mobile.server.ServerGroupActivity
import com.v2ray.ang.ui.mobile.server.ServerHttpActivity
import com.v2ray.ang.ui.mobile.server.ServerHysteria2Activity
import com.v2ray.ang.ui.mobile.server.ServerMasqueActivity
import com.v2ray.ang.ui.mobile.server.ServerProxyChainActivity
import com.v2ray.ang.ui.mobile.server.ServerShadowsocksActivity
import com.v2ray.ang.ui.mobile.server.ServerSocksActivity
import com.v2ray.ang.ui.mobile.server.ServerTrojanActivity
import com.v2ray.ang.ui.mobile.server.ServerVlessActivity
import com.v2ray.ang.ui.mobile.server.ServerVmessActivity
import com.v2ray.ang.ui.mobile.server.ServerWireguardActivity
import com.v2ray.ang.ui.mobile.SettingsActivity
import com.v2ray.ang.ui.mobile.main.component.MainDestination
import com.v2ray.ang.ui.mobile.main.component.MainScreen
import com.v2ray.ang.ui.mobile.SubSettingActivity
import com.v2ray.ang.ui.mobile.UserAssetActivity
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils

private data class RemoteAd(
    val title: String,
    val text: String,
    val imageUrl: String,
    val targetUrl: String,
    val durationSeconds: Int
)

private data class RemoteAnnouncement(
    val title: String,
    val text: String,
    val updatedAt: String
)

private data class RemoteUpdateRequirement(
    val latestVersionName: String,
    val updateUrl: String
)

open class MainActivity : HelperBaseComponentActivity() {
    private val remoteAdState = mutableStateOf<RemoteAd?>(null)
    private val remoteAnnouncementState = mutableStateOf<RemoteAnnouncement?>(null)
    private val remoteUpdateState = mutableStateOf<RemoteUpdateRequirement?>(null)

    private val policyClient = OkHttpClient.Builder()
        .callTimeout(8, TimeUnit.SECONDS)
        .build()



    protected val mainViewModel: MainViewModel by viewModels {
        MainViewModel.Factory(application)
    }

    private val requestVpnPermission =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == RESULT_OK) startV2Ray()
        }

    private val profileEditorLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val data = result.data ?: return@registerForActivityResult
            val action = data.getStringExtra(ProfileEditorResult.EXTRA_ACTION)
                ?: return@registerForActivityResult
            if (action != ProfileEditorResult.ACTION_SAVED &&
                action != ProfileEditorResult.ACTION_DELETED
            ) return@registerForActivityResult
            val restartService = data.getBooleanExtra(
                ProfileEditorResult.EXTRA_RESTART_SERVICE, false
            )
            val selectedProfileSaved = action == ProfileEditorResult.ACTION_SAVED &&
                    data.getStringExtra(ProfileEditorResult.EXTRA_GUID) == mainViewModel.uiState.value.selectedGuid
            mainViewModel.onAction(MainAction.RefreshGroups)
            if (restartService || selectedProfileSaved) LauncherManager.restartService(this)
        }

    private val settingsActivityLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val restartService = SettingsChangeManager.consumeRestartService()
            val refreshGroups = SettingsChangeManager.consumeSetupGroupTab()
            mainViewModel.refreshUiSettings()
            if (refreshGroups) mainViewModel.onAction(MainAction.RefreshGroups)
            if (restartService) LauncherManager.restartService(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mainViewModel.onAction(MainAction.Initialize)
        fetchRemoteAnnouncement()

        checkAndRequestPermission(PermissionType.POST_NOTIFICATIONS) {}
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(AppConfig.EXTRA_REFRESH_AFTER_IMPORT, false)) {
            mainViewModel.onAction(MainAction.RefreshGroups)
        }
    }

    @Composable
    override fun ScreenContent() {
        BackHandler { moveTaskToBack(false) }
        MainContent(mainViewModel, ::handleMainAction, ::navigateTo)
        remoteAnnouncementState.value?.let { announcement ->
            AlertDialog(
                onDismissRequest = { dismissRemoteAnnouncement(announcement) },
                title = { Text(announcement.title.ifBlank { "اطلاعیه KianNet" }) },
                text = { Text(announcement.text) },
                confirmButton = {
                    Button(onClick = { dismissRemoteAnnouncement(announcement) }) {
                        Text("متوجه شدم")
                    }
                }
            )
        }
        remoteUpdateState.value?.let { update ->
            AlertDialog(
                onDismissRequest = {},
                title = { Text("به‌روزرسانی ضروری KianNet") },
                text = { Text("برای ادامه استفاده، نسخه ${update.latestVersionName} را نصب کن.") },
                confirmButton = {
                    Button(onClick = { Utils.openUri(this@MainActivity, update.updateUrl) }) {
                        Text("دریافت نسخه جدید")
                    }
                }
            )
        }
        remoteAdState.value?.let { ad ->
            RemoteAdDialog(ad) {
                remoteAdState.value = null
                startV2RayNow()
            }
        }
    }

    @Composable
    protected open fun MainContent(
        mainViewModel: MainViewModel,
        onAction: (MainAction) -> Unit,
        onNavigate: (MainDestination) -> Unit
    ) {
        MainScreen(mainViewModel, onAction, onNavigate)
    }

    private fun handleMainAction(action: MainAction) {
        when (action) {
            MainAction.ToggleService -> handleFabAction()
            MainAction.TestCurrentServer -> handleLayoutTestClick()
            MainAction.ImportQRcode -> importQRcode()
            MainAction.ImportConfigLocal -> importConfigLocal()
            is MainAction.ImportManually -> importManually(action.type)
            MainAction.RestartService -> LauncherManager.restartServiceOrStart(this, ::requestServiceStart)
            MainAction.LocateSelectedServer -> mainViewModel.triggerLocateSelectedServer()
            MainAction.OpenReferralBot -> Utils.openUri(this, "https://t.me/KianNet3bot")
            MainAction.OpenKianNetSupport -> Utils.openUri(this, "https://t.me/kian_20260")
            MainAction.Exit -> {
                stopCloudQuotaIfNeeded()
                LauncherManager.stopService(this)
                finishAndRemoveTask()
            }
            is MainAction.SelectServer -> setSelectServer(action.guid)
            is MainAction.EditServer -> editServer(action.guid, action.profile)
            else -> mainViewModel.onAction(action)
        }
    }

    private fun navigateTo(destination: MainDestination) {
        val intent = when (destination) {
            MainDestination.Subscriptions -> Intent(this, SubSettingActivity::class.java)
            MainDestination.PerAppProxy -> Intent(this, PerAppProxyActivity::class.java)
            MainDestination.Routing -> Intent(this, RoutingSettingActivity::class.java)
            MainDestination.UserAssets -> Intent(this, UserAssetActivity::class.java)
            MainDestination.Settings -> Intent(this, SettingsActivity::class.java)
            MainDestination.Logcat -> Intent(this, LogcatActivity::class.java)
            MainDestination.CheckUpdate -> Intent(this, CheckUpdateActivity::class.java)
            MainDestination.BackupRestore -> Intent(this, BackupActivity::class.java)
            MainDestination.About -> Intent(this, AboutActivity::class.java)
            MainDestination.Promotion -> {
                Utils.openUri(
                    this,
                    "${Utils.decode(AppConfig.APP_PROMOTION_URL)}?t=${System.currentTimeMillis()}"
                )
                return
            }
        }
        settingsActivityLauncher.launch(intent)
    }

    private fun handleFabAction() {
        if (mainViewModel.uiState.value.isRunning) {
            stopCloudQuotaIfNeeded()
            LauncherManager.stopService(this)
        } else {
            requestServiceStart()
        }
    }

    private fun requestServiceStart() {

        if (!SettingsManager.isVpnMode()) {
            startV2Ray()
            return
        }
        val intent = VpnService.prepare(this)
        if (intent == null) startV2Ray() else requestVpnPermission.launch(intent)
    }

    private fun handleLayoutTestClick() {
        if (mainViewModel.uiState.value.isRunning) {
            mainViewModel.testCurrentServerRealPing()
        }
    }

    private fun fetchRemoteAnnouncement() {
        val base = BuildConfig.KIANNET_API_BASE_URL.trimEnd('/')
        if (!base.startsWith("https://")) return
        val request = Request.Builder().url("$base/v1/bootstrap").header("X-KianNet-Version-Code", "768").get().build()
        policyClient.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = Unit
            override fun onResponse(call: Call, response: Response) {
                val policy = try {
                    response.use { if (it.isSuccessful) JSONObject(it.body?.string() ?: "") else null }
                } catch (_: Exception) { null } ?: return
                if (!policy.optBoolean("announcementEnabled", false)) return
                val title = policy.optString("announcementTitle").trim()
                val message = policy.optString("announcementText").trim()
                val updatedAt = policy.optString("announcementUpdatedAt").trim().ifBlank { "$title|$message".hashCode().toString() }
                if (message.isBlank() || updatedAt.isBlank()) return
                val preferences = getSharedPreferences("kiannet_remote_policy", MODE_PRIVATE)
                if (preferences.getString("last_announcement", "") == updatedAt) return
                runOnUiThread { remoteAnnouncementState.value = RemoteAnnouncement(title, message, updatedAt) }
            }
        })
    }

    private fun dismissRemoteAnnouncement(announcement: RemoteAnnouncement) {
        getSharedPreferences("kiannet_remote_policy", MODE_PRIVATE)
            .edit()
            .putString("last_announcement", announcement.updatedAt)
            .apply()
        remoteAnnouncementState.value = null
    }

    private fun startV2Ray() {
        val selectedGuid = mainViewModel.uiState.value.selectedGuid
        val isFree = !selectedGuid.isNullOrBlank() && MmkvManager.isKianNetFreeServer(selectedGuid)
        val base = BuildConfig.KIANNET_API_BASE_URL.trim().trimEnd('/')
        if (!base.startsWith("https://")) {
            toast("اتصال امن به سرور مرکزی KianNet برقرار نیست")
            return
        }

        val bootstrapRequest = Request.Builder().url("$base/v1/bootstrap").header("X-KianNet-Version-Code", "768").get().build()
        policyClient.newCall(bootstrapRequest).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread { toast("دریافت تنظیمات پنل مدیریت ناموفق بود؛ اتصال آغاز نشد") }
            }

            override fun onResponse(call: Call, response: Response) {
                val policy = try {
                    response.use { if (it.isSuccessful) JSONObject(it.body?.string() ?: "") else null }
                } catch (_: Exception) { null }
                if (policy == null) {
                    runOnUiThread { toast("تنظیمات پنل مدیریت دریافت نشد؛ اتصال آغاز نشد") }
                    return
                }

                val versionResult = try {
                    val versionRequest = Request.Builder()
                        .url("$base/app/version-check?version=" + BuildConfig.VERSION_NAME)
                        .get().build()
                    policyClient.newCall(versionRequest).execute().use {
                        JSONObject(it.body?.string().orEmpty())
                    }
                } catch (_: Exception) { JSONObject().put("allowed", false) }

                runOnUiThread {
                    val updateRequired = !versionResult.optBoolean("allowed", false) ||
                        policy.optBoolean("forceUpdate", false)
                    if (updateRequired) {
                        val updateUrl = versionResult.optString("download_url")
                            .ifBlank { policy.optString("updateUrl") }.trim()
                        if (updateUrl.startsWith("https://", true)) {
                            remoteUpdateState.value = RemoteUpdateRequirement(
                                versionResult.optString("current_version")
                                    .ifBlank { policy.optString("targetVersionName", "نسخه جدید") },
                                updateUrl
                            )
                        } else {
                            toast(versionResult.optString("message").ifBlank {
                                policy.optString("message").ifBlank { "نسخه برنامه نیاز به به‌روزرسانی دارد" }
                            })
                        }
                        return@runOnUiThread
                    }

                    val message = policy.optString("message", "این سرویس موقتاً در دسترس نیست")
                    when {
                        policy.optBoolean("blocked", false) -> { toast(message.ifBlank { "دسترسی این نسخه مسدود شده است" }); return@runOnUiThread }
                        policy.optBoolean("maintenance", false) -> { toast(message.ifBlank { "سرویس در حال تعمیر است" }); return@runOnUiThread }
                        !policy.optBoolean("enabled", true) -> { toast(message.ifBlank { "سرویس موقتاً غیرفعال است" }); return@runOnUiThread }
                    }

                    KianNetFreeQuotaManager.configure(
                        enabled = if (isFree) policy.optBoolean("freeQuotaEnabled", true) else true,
                        totalMinutes = policy.optInt("freeQuotaTotalMinutes", 70),
                        firstSessionMinutes = policy.optInt("freeQuotaFirstSessionMinutes", 40)
                    )
                    KianNetRemoteSettings.configureFreeConfigRefreshMinutes(
                        policy.optInt("freeConfigRefreshMinutes", 30)
                    )

                    if (!isFree) {
                        Thread {
                            try {
                                KianNetCloudClient.registerDevice(this@MainActivity)
                                // A status request validates the user's active/blocked state without
                                // consuming free quota for a dedicated server.
                                KianNetCloudClient.status(this@MainActivity)
                                runOnUiThread { startV2RayNow() }
                            } catch (error: Exception) {
                                runOnUiThread {
                                    toast(error.message ?: "تأیید دسترسی حساب از پنل مدیریت ناموفق بود")
                                }
                            }
                        }.start()
                        return@runOnUiThread
                    }

                    Thread {
                        try {
                            val quota = KianNetCloudClient.start(this@MainActivity)
                            if (quota.remainingMs <= 0L || !quota.enabled) {
                                runOnUiThread { toast("سهمیه روزانه پوشه رایگان تمام شده است") }
                                return@Thread
                            }
                            runOnUiThread { continueKianNetStart(policy) }
                        } catch (error: Exception) {
                            runOnUiThread {
                                toast(error.message ?: "تأیید سهمیه رایگان از سرور ناموفق بود")
                            }
                        }
                    }.start()
                }
            }
        })
    }
    private fun continueKianNetStart(policy: JSONObject) {
        val guid = mainViewModel.uiState.value.selectedGuid
        val isFree = !guid.isNullOrBlank() && MmkvManager.isKianNetFreeServer(guid)
        val homeAdEnabled = policy.optBoolean("adHomeEnabled", policy.optBoolean("adEnabled", false))
        val interstitialEnabled = policy.optBoolean("adInterstitialEnabled", false)
        val preferences = getSharedPreferences("kiannet_remote_policy", MODE_PRIVATE)
        val repeatMinutes = policy.optInt("adRepeatMinutes", 60).coerceIn(1, 1440)
        val lastAdAt = preferences.getLong("last_ad_at", 0L)
        val repeatElapsed = System.currentTimeMillis() - lastAdAt >= repeatMinutes * 60_000L
        if (isFree && (homeAdEnabled || interstitialEnabled) && repeatElapsed) {
            val adTitle = policy.optString("adTitle", "KianNet").trim().ifBlank { "KianNet" }
            val adText = policy.optString("adText", "").trim()
            val imageUrl = policy.optString("adImageUrl", "").trim()
            val duration = policy.optInt("adDurationSeconds", 8).coerceIn(1, 60)
            if (adText.isNotEmpty() || imageUrl.isNotEmpty()) {
                preferences.edit().putLong("last_ad_at", System.currentTimeMillis()).apply()
                remoteAdState.value = RemoteAd(adTitle, adText, imageUrl, policy.optString("adTargetUrl", "").trim(), duration)
            } else startV2RayNow()
        } else startV2RayNow()
    }

    private fun stopCloudQuotaIfNeeded() {
        val guid = mainViewModel.uiState.value.selectedGuid
        if (!guid.isNullOrBlank() && MmkvManager.isKianNetFreeServer(guid)) {
            Thread { KianNetCloudClient.stop(this) }.start()
        }
    }

    private fun startV2RayNow() {
        if (mainViewModel.uiState.value.selectedGuid.isNullOrEmpty()) {
            toast(R.string.title_file_chooser)
            return
        }
        val selectedGuid = mainViewModel.uiState.value.selectedGuid
        if (!selectedGuid.isNullOrBlank() && !KianNetFreeQuotaManager.canStart(selectedGuid)) {
            toast("سهمیه روزانه پوشه رایگان KianNet تمام شده است")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            checkAndRequestPermission(PermissionType.ACCESS_LOCAL_NETWORK) {}
        }

        LauncherManager.startService(this)
    }

    private fun importManually(createConfigType: Int) {
        val intent = when (createConfigType) {
            EConfigType.POLICYGROUP.value -> Intent(this, ServerGroupActivity::class.java)
            EConfigType.PROXYCHAIN.value -> Intent(this, ServerProxyChainActivity::class.java)
            EConfigType.VMESS.value -> Intent(this, ServerVmessActivity::class.java)
            EConfigType.VLESS.value -> Intent(this, ServerVlessActivity::class.java)
            EConfigType.SHADOWSOCKS.value -> Intent(this, ServerShadowsocksActivity::class.java)
            EConfigType.SOCKS.value -> Intent(this, ServerSocksActivity::class.java)
            EConfigType.HTTP.value -> Intent(this, ServerHttpActivity::class.java)
            EConfigType.TROJAN.value -> Intent(this, ServerTrojanActivity::class.java)
            EConfigType.WIREGUARD.value -> Intent(this, ServerWireguardActivity::class.java)
            EConfigType.HYSTERIA2.value -> Intent(this, ServerHysteria2Activity::class.java)
            EConfigType.MASQUE.value -> Intent(this, ServerMasqueActivity::class.java)
            else -> Intent(this, ServerHttpActivity::class.java).apply {
                putExtra("createConfigType", createConfigType)
            }
        }.apply {
            putExtra("subscriptionId", mainViewModel.uiState.value.selectedGroupId)
        }
        profileEditorLauncher.launch(intent)
    }

    private fun importQRcode() {
        launchQRCodeScanner { scanResult ->
            if (scanResult != null) {
                mainViewModel.onAction(MainAction.ImportBatchConfig(scanResult))
            }
        }
    }

    private fun importConfigLocal() {
        launchFileChooser { uri ->
            if (uri == null) return@launchFileChooser
            try {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    mainViewModel.onAction(MainAction.ImportBatchConfig(reader.readText()))
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to read content from URI", e)
            }
        }
    }

    private fun editServer(guid: String, profile: ProfileItem) {
        if (MmkvManager.isKianNetFreeServer(guid)) {
            toast("ویرایش کانفیگ‌های رایگان KianNet غیرفعال است")
            return
        }

        val activityClass = when (profile.configType) {
            EConfigType.CUSTOM, EConfigType.CUSTOM_OUTBOUND -> ServerCustomConfigActivity::class.java
            EConfigType.POLICYGROUP -> ServerGroupActivity::class.java
            EConfigType.PROXYCHAIN -> ServerProxyChainActivity::class.java
            EConfigType.VMESS -> ServerVmessActivity::class.java
            EConfigType.VLESS -> ServerVlessActivity::class.java
            EConfigType.SHADOWSOCKS -> ServerShadowsocksActivity::class.java
            EConfigType.SOCKS -> ServerSocksActivity::class.java
            EConfigType.HTTP -> ServerHttpActivity::class.java
            EConfigType.TROJAN -> ServerTrojanActivity::class.java
            EConfigType.WIREGUARD -> ServerWireguardActivity::class.java
            EConfigType.HYSTERIA2 -> ServerHysteria2Activity::class.java
            EConfigType.MASQUE -> ServerMasqueActivity::class.java
            else -> ServerHttpActivity::class.java
        }
        val intent = Intent(this, activityClass).apply {
            putExtra("guid", guid)
            putExtra("isRunning", mainViewModel.uiState.value.isRunning)
            putExtra("createConfigType", profile.configType.value)
            putExtra("subscriptionId", mainViewModel.uiState.value.selectedGroupId)
        }
        profileEditorLauncher.launch(intent)
    }

    private fun setSelectServer(guid: String) {
        val selected = mainViewModel.uiState.value.selectedGuid
        if (guid != selected) {
            mainViewModel.updateSelectedGuid(guid)
            LauncherManager.restartService(this)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            moveTaskToBack(false)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}


@Composable
private fun RemoteAdDialog(ad: RemoteAd, onFinished: () -> Unit) {
    val context = LocalContext.current
    val remaining = remember(ad) { mutableIntStateOf(ad.durationSeconds) }

    androidx.compose.runtime.LaunchedEffect(ad) {
        for (seconds in ad.durationSeconds downTo 1) {
            remaining.intValue = seconds
            delay(1000)
        }
        remaining.intValue = 0
        onFinished()
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(ad.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (ad.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = ad.imageUrl,
                        contentDescription = "تبلیغ KianNet",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
                        contentScale = ContentScale.Fit
                    )
                }
                if (ad.text.isNotBlank()) {
                    Text(ad.text)
                }
                Text("اتصال پس از ${remaining.intValue} ثانیه...")
            }
        },
        confirmButton = {
            if (ad.targetUrl.startsWith("https://", true)) {
                Button(onClick = { Utils.openUri(context, ad.targetUrl) }) {
                    Text("مشاهده تبلیغ")
                }
            }
        }
    )
}
