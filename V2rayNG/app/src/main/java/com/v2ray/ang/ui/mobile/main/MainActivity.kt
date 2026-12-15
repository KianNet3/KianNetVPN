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
import android.os.Handler
import android.os.Looper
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
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import com.v2ray.ang.handler.MmkvManager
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
    val id: Int,
    val text: String,
    val imageUrl: String,
    val durationSeconds: Int,
    val repeatMinutes: Int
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
    @Volatile private var remotePolicyReady = false
    @Volatile private var remoteConnectionBlocked = false
    @Volatile private var remoteConnectionBlockMessage = "سرویس KianNet موقتاً در دسترس نیست."
    private val cloudPolicyHandler = Handler(Looper.getMainLooper())
    private val configRefreshHandler = Handler(Looper.getMainLooper())
    private val configRefreshRunnable = object : Runnable {
        override fun run() {
            val interval = KianNetRemoteSettings.freeConfigRefreshIntervalMs()
            val now = System.currentTimeMillis()
            val last = MmkvManager.decodeSettingsLong("KIANNET_LAST_AUTO_CONFIG_REFRESH", 0L)
            val state = mainViewModel.uiState.value
            if (last == 0L) {
                MmkvManager.encodeSettings("KIANNET_LAST_AUTO_CONFIG_REFRESH", now)
            } else if (now - last >= interval && !state.isRunning && state.selectedGroupId == "KIANNET_FREE_CONFIGS") {
                MmkvManager.encodeSettings("KIANNET_LAST_AUTO_CONFIG_REFRESH", now)
                mainViewModel.onAction(MainAction.FetchKianNetServers)
            }
            configRefreshHandler.postDelayed(this, 60_000L)
        }
    }
    private val cloudPolicyRefresh = object : Runnable {
        override fun run() {
            refreshCloudPolicy()
            cloudPolicyHandler.postDelayed(this, 15_000L)
        }
    }
    private var homeAd: RemoteAd? = null
    @Volatile private var quotaCheckInProgress = false
    @Volatile private var autoConnectInProgress = false
    // A user-picked node is used directly for this connection session.
    // The next disconnect/app launch returns to automatic first-green selection.
    @Volatile private var manualServerSelection = false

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
        cloudPolicyHandler.removeCallbacks(cloudPolicyRefresh)
        cloudPolicyHandler.post(cloudPolicyRefresh)
        configRefreshHandler.removeCallbacks(configRefreshRunnable)
        configRefreshHandler.postDelayed(configRefreshRunnable, 60_000L)

        checkAndRequestPermission(PermissionType.POST_NOTIFICATIONS) {}
    }

    override fun onPause() {
        cloudPolicyHandler.removeCallbacks(cloudPolicyRefresh)
        configRefreshHandler.removeCallbacks(configRefreshRunnable)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        cloudPolicyHandler.removeCallbacks(cloudPolicyRefresh)
        cloudPolicyHandler.post(cloudPolicyRefresh)
        configRefreshHandler.removeCallbacks(configRefreshRunnable)
        configRefreshHandler.postDelayed(configRefreshRunnable, 60_000L)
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
            MainAction.Exit -> {
                LauncherManager.stopService(this)
                finishAndRemoveTask()
            }
            is MainAction.SelectServer -> {
                setSelectServer(action.guid)
                manualServerSelection = true
            }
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
            manualServerSelection = false
            LauncherManager.stopService(this)
            return
        }
        val state = mainViewModel.uiState.value
        if (state.selectedGroupId == "KIANNET_FREE_CONFIGS" && !manualServerSelection) {
            if (autoConnectInProgress) return
            autoConnectInProgress = true
            toast("در حال بررسی پینگ سرورها...")
            mainViewModel.findBestKianNetServerForAutoConnect { found ->
                runOnUiThread {
                    autoConnectInProgress = false
                    if (found) requestServiceStart()
                    else toast("هیچ سرور سبزی پیدا نشد؛ اتصال انجام نشد.")
                }
            }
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
        // Manual server ping must work before VPN connection as well.
        mainViewModel.testCurrentServerRealPing()
    }

    private fun dismissRemoteAnnouncement(announcement: RemoteAnnouncement) {
        remoteAnnouncementState.value = null
    }

    // 2.4.6 preview is intentionally independent from the 2.4.5 control panel.
    private fun startV2Ray() {
        startV2RayNow()
    }

    private fun startV2RayNow() {
        val selectedGuid = mainViewModel.uiState.value.selectedGuid
        if (selectedGuid.isNullOrBlank()) {
            toast(R.string.title_file_chooser)
            return
        }
        val isKianNetFree = MmkvManager.isKianNetFreeServer(selectedGuid)

        // The cloud policy/quota API is mandatory for KianNet free profiles.
        // Ordinary dedicated/imported profiles must still be able to start their
        // VPN tunnel during a temporary panel outage; a successfully loaded
        // maintenance/block policy is still enforced for every profile.
        if (isKianNetFree && !remotePolicyReady) {
            toast("تنظیمات پنل KianNet هنوز دریافت نشده؛ اتصال رایگان فعلاً ممکن نیست.")
            return
        }
        if (remotePolicyReady && remoteConnectionBlocked) {
            toast(remoteConnectionBlockMessage)
            return
        }
        if (isKianNetFree) {
            if (!KianNetCloudClient.isConfigured()) {
                toast("اتصال سرور سهمیه هنوز برای این نسخه تنظیم نشده است.")
                return
            }
            if (quotaCheckInProgress) return
            quotaCheckInProgress = true
            Thread {
                val result = runCatching { KianNetCloudClient.quotaStatus(this) }
                runOnUiThread {
                    quotaCheckInProgress = false
                    result.onSuccess { quota ->
                        if (quota.enabled && quota.remainingMs <= 0L) {
                            toast("سهمیه روزانه ${quota.dailyLimitMs / 60_000L} دقیقه‌ای تمام شده است.")
                        } else {
                            launchV2RayService()
                        }
                    }.onFailure { error ->
                        toast(error.message ?: "ارتباط با سرور سهمیه برقرار نشد.")
                    }
                }
            }.start()
            return
        }
        launchV2RayService()
    }

    private fun launchV2RayService() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            checkAndRequestPermission(PermissionType.ACCESS_LOCAL_NETWORK) {}
        }
        LauncherManager.startService(this)
    }

    private fun refreshCloudPolicy() {
        if (!KianNetCloudClient.isConfigured()) return
        Thread {
            val result = runCatching { KianNetCloudClient.bootstrap() }
            runOnUiThread {
                result.onSuccess { data ->
                    remotePolicyReady = true
                    val settings = data.optJSONObject("settings") ?: JSONObject()
                    val maintenance = settings.optBoolean("maintenance", false)
                    val blocked = settings.optBoolean("publicBlocked", false)
                    val serviceEnabled = settings.optBoolean("serviceEnabled", true)
                    val publicMessage = settings.optString("publicMessage")
                    val maintenanceMessage = settings.optString("maintenanceMessage")
                    remoteConnectionBlocked = maintenance || blocked || !serviceEnabled
                    remoteConnectionBlockMessage = listOf(maintenanceMessage, publicMessage)
                        .filter { it.isNotBlank() }.joinToString(" | ").ifBlank {
                            if (maintenance) "سرویس KianNet در حال تعمیر است."
                            else if (blocked) "دسترسی به سرویس KianNet از طرف مدیریت غیرفعال شده است."
                            else "سرویس KianNet موقتاً غیرفعال است."
                        }
                    if (remoteConnectionBlocked && mainViewModel.uiState.value.isRunning) {
                        LauncherManager.stopService(this@MainActivity)
                        toast(remoteConnectionBlockMessage)
                    }
                    val statusAnnouncement = if (maintenance || blocked || !serviceEnabled ||
                        publicMessage.isNotBlank() || maintenanceMessage.isNotBlank()) {
                        RemoteAnnouncement(
                            "وضعیت سرویس KianNet",
                            listOf(maintenanceMessage, publicMessage).filter { it.isNotBlank() }
                                .joinToString("\n\n").ifBlank {
                                    if (maintenance) "سرویس در حال تعمیر است." else "سرویس موقتاً غیرفعال است."
                                },
                            data.optString("serverTime")
                        )
                    } else null
                    val minimum = settings.optString("minimumVersion")
                    val forceUpdate = settings.optBoolean("forceUpdate", false)
                    if (forceUpdate && minimum.isNotBlank() && isVersionLower(BuildConfig.VERSION_NAME, minimum)) {
                        remoteUpdateState.value = RemoteUpdateRequirement(
                            minimum,
                            settings.optString("updateUrl").ifBlank {
                                "https://github.com/KianNet3/KianNetVPN/releases"
                            }
                        )
                    } else {
                        remoteUpdateState.value = null
                    }
                    val broadcasts = data.optJSONArray("broadcasts")
                    val broadcastAnnouncement = if (broadcasts != null && broadcasts.length() > 0) {
                        val item = broadcasts.optJSONObject(0)
                        val message = item?.optString("message").orEmpty()
                        if (message.isNotBlank()) RemoteAnnouncement(
                            item?.optString("title").orEmpty().ifBlank { "اطلاعیه KianNet" },
                            message,
                            ""
                        ) else null
                    } else null
                    // A missing broadcast must never erase the maintenance/service notice.
                    remoteAnnouncementState.value = broadcastAnnouncement ?: statusAnnouncement

                    val ads = data.optJSONArray("ads")
                    if (ads != null && ads.length() > 0 && !mainViewModel.uiState.value.isRunning &&
                        remoteAdState.value == null) {
                        for (i in 0 until ads.length()) {
                            val item = ads.optJSONObject(i) ?: continue
                            if (item.optString("placement") != "home") continue
                            val ad = RemoteAd(
                                item.optInt("id"),
                                listOf(item.optString("title"), item.optString("body"))
                                    .filter { it.isNotBlank() }.joinToString("\n"),
                                item.optString("image_url"),
                                item.optInt("duration_seconds", 8).coerceIn(1, 120),
                                item.optInt("repeat_minutes", 0).coerceAtLeast(0)
                            )
                            if (ad.text.isBlank() && ad.imageUrl.isBlank()) break
                            val key = "KIANNET_AD_LAST_SHOWN_${ad.id}"
                            val lastShown = MmkvManager.decodeSettingsLong(key, 0L)
                            val now = System.currentTimeMillis()
                            val due = if (ad.repeatMinutes > 0) {
                                lastShown == 0L || now - lastShown >= ad.repeatMinutes * 60_000L
                            } else lastShown == 0L
                            if (due) {
                                MmkvManager.encodeSettings(key, now)
                                remoteAdState.value = ad
                            }
                            break
                        }
                    }
                }.onFailure {
                    LogUtil.w(AppConfig.TAG, "KianNet cloud policy refresh failed: ${it.message}")
                }
            }
        }.start()
    }

    private fun isVersionLower(current: String, minimum: String): Boolean {
        val a = current.split(".").map { it.toIntOrNull() ?: 0 }
        val b = minimum.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(i) { 0 }
            val right = b.getOrElse(i) { 0 }
            if (left != right) return left < right
        }
        return false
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
            val running = mainViewModel.uiState.value.isRunning
            val quotaSensitive = MmkvManager.isKianNetFreeServer(guid) ||
                (!selected.isNullOrBlank() && MmkvManager.isKianNetFreeServer(selected))
            if (running && quotaSensitive) {
                toast("برای تغییر کانفیگ رایگان، ابتدا اتصال را قطع کن.")
                return
            }
            mainViewModel.updateSelectedGuid(guid)
            // Selecting a profile while disconnected must only change/persist selection.
            // Restart the VPN service only when an existing connection needs the new node.
            if (running) LauncherManager.restartService(this)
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
        title = { Text("تبلیغ KianNet") },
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
        confirmButton = {}
    )
}
