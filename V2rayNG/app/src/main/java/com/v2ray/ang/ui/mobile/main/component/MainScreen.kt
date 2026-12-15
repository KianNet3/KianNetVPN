package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random
import coil3.compose.AsyncImage
import android.content.Intent
import android.net.Uri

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
    var isConnecting by remember { mutableStateOf(false) }

    LaunchedEffect(isRunning) {
        if (isRunning) isConnecting = false
    }
    LaunchedEffect(Unit) {
        onAction(MainAction.FetchKianNetServers)
        var elapsedSinceRefreshMs = 0L
        while (true) {
            // Re-read the panel-controlled interval regularly. A zero value pauses
            // automatic refresh without terminating this loop, so a later panel change
            // can re-enable refresh while the app remains open.
            delay(5_000L)
            val refreshInterval = KianNetRemoteSettings.freeConfigRefreshIntervalMs()
            if (refreshInterval <= 0L) {
                elapsedSinceRefreshMs = 0L
                continue
            }
            elapsedSinceRefreshMs += 5_000L
            if (elapsedSinceRefreshMs >= refreshInterval) {
                onAction(MainAction.FetchKianNetServers)
                elapsedSinceRefreshMs = 0L
            }
        }
    }

    val displayText = mainViewModel.formatStatus(uiState.status)
    val selectedGuid = uiState.selectedGuid
    val currentServerLabel = remember(selectedGuid) { formatKianNetServerLabel(selectedGuid) }
    // The home ping is always visible; its value comes directly from the latest probe.
    var freeQuotaRemainingMs by remember { mutableStateOf<Long?>(null) }
    var quotaPolicyAvailable by remember { mutableStateOf(false) }
    var freeQuotaServerRemainingMs by remember { mutableStateOf<Long?>(null) }
    var freeQuotaSyncElapsed by remember { mutableStateOf(0L) }
    var freeQuotaServerActive by remember { mutableStateOf(false) }
    var connectionFlash by remember { mutableStateOf(false) }

    // One green multi-branch lightning flash, exactly one second after VPN becomes active.
    LaunchedEffect(isRunning) {
        if (isRunning) {
            connectionFlash = true
            delay(1_000L)
            connectionFlash = false
        } else {
            connectionFlash = false
        }
    }
    var deviceCode by remember { mutableStateOf("در حال دریافت...") }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        deviceCode = runCatching {
            withContext(Dispatchers.IO) { KianNetCloudClient.deviceCode(context) }
        }.getOrElse { "در دسترس نیست" }
    }

    // Server quota is the only source of truth. This effect fetches immediately on app
    // launch, server selection, and every connect/disconnect transition (including reinstall).
    // The UI ticker below never changes the quota; it only renders the latest server snapshot.
    LaunchedEffect(selectedGuid, isRunning) {
        val guid = selectedGuid
        if (guid.isNullOrBlank() || !MmkvManager.isKianNetFreeServer(guid)) {
            freeQuotaRemainingMs = null
            quotaPolicyAvailable = false
            freeQuotaServerRemainingMs = null
            freeQuotaServerActive = false
            freeQuotaSyncElapsed = 0L
            return@LaunchedEffect
        }

        while (true) {
            runCatching {
                withContext(Dispatchers.IO) { KianNetCloudClient.quotaStatus(context) }
            }.onSuccess { snapshot ->
                val serverRemaining = if (snapshot.enabled) {
                    snapshot.remainingMs.coerceAtLeast(0L)
                } else {
                    null
                }
                val syncNow = android.os.SystemClock.elapsedRealtime()
                // The server is authoritative. Accept quota increases and daily resets
                // immediately; the local ticker projects this fresh snapshot between polls.
                val reconciledRemaining = serverRemaining
                freeQuotaServerRemainingMs = reconciledRemaining
                freeQuotaRemainingMs = reconciledRemaining
                quotaPolicyAvailable = true
                freeQuotaServerActive = snapshot.active
                freeQuotaSyncElapsed = syncNow
            }.onFailure {
                freeQuotaRemainingMs = null
                freeQuotaServerRemainingMs = null
                quotaPolicyAvailable = false
                freeQuotaServerActive = false
            }
            // Reconcile with the server regularly; reconnecting never waits for this interval
            // because isRunning is a key and the first request above is immediate.
            // Reconcile frequently; the monotonic local ticker renders every second.
            delay(5_000L)
        }
    }

    // A separate display-only ticker sits over the server timer. It derives every frame from
    // the immutable server snapshot + monotonic elapsedRealtime, never from the previous tick.
    // That prevents accumulated drift and makes process restarts/reinstalls rehydrate from server.
    LaunchedEffect(isRunning, selectedGuid, freeQuotaServerActive, freeQuotaServerRemainingMs, freeQuotaSyncElapsed) {
        val guid = selectedGuid
        // The VPN running state controls the visible countdown. Do not freeze the
        // timer merely because a status poll briefly reports an inactive/stale session.
        if (!isRunning || guid.isNullOrBlank() ||
            !MmkvManager.isKianNetFreeServer(guid)) return@LaunchedEffect

        val serverSnapshotMs = freeQuotaServerRemainingMs ?: return@LaunchedEffect
        val snapshotElapsedRealtime = freeQuotaSyncElapsed
        while (true) {
            val now = android.os.SystemClock.elapsedRealtime()
            val elapsedSinceSnapshot = (now - snapshotElapsedRealtime).coerceAtLeast(0L)
            freeQuotaRemainingMs = (serverSnapshotMs - elapsedSinceSnapshot).coerceAtLeast(0L)

            // Align updates to whole-second boundaries. The displayed value is always
            // recomputed from elapsedRealtime, so delayed frames never accumulate timer drift.
            delay((1_000L - (now % 1_000L)).coerceAtLeast(1L))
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
                        val connectionColor = androidx.compose.ui.graphics.Color(0xFF168CFF)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Text(
                                "KianNet",
                                color = androidx.compose.ui.graphics.Color(0xFF168CFF),
                                style = androidx.compose.material3.MaterialTheme.typography.headlineLarge
                            )
                            Text(
                                "اتصال سریع و پایدار",
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                            )
                            androidx.compose.foundation.layout.Spacer(Modifier.height(14.dp))
                            if (isRunning && currentServerLabel != null) {
                                Text(
                                    currentServerLabel,
                                    color = Color.White,
                                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium
                                )
                            }
                            androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
                            Box(
                                modifier = Modifier.size(230.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ConnectionLightningOverlay(isConnecting = isConnecting && !isRunning, isConnectedFlash = connectionFlash)
                                Box(
                                    modifier = Modifier
                                        .size(150.dp)
                                        .clip(CircleShape)
                                        .shadow(18.dp, CircleShape)
                                        .background(androidx.compose.ui.graphics.Color(0xFF101A2D), CircleShape)
                                        .border(3.dp, if (isRunning) Color(0xFF20D66B) else connectionColor, CircleShape)
                                        .clickable {
                                            if (isRunning) {
                                                isConnecting = false
                                            } else {
                                                isConnecting = true
                                            }
                                            onAction(MainAction.ToggleService)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(imageVector = Icons.Filled.PowerSettingsNew, contentDescription = "اتصال", tint = if (isRunning) Color(0xFF20D66B) else connectionColor, modifier = Modifier.size(86.dp))
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .width(230.dp)
                                    .height(30.dp)
                                    .padding(end = 20.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                androidx.compose.foundation.layout.Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = selectedGuid != null && !uiState.isTesting) {
                                            mainViewModel.testCurrentServerRealPing()
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Ping", color = Color.White, fontSize = 12.sp)
                                    androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                                    Text(
                                        when {
                                            uiState.isTesting -> "درحال تست..."
                                            uiState.livePingMillis != null -> "${uiState.livePingMillis} ms"
                                            else -> "-- ms"
                                        },
                                        color = if (uiState.livePingMillis != null) Color(0xFF20D66B) else Color.White.copy(alpha = 0.78f),
                                        fontSize = 11.sp,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                if (isRunning) "اتصال برقرار است" else "برای اتصال لمس کنید",
                                color = connectionColor,
                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "کد دستگاه شما: $deviceCode",
                                color = androidx.compose.ui.graphics.Color(0xFF9B7CFF),
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                            )
                            if (quotaPolicyAvailable) {
                                freeQuotaRemainingMs?.let { remaining ->
                                    val seconds = remaining.coerceAtLeast(0L) / 1000L
                                    Text(
                                        "سهمیه باقی‌مانده: %02d:%02d".format(seconds / 60L, seconds % 60L),
                                        color = androidx.compose.ui.graphics.Color(0xFF4F9BFF)
                                    )
                                }
                            } else {
                                Text(
                                    "دستور از پنل",
                                    color = androidx.compose.ui.graphics.Color(0xFF9B7CFF)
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
                        .heightIn(max = 560.dp)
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
                        .heightIn(max = 560.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0B1020))
                        .border(1.dp, Color(0xFF526BFF), RoundedCornerShape(14.dp))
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


private fun formatKianNetServerLabel(guid: String?): String? {
    if (guid.isNullOrBlank()) return null

    val profile = MmkvManager.decodeServerConfig(guid) ?: return null
    // Imported, subscription and dedicated configs must always retain their own names.
    if (!MmkvManager.isKianNetFreeServer(guid)) return profile.remarks
    // Only the dedicated KianNet Free group receives KianNet numbering.
    val freeServers = MmkvManager.decodeServerList("KIANNET_FREE_CONFIGS")
    val serial = freeServers.indexOf(guid).takeIf { it >= 0 }?.plus(1) ?: return profile.remarks
    val raw = profile.remarks.orEmpty()
    val flag = raw.codePoints().toArray().toList()
        .windowed(2)
        .firstOrNull { pair -> pair.all { cp -> cp in 0x1F1E6..0x1F1FF } }
        ?.let { String(Character.toChars(it[0])) + String(Character.toChars(it[1])) }
        .orEmpty()

    return "${if (flag.isNotEmpty()) "$flag " else ""}KianNet ${serial.toString().padStart(3, '0')}"
}

@Composable
private fun ConnectionLightningOverlay(
    isConnecting: Boolean,
    isConnectedFlash: Boolean
) {
    val effectMode = when {
        isConnectedFlash -> 2
        isConnecting -> 1
        else -> 0
    }
    var pulse by remember { mutableIntStateOf(0) }

    LaunchedEffect(effectMode) {
        if (effectMode == 0) {
            pulse = 0
        } else {
            while (true) {
                pulse++
                delay(if (effectMode == 1) 115L else 85L)
            }
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        if (effectMode == 0) return@Canvas

        val cx = size.width / 2f
        val cy = size.height / 2f
        val flicker = when (pulse % 4) {
            0 -> 0.72f
            1 -> 1.00f
            2 -> 0.84f
            else -> 0.94f
        }
        val electric = if (effectMode == 1) Color(0xFF9B42FF) else Color(0xFF16F36B)
        val core = if (effectMode == 1) Color(0xFFF1DFFF) else Color(0xFFD8FFE5)

        fun lightning(points: List<Offset>, glowWidth: Float, bodyWidth: Float, alpha: Float) {
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(
                path,
                electric.copy(alpha = alpha * 0.30f),
                style = Stroke(width = glowWidth)
            )
            drawPath(
                path,
                electric.copy(alpha = alpha),
                style = Stroke(width = bodyWidth)
            )
            drawPath(
                path,
                core.copy(alpha = alpha),
                style = Stroke(width = (bodyWidth * 0.25f).coerceAtLeast(2.5f))
            )
        }

        if (effectMode == 1) {
            // Several oversized, thick electric strikes flicker behind the power key
            // for the entire real connection attempt.
            val w = size.width
            val h = size.height
            val strikes = listOf(
                listOf(Offset(cx - w * 0.10f, cy - h * 0.47f), Offset(cx - w * 0.02f, cy - h * 0.29f), Offset(cx - w * 0.18f, cy - h * 0.23f), Offset(cx - w * 0.09f, cy - h * 0.06f), Offset(cx - w * 0.29f, cy + h * 0.03f)),
                listOf(Offset(cx + w * 0.10f, cy - h * 0.47f), Offset(cx + w * 0.03f, cy - h * 0.30f), Offset(cx + w * 0.20f, cy - h * 0.23f), Offset(cx + w * 0.10f, cy - h * 0.06f), Offset(cx + w * 0.31f, cy + h * 0.02f)),
                listOf(Offset(cx - w * 0.46f, cy - h * 0.20f), Offset(cx - w * 0.28f, cy - h * 0.13f), Offset(cx - w * 0.36f, cy + h * 0.01f), Offset(cx - w * 0.20f, cy + h * 0.08f), Offset(cx - w * 0.31f, cy + h * 0.25f)),
                listOf(Offset(cx + w * 0.46f, cy - h * 0.18f), Offset(cx + w * 0.28f, cy - h * 0.11f), Offset(cx + w * 0.37f, cy + h * 0.02f), Offset(cx + w * 0.20f, cy + h * 0.10f), Offset(cx + w * 0.31f, cy + h * 0.27f)),
                listOf(Offset(cx - w * 0.16f, cy + h * 0.47f), Offset(cx - w * 0.09f, cy + h * 0.29f), Offset(cx - w * 0.22f, cy + h * 0.22f), Offset(cx - w * 0.09f, cy + h * 0.08f)),
                listOf(Offset(cx + w * 0.16f, cy + h * 0.47f), Offset(cx + w * 0.08f, cy + h * 0.29f), Offset(cx + w * 0.22f, cy + h * 0.21f), Offset(cx + w * 0.09f, cy + h * 0.08f))
            )
            strikes.forEachIndexed { index, points ->
                val variation = if ((pulse + index) % 3 == 0) 0.72f else flicker
                lightning(points, 31f, 13f, variation)
            }
        } else {
            // A single large, multi-branch green confirmation strike for one second.
            val main = listOf(
                Offset(cx - size.width * 0.06f, cy - size.height * 0.47f),
                Offset(cx + size.width * 0.04f, cy - size.height * 0.19f),
                Offset(cx - size.width * 0.04f, cy - size.height * 0.10f),
                Offset(cx + size.width * 0.06f, cy + size.height * 0.10f),
                Offset(cx - size.width * 0.08f, cy + size.height * 0.47f)
            )
            lightning(main, 42f, 17f, flicker)
            val branches = listOf(
                listOf(main[1], Offset(cx + size.width * 0.28f, cy - size.height * 0.38f), Offset(cx + size.width * 0.45f, cy - size.height * 0.34f)),
                listOf(main[2], Offset(cx - size.width * 0.30f, cy - size.height * 0.13f), Offset(cx - size.width * 0.45f, cy - size.height * 0.07f)),
                listOf(main[3], Offset(cx + size.width * 0.29f, cy + size.height * 0.30f), Offset(cx + size.width * 0.44f, cy + size.height * 0.25f)),
                listOf(main[3], Offset(cx - size.width * 0.29f, cy + size.height * 0.20f), Offset(cx - size.width * 0.43f, cy + size.height * 0.15f)),
                listOf(main[1], Offset(cx - size.width * 0.26f, cy - size.height * 0.35f), Offset(cx - size.width * 0.40f, cy - size.height * 0.30f))
            )
            branches.forEach { lightning(it, 25f, 10f, flicker) }
        }
    }
}
