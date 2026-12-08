package com.v2ray.ang.ui.mobile.main.component

import android.content.Intent
import android.net.Uri

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.handler.KianNetAdminPolicy
import com.v2ray.ang.handler.KianNetFreeQuotaManager
import com.v2ray.ang.handler.KianNetRemoteSettings
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.QRCodeDialog
import com.v2ray.ang.ui.mobile.compose.SubscriptionUpdateDialog
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.vm.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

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

    LaunchedEffect(Unit) {
        onAction(MainAction.FetchKianNetServers)
        while (true) {
            delay(KianNetRemoteSettings.freeConfigRefreshIntervalMs())
            onAction(MainAction.FetchKianNetServers)
        }
    }

    LaunchedEffect(isRunning) {
        if (isRunning) {
            while (true) {
                mainViewModel.requestLivePing()
                delay(30_000L)
            }
        }
    }
    val displayText = mainViewModel.formatStatus(uiState.status)
    val selectedGuid = uiState.selectedGuid
    val context = LocalContext.current
    var adminPolicy by remember { mutableStateOf(KianNetAdminPolicy.current()) }

    LaunchedEffect(Unit) {
        while (true) {
            KianNetAdminPolicy.refresh()?.let { policy ->
                adminPolicy = policy
                KianNetFreeQuotaManager.configure(
                    policy.freeQuotaEnabled,
                    policy.freeQuotaTotalMinutes,
                    policy.freeQuotaFirstSessionMinutes
                )
                KianNetRemoteSettings.configureFreeConfigRefreshMinutes(
                    policy.freeConfigRefreshMinutes
                )
            }
            delay(60_000L)
        }
    }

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
            KianNetFreeQuotaManager.stop()
            KianNetFreeQuotaManager.refreshRemoteStatus(context)
            while (true) {
                freeQuotaRemainingMs = KianNetFreeQuotaManager.remainingMs()
                delay(1000L)
            }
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
                delay(250L)
            }
        } finally {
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
                                    .size(150.dp)
                                    .clip(CircleShape)
                                    .background(connectionColor.copy(alpha = 0.13f))
                                    .border(3.dp, connectionColor, CircleShape)
                                    .clickable {
                                        if (adminPolicy.requiresUpdate) {
                                            if (adminPolicy.updateUrl.isNotBlank()) {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(adminPolicy.updateUrl))
                                                )
                                            } else {
                                                mainViewModel.toastError(
                                                    "برای اتصال، نسخه ${adminPolicy.latestVersionName} را نصب کنید"
                                                )
                                            }
                                        } else if (!adminPolicy.connectionAllowed) {
                                            mainViewModel.toastError(adminPolicy.message)
                                        } else {
                                            onAction(MainAction.ToggleService)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(Modifier.size(88.dp)) {
                                    val stroke = size.minDimension * 0.10f
                                    // Power symbol: open arc faces upward, with a clear gap
                                    // between the raised center stem and the circular arc.
                                    drawArc(
                                        color = connectionColor,
                                        startAngle = 315f,
                                        sweepAngle = 270f,
                                        useCenter = false,
                                        topLeft = Offset(size.width * 0.12f, size.height * 0.12f),
                                        size = androidx.compose.ui.geometry.Size(size.width * 0.76f, size.height * 0.76f),
                                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                                    )
                                    drawLine(
                                        color = connectionColor,
                                        start = Offset(size.width / 2f, size.height * 0.015f),
                                        end = Offset(size.width / 2f, size.height * 0.19f),
                                        strokeWidth = stroke,
                                        cap = StrokeCap.Round
                                    )
                                }
                            }
                            androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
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
                            freeQuotaRemainingMs?.let { remaining ->
                                val seconds = (remaining.coerceAtLeast(0L) + 999L) / 1000L
                                Text(
                                    "سهمیه رایگان: %02d:%02d".format(seconds / 60L, seconds % 60L),
                                    color = androidx.compose.ui.graphics.Color(0xFF35C98A)
                                )
                            }
                            Text(
                                if (!adminPolicy.connectionAllowed) {
                                    when {
                                        adminPolicy.maintenance -> "سرویس در حال تعمیر است"
                                        adminPolicy.blocked -> "دسترسی سرویس موقتاً مسدود است"
                                        else -> "سرویس توسط مدیریت غیرفعال شده است"
                                    }
                                } else adminPolicy.message,
                                color = if (adminPolicy.connectionAllowed)
                                    androidx.compose.ui.graphics.Color(0xFF35C98A)
                                else androidx.compose.ui.graphics.Color(0xFFFF8500),
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                            )
                            if (adminPolicy.adEnabled && adminPolicy.adText.isNotBlank()) {
                                androidx.compose.material3.Surface(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
                                    color = androidx.compose.ui.graphics.Color(0xFFFF8500).copy(alpha = 0.14f),
                                    shape = androidx.compose.material3.MaterialTheme.shapes.medium
                                ) {
                                    Text(
                                        adminPolicy.adText,
                                        modifier = Modifier.padding(10.dp),
                                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            if (adminPolicy.announcementEnabled &&
                                (adminPolicy.announcementTitle.isNotBlank() || adminPolicy.announcementText.isNotBlank())
                            ) {
                                androidx.compose.material3.Surface(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
                                    shape = androidx.compose.material3.MaterialTheme.shapes.medium
                                ) {
                                    Column(Modifier.padding(10.dp)) {
                                        if (adminPolicy.announcementTitle.isNotBlank()) {
                                            Text(
                                                adminPolicy.announcementTitle,
                                                style = androidx.compose.material3.MaterialTheme.typography.titleSmall
                                            )
                                        }
                                        if (adminPolicy.announcementText.isNotBlank()) {
                                            Text(adminPolicy.announcementText)
                                        }
                                    }
                                }
                            }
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

                if (showMoreMenu) {
                    Dialog(
                        onDismissRequest = { showMoreMenu = false },
                        properties = DialogProperties(usePlatformDefaultWidth = false)
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth(0.94f)
                                .padding(vertical = 12.dp),
                            shape = androidx.compose.material3.MaterialTheme.shapes.extraLarge,
                            tonalElevation = 8.dp
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "همه گزینه‌ها",
                                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
                                )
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
        }
    }
}
