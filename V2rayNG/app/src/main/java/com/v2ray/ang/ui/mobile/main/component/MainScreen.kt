package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.handler.KianNetFreeQuotaManager
import com.v2ray.ang.handler.KianNetCloudClient
import com.v2ray.ang.handler.KianNetRemoteSettings
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.QRCodeDialog
import com.v2ray.ang.ui.mobile.compose.SubscriptionUpdateDialog
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.vm.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import coil3.compose.AsyncImage
import android.content.Intent
import android.net.Uri
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast

// Set these source constants to publish a home-screen image ad without connecting an admin panel.
private const val HOME_AD_IMAGE_URL = ""
private const val HOME_AD_CLICK_URL = ""

@Composable
fun MainScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val groups = uiState.groups
    val isLoading by mainViewModel.isLoading.collectAsStateWithLifecycle()
    val isRunning = uiState.isRunning
    val context = LocalContext.current
    val deviceCode = remember(context) {
        runCatching { KianNetCloudClient.deviceId(context) }.getOrDefault("در انتظار شناسه دستگاه")
    }

    // Pull admin-controlled policy and register this installation with the central API.
    LaunchedEffect(Unit) {
        runCatching {
            withContext(Dispatchers.IO) {
                val settings = KianNetCloudClient.bootstrap()
                KianNetFreeQuotaManager.configure(
                    enabled = settings.optBoolean("freeQuotaEnabled", true),
                    totalMinutes = settings.optInt("freeQuotaTotalMinutes", 70),
                    firstSessionMinutes = settings.optInt("freeQuotaFirstSessionMinutes", 40)
                )
                KianNetCloudClient.registerDevice(context)
            }
        }.onFailure { mainViewModel.toastError("ارتباط با سرور مرکزی برقرار نشد: ${it.message.orEmpty()}") }
    }

    LaunchedEffect(Unit) {
        onAction(MainAction.FetchKianNetServers)
        while (true) {
            delay(KianNetRemoteSettings.freeConfigRefreshIntervalMs())
            onAction(MainAction.FetchKianNetServers)
        }
    }

    LaunchedEffect(isRunning, uiState.selectedGuid) {
        if (isRunning) {
            var lastHeartbeatAt = 0L
            while (true) {
                val guid = uiState.selectedGuid
                if (!guid.isNullOrBlank() && MmkvManager.isKianNetFreeServer(guid) &&
                    System.currentTimeMillis() - lastHeartbeatAt >= 30_000L
                ) {
                    lastHeartbeatAt = System.currentTimeMillis()
                    val quota = runCatching {
                        withContext(Dispatchers.IO) { KianNetCloudClient.heartbeat(context) }
                    }.getOrNull()
                    if (quota != null && !quota.active && quota.remainingMs <= 0L) {
                        onAction(MainAction.ToggleService)
                        mainViewModel.toastError("سهمیه اتصال شما در سرور به پایان رسید")
                        break
                    }
                }
                delay(10_000L)
            }
        }
    }
    val displayText = mainViewModel.formatStatus(uiState.status)
    val selectedGuid = uiState.selectedGuid
    var freeQuotaRemainingMs by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(isRunning, selectedGuid) {
        val guid = selectedGuid
        if (guid.isNullOrBlank() ||
            !MmkvManager.isKianNetFreeServer(guid) ||
            !KianNetFreeQuotaManager.isEnabled()
        ) {
            KianNetFreeQuotaManager.stop()
            freeQuotaRemainingMs = null
            return@LaunchedEffect
        }

        if (!isRunning) {
            withContext(Dispatchers.IO) { KianNetCloudClient.stop(context) }
            KianNetFreeQuotaManager.stop()
            freeQuotaRemainingMs = KianNetFreeQuotaManager.remainingMs()
            return@LaunchedEffect
        }

        val cloudStarted = runCatching {
            withContext(Dispatchers.IO) { KianNetCloudClient.start(context) }
        }.getOrNull()
        if (cloudStarted == null || !cloudStarted.active || cloudStarted.remainingMs <= 0L) {
            onAction(MainAction.ToggleService)
            mainViewModel.toastError("سهمیه یا ارتباط سرور مرکزی در دسترس نیست")
            return@LaunchedEffect
        }

        KianNetFreeQuotaManager.start(guid) { totalExhausted ->
            val remainingMinutes = KianNetFreeQuotaManager.remainingMs() / 60_000L
            onAction(MainAction.ToggleService)
            mainViewModel.toastError(
                if (totalExhausted) {
                    "سهمیه روزانه پوشه رایگان تمام شد؛ سهمیه فردا ساعت ۰۰:۰۰ شارژ می‌شود"
                } else {
                    "زمان اتصال اول تمام شد؛ $remainingMinutes دقیقه باقی مانده است. برای اتصال دوم دوباره وصل شوید"
                }
            )
        }

        try {
            while (true) {
                freeQuotaRemainingMs = KianNetFreeQuotaManager.remainingMs()
                delay(1000L)
            }
        } finally {
            withContext(Dispatchers.IO) { KianNetCloudClient.stop(context) }
            KianNetFreeQuotaManager.stop()
        }
    }
    val doubleColumnDisplay = uiState.doubleColumnDisplay
    val confirmRemove = uiState.confirmRemove
    val shareQRCodeBitmap = uiState.shareQRCodeBitmap
    val isDarkTheme = LocalDarkTheme.current

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var selectedQuickTab by rememberSaveable { mutableStateOf("home") }
    LaunchedEffect(selectedQuickTab) {
        when (selectedQuickTab) {
            "all" -> selectedQuickTab = "home"
            "favorites" -> selectedQuickTab = "configs"
            "home", "configs", "history" -> Unit
            else -> selectedQuickTab = "home"
        }
    }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(selectedQuickTab) {
        if (selectedQuickTab == "home" && showSearch) {
            showSearch = false
            onAction(MainAction.Search(""))
        }
    }
    val searchQuery = uiState.searchQuery

    var showDelAllConfirm by remember { mutableStateOf(false) }
    var showDelDuplicateConfirm by remember { mutableStateOf(false) }
    var showDelInvalidConfirm by remember { mutableStateOf(false) }

    var showImportMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    var showRemoveConfirm by rememberSaveable(
        stateSaver = ServerDeleteTarget.Saver
    ) {
        mutableStateOf<ServerDeleteTarget?>(null)
    }

    var showUpdateSubDialog by remember { mutableStateOf(false) }

    var shareTarget by remember {
        mutableStateOf<Triple<String, ProfileItem, Boolean>?>(null)
    }

    val removeServer: (String, String) -> Unit = { guid, profileName ->
        if (MmkvManager.isKianNetFreeServer(guid)) {
            mainViewModel.toastError("حذف کانفیگ‌های رایگان KianNet غیرفعال است")
        } else if (confirmRemove) {
            showRemoveConfirm = ServerDeleteTarget(guid, profileName)
        } else {
            onAction(MainAction.RemoveServer(guid))
        }
    }

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { groups.size.coerceAtLeast(1) }
    )

    LaunchedEffect(groups, uiState.selectedGroupId) {
        if (groups.isEmpty()) return@LaunchedEffect

        val selectedIndex = groups
            .indexOfFirst { it.id == uiState.selectedGroupId }
            .takeIf { it >= 0 } ?: 0

        if (!pagerState.isScrollInProgress &&
            pagerState.settledPage != selectedIndex
        ) {
            pagerState.scrollToPage(selectedIndex)
        }
    }

    val latestGroups by rememberUpdatedState(groups)

    var bottomBarHeightPx by remember {
        mutableIntStateOf(0)
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val currentGroups = latestGroups
                if (page in currentGroups.indices) {
                    onAction(
                        MainAction.SelectGroup(currentGroups[page].id)
                    )
                }
            }
    }

    MainDialogs(
        showDelAllConfirm = showDelAllConfirm,
        onDismissDelAll = {
            showDelAllConfirm = false
        },
        onConfirmDelAll = {
            showDelAllConfirm = false
            onAction(MainAction.RemoveAllServers)
        },
        showDelDuplicateConfirm = showDelDuplicateConfirm,
        onDismissDelDuplicate = {
            showDelDuplicateConfirm = false
        },
        onConfirmDelDuplicate = {
            showDelDuplicateConfirm = false
            onAction(MainAction.RemoveDuplicateServers)
        },
        showDelInvalidConfirm = showDelInvalidConfirm,
        onDismissDelInvalid = {
            showDelInvalidConfirm = false
        },
        onConfirmDelInvalid = {
            showDelInvalidConfirm = false
            onAction(MainAction.RemoveInvalidServers)
        },
        showRemoveConfirm = showRemoveConfirm,
        onDismissRemove = {
            showRemoveConfirm = null
        },
        onConfirmRemove = { guid ->
            showRemoveConfirm = null
            onAction(MainAction.RemoveServer(guid))
        }
    )

    if (shareTarget != null) {
        val (guid, profile, more) = shareTarget!!

        ShareMethodDialog(
            guid = guid,
            profile = profile,
            more = more,
            onDismiss = {
                shareTarget = null
            },
            onAction = onAction,
            onRemove = removeServer
        )
    }

    if (shareQRCodeBitmap != null) {
        QRCodeDialog(
            bitmap = shareQRCodeBitmap,
            onDismiss = {
                onAction(MainAction.DismissQRCodeDialog)
            }
        )
    }

    if (showUpdateSubDialog) {
        SubscriptionUpdateDialog(
            subId = uiState.selectedGroupId,
            onLoadingStateChanged = { loading ->
                mainViewModel.setLoading(loading)
            },
            onUpdated = {
                onAction(MainAction.RefreshGroups)
            },
            onDismiss = {
                showUpdateSubDialog = false
            }
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            MainDrawerContent(
                drawerState = drawerState,
                onNavigate = { route ->
                    scope.launch {
                        drawerState.close()
                    }
                    onNavigate(route)
                }
            )
        }
    ) {
        Scaffold(
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
            topBar = {
                MainTopBar(
                    isLoading = isLoading,
                    showSearch = showSearch,
                    searchQuery = searchQuery,
                    onSearchQueryChange = {
                        onAction(MainAction.Search(it))
                    },
                    onSearchClose = {
                        onAction(MainAction.Search(""))
                        showSearch = false
                    },
                    onMenuClick = {
                        scope.launch {
                            drawerState.open()
                        }
                    },
                    onSearchClick = { showSearch = true },
                    onAddClick = {
                        showImportMenu = true
                        showMoreMenu = false
                    },
                    onMoreClick = {
                        showMoreMenu = true
                        showImportMenu = false
                    },
                    showConfigActions = selectedQuickTab != "home"
                )
            },
            floatingActionButton = {}
        ) { innerPadding ->

            val layoutDirection = LocalLayoutDirection.current

            val bottomBarHeight = with(LocalDensity.current) {
                bottomBarHeightPx.toDp()
            }

            Box(
                modifier = Modifier.fillMaxSize()
            ) {

                if (selectedQuickTab == "home") {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = innerPadding.calculateTopPadding(),
                                bottom = bottomBarHeight
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val connectionColor = if (isRunning) {
                            androidx.compose.ui.graphics.Color(0xFF35C98A)
                        } else {
                            androidx.compose.ui.graphics.Color(0xFFFF8500)
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Text(
                                "KianNet",
                                color = androidx.compose.ui.graphics.Color(0xFFFF8500),
                                style = androidx.compose.material3.MaterialTheme.typography.headlineLarge
                            )
                            Text(
                                "اتصال سریع و پایدار",
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                            )
                            androidx.compose.foundation.layout.Spacer(Modifier.height(26.dp))
                            Box(
                                modifier = Modifier
                                    .size(158.dp)
                                    .clip(CircleShape)
                                    .background(androidx.compose.ui.graphics.Color(0xFF080A12))
                                    .border(10.dp, connectionColor, CircleShape)
                                    .clickable { onAction(MainAction.ToggleService) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(android.R.drawable.ic_lock_power_off),
                                    contentDescription = "دکمه پاور و اتصال",
                                    tint = connectionColor,
                                    modifier = Modifier.size(76.dp)
                                )
                            }
                            androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(end = 64.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Button(
                                    onClick = { onAction(MainAction.TestCurrentServer) },
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)
                                ) {
                                    Text("Ping")
                                }
                            }
                            androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
                            Text(
                                if (isRunning) "اتصال برقرار است" else "برای اتصال لمس کنید",
                                color = connectionColor,
                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium
                            )
                            if (isRunning && uiState.livePingMillis != null) {
                                Text(
                                    "پینگ: ${uiState.livePingMillis} ms",
                                    color = androidx.compose.ui.graphics.Color(0xFF35C98A)
                                )
                            }
                            Text(
                                "کد آیدی: $deviceCode",
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                modifier = Modifier.clickable {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("KianNet Device ID", deviceCode))
                                    Toast.makeText(context, "کد آیدی کپی شد", Toast.LENGTH_SHORT).show()
                                }
                            )
                            freeQuotaRemainingMs?.let { remaining ->
                                val seconds = remaining.coerceAtLeast(0L) / 1000L
                                Text(
                                    "سهمیه رایگان: %02d:%02d".format(seconds / 60L, seconds % 60L),
                                    color = androidx.compose.ui.graphics.Color(0xFF35C98A)
                                )
                            }
                            Text(
                                displayText,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                } else if (groups.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = innerPadding.calculateStartPadding(
                                    layoutDirection
                                ),
                                top = innerPadding.calculateTopPadding(),
                                end = innerPadding.calculateEndPadding(
                                    layoutDirection
                                )
                            )
                    ) {
                        if (selectedQuickTab == "configs") {
                            androidx.compose.foundation.layout.Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onAction(MainAction.FetchKianNetServers) },
                                    enabled = !isLoading,
                                    modifier = Modifier.weight(1f)
                                ) { Text("به‌روزرسانی کانفیگ‌ها") }
                                Button(
                                    onClick = { onAction(MainAction.FindBestKianNetServer) },
                                    enabled = !uiState.isTesting,
                                    modifier = Modifier.weight(1f)
                                ) { Text("پینگ و انتخاب بهترین") }
                            }
                        }

                        if (groups.size > 1) {
                            GroupTabBar(
                                groups = groups,
                                selectedTabIndex = pagerState.currentPage
                                    .coerceIn(0, groups.lastIndex),
                                mainViewModel = mainViewModel,
                                onTabClick = { targetIndex ->
                                    scope.launch {
                                        pagerState.navigateToPageOptimized(
                                            targetPage = targetIndex,
                                            animateAdjacentPage = true
                                        )
                                    }
                                }
                            )
                        }



                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f),
                            userScrollEnabled = true,
                            beyondViewportPageCount = 1,
                            key = { page ->
                                groups.getOrNull(page)?.id
                                    ?: "group-page-$page"
                            }
                        ) { page ->

                            val group = groups.getOrNull(page)
                                ?: return@HorizontalPager

                            GroupPagerPage(
                                groupId = group.id,
                                mainViewModel = mainViewModel,
                                selectedGuid = selectedGuid,
                                locateTarget = uiState.locateTarget,
                                doubleColumnDisplay = doubleColumnDisplay,
                                searchQuery = searchQuery,
                                serverFilter = if (selectedQuickTab == "history") "history" else "all",
                                onSelectServer = { guid ->
                                    onAction(MainAction.SelectServer(guid))
                                },
                                onEditServer = { guid, profile ->
                                    if (MmkvManager.isKianNetFreeServer(guid)) {
                                        mainViewModel.toastError("ویرایش کانفیگ‌های رایگان KianNet غیرفعال است")
                                    } else {
                                        onAction(
                                            MainAction.EditServer(guid, profile)
                                        )
                                    }
                                },
                                onShareServer = { guid, profile ->
                                    if (MmkvManager.isKianNetFreeServer(guid)) {
                                        mainViewModel.toastError("کانفیگ‌های رایگان KianNet قابل کپی یا اشتراک‌گذاری نیستند")
                                    } else {
                                        shareTarget = Triple(
                                            guid,
                                            profile,
                                            false
                                        )
                                    }
                                },
                                onMoreServer = { guid, profile ->
                                    if (MmkvManager.isKianNetFreeServer(guid)) {
                                        mainViewModel.toastError("کانفیگ‌های رایگان KianNet قابل کپی یا اشتراک‌گذاری نیستند")
                                    } else {
                                        shareTarget = Triple(
                                            guid,
                                            profile,
                                            true
                                        )
                                    }
                                },
                                onRemoveServer = removeServer,
                                contentPadding = PaddingValues(
                                    start = 0.dp,
                                    top = 0.dp,
                                    end = 0.dp,
                                    bottom = bottomBarHeight + 8.dp
                                )
                            )
                        }
                    }
                }

                if (selectedQuickTab == "home" && HOME_AD_IMAGE_URL.isNotBlank()) {
                    val context = LocalContext.current
                    AsyncImage(
                        model = HOME_AD_IMAGE_URL,
                        contentDescription = "تبلیغ KianNet",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                bottom = bottomBarHeight + 12.dp
                            )
                            .fillMaxWidth()
                            .height(82.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                if (HOME_AD_CLICK_URL.startsWith("https://") ||
                                    HOME_AD_CLICK_URL.startsWith("http://")
                                ) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(HOME_AD_CLICK_URL))
                                        )
                                    }
                                }
                            }
                    )
                }

                MainBottomBar(
                    displayText = displayText,
                    isRunning = isRunning,
                livePingMillis = uiState.livePingMillis,
                    freeQuotaRemainingMs = freeQuotaRemainingMs,
                    isDarkTheme = isDarkTheme,
                    onAction = onAction,
                    selectedQuickTab = selectedQuickTab,
                    onQuickTabSelected = { selectedQuickTab = it },
                    onSettingsClick = { onNavigate(MainDestination.Settings) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged {
                            bottomBarHeightPx = it.height
                        }
                )

                DropdownMenu(
                    expanded = showImportMenu,
                    onDismissRequest = {
                        showImportMenu = false
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = bottomBarHeight)
                ) {
                    ImportMenuContent(
                        onAction = { action ->
                            showImportMenu = false
                            onAction(action)
                        }
                    )
                }

                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = {
                        showMoreMenu = false
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = bottomBarHeight)
                ) {
                    MoreMenuContent(
                        onSelected = { action ->
                            showMoreMenu = false

                            when (action) {
                                MainMoreMenuAction.RestartService ->
                                    onAction(MainAction.RestartService)

                                MainMoreMenuAction.DeleteAll ->
                                    showDelAllConfirm = true

                                MainMoreMenuAction.DeleteDuplicate ->
                                    showDelDuplicateConfirm = true

                                MainMoreMenuAction.DeleteInvalid ->
                                    showDelInvalidConfirm = true

                                MainMoreMenuAction.ExportAll ->
                                    onAction(MainAction.ExportAll)

                                MainMoreMenuAction.LocateSelected ->
                                    onAction(MainAction.LocateSelectedServer)

                                MainMoreMenuAction.SortByTestResults ->
                                    onAction(MainAction.SortByTestResults)

                                MainMoreMenuAction.TestAll ->
                                    onAction(MainAction.TestAllServers)

                                MainMoreMenuAction.TestAllRealPing ->
                                    onAction(MainAction.TestRealAllServers)

                                MainMoreMenuAction.UpdateSubscriptions ->
                                    showUpdateSubDialog = true
                            }
                        }
                    )
                }
            }
        }
    }
}
