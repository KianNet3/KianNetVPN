package com.v2ray.ang.ui.mobile.main.component

import android.net.TrafficStats
import android.os.Process
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.main.MainAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val KianOrange = Color(0xFFFF8500)
private val KianGreen = Color(0xFF35C98A)
private val KianBlack = Color(0xFF080808)
private val KianPanel = Color(0xFF171717)
private val KianText = Color(0xFFEDEDED)
private val KianMuted = Color(0xFF999999)

private data class TrafficSnapshot(
    val downloadSpeed: Long = 0L,
    val uploadSpeed: Long = 0L,
    val downloaded: Long = 0L,
    val uploaded: Long = 0L
)

private fun readTraffic(): Pair<Long, Long> {
    val uid = Process.myUid()
    val rx = TrafficStats.getUidRxBytes(uid)
    val tx = TrafficStats.getUidTxBytes(uid)

    return Pair(
        if (rx < 0L) 0L else rx,
        if (tx < 0L) 0L else tx
    )
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"

    val kb = bytes / 1024.0
    if (kb < 1024.0) {
        return String.format(Locale.US, "%.1f KB", kb)
    }

    val mb = kb / 1024.0
    if (mb < 1024.0) {
        return String.format(Locale.US, "%.2f MB", mb)
    }

    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

private fun formatSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "0 KB/s"

    val kb = bytesPerSecond / 1024.0
    if (kb < 1024.0) {
        return String.format(Locale.US, "%.1f KB/s", kb)
    }

    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB/s", mb)
}

@Composable
fun MainBottomBar(
    displayText: String,
    isRunning: Boolean,
    isDarkTheme: Boolean,
    onAction: (MainAction) -> Unit,
    onSearchClick: () -> Unit,
    onMoreMenuAction: (MainMoreMenuAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val rotationAnim = remember { Animatable(0f) }

    var traffic by remember {
        mutableStateOf(TrafficSnapshot())
    }

    var showImportMenu by remember {
        mutableStateOf(false)
    }

    var showMoreMenu by remember {
        mutableStateOf(false)
    }

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            rotationAnim.snapTo(0f)
            traffic = TrafficSnapshot()
            return@LaunchedEffect
        }

        var previous = readTraffic()
        var totalDownload = 0L
        var totalUpload = 0L

        while (true) {
            delay(1000L)

            val current = readTraffic()

            val rxDelta =
                (current.first - previous.first).coerceAtLeast(0L)

            val txDelta =
                (current.second - previous.second).coerceAtLeast(0L)

            totalDownload += rxDelta
            totalUpload += txDelta

            traffic = TrafficSnapshot(
                downloadSpeed = rxDelta,
                uploadSpeed = txDelta,
                downloaded = totalDownload,
                uploaded = totalUpload
            )

            previous = current
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(KianBlack)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(KianPanel)
                .padding(horizontal = 7.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrafficInfo(
                modifier = Modifier.weight(1f),
                title = "دانلود",
                speed = formatSpeed(traffic.downloadSpeed),
                total = formatBytes(traffic.downloaded),
                icon = "↓",
                accent = KianGreen
            )

            Box(
                modifier = Modifier
                    .size(132.dp)
                    .shadow(
                        elevation = 13.dp,
                        shape = CircleShape,
                        ambientColor = if (isRunning) {
                            KianGreen
                        } else {
                            KianOrange
                        },
                        spotColor = if (isRunning) {
                            KianGreen
                        } else {
                            KianOrange
                        }
                    )
                    .clip(CircleShape)
                    .background(
                        if (isRunning) KianGreen else KianOrange
                    )
                    .clickable {
                        if (!isRunning) {
                            scope.launch {
                                rotationAnim.animateTo(
                                    targetValue = 720f,
                                    animationSpec = tween(900)
                                )
                            }
                        }

                        onAction(MainAction.ToggleService)
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painter = painterResource(
                            if (isRunning) {
                                R.drawable.ic_stop_24dp
                            } else {
                                R.drawable.ic_play_24dp
                            }
                        ),
                        contentDescription = if (isRunning) {
                            "قطع اتصال"
                        } else {
                            "اتصال"
                        },
                        tint = Color.White,
                        modifier = Modifier
                            .size(46.dp)
                            .graphicsLayer {
                                rotationZ = rotationAnim.value
                            }
                    )

                    Spacer(modifier = Modifier.height(7.dp))

                    Text(
                        text = if (isRunning) "متصل" else "اتصال",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            TrafficInfo(
                modifier = Modifier.weight(1f),
                title = "آپلود",
                speed = formatSpeed(traffic.uploadSpeed),
                total = formatBytes(traffic.uploaded),
                icon = "↑",
                accent = KianOrange
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = displayText,
            color = if (isRunning) KianGreen else KianMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(KianPanel)
                .padding(vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomAction(
                icon = R.drawable.ic_search_24dp,
                title = "جست‌وجو",
                onClick = onSearchClick
            )

            Box {
                BottomAction(
                    icon = R.drawable.ic_add_24dp,
                    title = "افزودن",
                    onClick = {
                        showImportMenu = true
                        showMoreMenu = false
                    }
                )

                DropdownMenu(
                    expanded = showImportMenu,
                    onDismissRequest = {
                        showImportMenu = false
                    },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    ImportMenuContent(
                        onAction = { action ->
                            showImportMenu = false
                            onAction(action)
                        }
                    )
                }
            }

            Box {
                BottomAction(
                    icon = R.drawable.ic_more_vert_24dp,
                    title = "بیشتر",
                    onClick = {
                        showMoreMenu = true
                        showImportMenu = false
                    }
                )

                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = {
                        showMoreMenu = false
                    },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    MoreMenuContent { action ->
                        showMoreMenu = false
                        onMoreMenuAction(action)
                    }
                }
            }
        }
    }
}

@Composable
private fun TrafficInfo(
    modifier: Modifier = Modifier,
    title: String,
    speed: String,
    total: String,
    icon: String,
    accent: Color
) {
    Column(
        modifier = modifier.padding(horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = icon,
            color = accent,
            fontSize = 27.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            text = title,
            color = KianMuted,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(7.dp))

        Text(
            text = speed,
            color = KianText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )

        Text(
            text = total,
            color = KianMuted,
            fontSize = 10.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun BottomAction(
    icon: Int,
    title: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = title,
            tint = if (title == "افزودن") {
                KianOrange
            } else {
                KianText
            },
            modifier = Modifier.size(23.dp)
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = title,
            color = KianText,
            fontSize = 11.sp
        )
    }
}
