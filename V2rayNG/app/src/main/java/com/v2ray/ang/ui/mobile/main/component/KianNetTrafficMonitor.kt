package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.v2ray.ang.AppConfig
import com.v2ray.ang.core.CoreServiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.max

@Composable
fun KianNetTrafficMonitor(
    isRunning: Boolean,
    modifier: Modifier = Modifier
) {
    var uploadSpeed by remember { mutableLongStateOf(0L) }
    var downloadSpeed by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isRunning) {
        uploadSpeed = 0L
        downloadSpeed = 0L

        if (!isRunning) return@LaunchedEffect

        var previousTime = System.currentTimeMillis()

        while (true) {
            delay(1000L)

            val currentTime = System.currentTimeMillis()
            val elapsed = max(1L, currentTime - previousTime)
            previousTime = currentTime

            val stats = try {
                withContext(Dispatchers.IO) {
                    CoreServiceManager.queryAllOutboundTrafficStats()
                }
            } catch (_: Exception) {
                emptyList()
            }

            var uploaded = 0L
            var downloaded = 0L

            stats.forEach { stat ->
                if (stat.tag != AppConfig.TAG_BLOCKED) {
                    when (stat.direction) {
                        AppConfig.UPLINK -> uploaded += stat.value
                        AppConfig.DOWNLINK -> downloaded += stat.value
                    }
                }
            }

            uploadSpeed = uploaded * 1000L / elapsed
            downloadSpeed = downloaded * 1000L / elapsed
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Text(
            text = "↓ ${formatTrafficSpeed(downloadSpeed)}",
            color = Color(0xFF35B779),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )

        Text(
            text = "↑ ${formatTrafficSpeed(uploadSpeed)}",
            color = Color(0xFFFF963D),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun formatTrafficSpeed(bytesPerSecond: Long): String {
    val value = bytesPerSecond.coerceAtLeast(0L)

    return when {
        value >= 1024L * 1024L ->
            String.format("%.2f MB/s", value / (1024.0 * 1024.0))
        value >= 1024L ->
            String.format("%.1f KB/s", value / 1024.0)
        else -> "$value B/s"
    }
}
