package com.v2ray.ang.ui.mobile.main.component

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.main.MainAction

private val KianOrange = Color(0xFFFF8500)
private val KianGreen = Color(0xFF35C98A)
private val KianBlack = Color(0xFF080808)
private val KianPanel = Color(0xFF141414)
private val KianPanelRaised = Color(0xFF1B1B1B)
private val KianMuted = Color(0xFFAAAAAA)

@Composable
fun MainBottomBar(
    displayText: String,
    isRunning: Boolean,
    livePingMillis: Long?,
    freeQuotaRemainingMs: Long?,
    isDarkTheme: Boolean,
    onAction: (MainAction) -> Unit,
    selectedQuickTab: String,
    onQuickTabSelected: (String) -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val statusColor = if (isRunning) KianGreen else KianOrange

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(KianBlack)
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Official channel card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KianPanel)
                .clickable {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/kian_Net1")))
                    }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(KianOrange),
                contentAlignment = Alignment.Center
            ) {
                Text("K", color = KianBlack, fontSize = 24.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("کانال رسمی KianNet", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("اخبار، اطلاعیه‌ها و کانفیگ‌های رایگان", color = KianMuted, fontSize = 10.sp)
            }
            Text("مشاهده", color = KianOrange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }

        if (selectedQuickTab == "home") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(20.dp), ambientColor = statusColor.copy(alpha = 0.10f))
                    .clip(RoundedCornerShape(20.dp))
                    .background(KianPanelRaised)
                    .border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                    .clickable { onAction(MainAction.ToggleService) }
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(statusColor.copy(alpha = 0.13f))
                        .border(1.5.dp, statusColor, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(android.R.drawable.ic_lock_power_off),
                        contentDescription = if (isRunning) "قطع اتصال" else "اتصال",
                        tint = statusColor,
                        modifier = Modifier.size(31.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isRunning) "اتصال برقرار است" else "آماده اتصال",
                            color = statusColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        if (isRunning) displayText else "برای اتصال لمس کنید",
                        color = KianMuted,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                    if (isRunning && livePingMillis != null) {
                        Text("پینگ: ${livePingMillis} ms", color = KianGreen, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                    freeQuotaRemainingMs?.let { remaining ->
                        val seconds = remaining.coerceAtLeast(0L) / 1000L
                        Text(
                            "سهمیه رایگان: %02d:%02d".format(seconds / 60L, seconds % 60L),
                            color = KianGreen,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    if (isRunning) "قطع" else "اتصال",
                    color = statusColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(statusColor.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
    
    
        }

        // Shortcuts
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ShortcutTile(
                modifier = Modifier.weight(1f),
                icon = "🎁",
                title = "دعوت دوستان",
                onClick = { onAction(MainAction.OpenReferralBot) }
            )
            ShortcutTile(
                modifier = Modifier.weight(1f),
                icon = "💬",
                title = "پشتیبانی",
                onClick = { onAction(MainAction.OpenKianNetSupport) }
            )
        }

        // Bottom navigation
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KianPanel)
                .padding(horizontal = 4.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Triple("home", "⌂", "خانه"),
                Triple("configs", "▤", "کانفیگ‌ها"),
                Triple("history", "◷", "تاریخچه")
            ).forEach { (tab, icon, label) ->
                val selected = selectedQuickTab == tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) KianOrange.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable { onQuickTabSelected(tab) }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(icon, color = if (selected) KianOrange else KianMuted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(label, color = if (selected) KianOrange else KianMuted, fontSize = 9.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onSettingsClick)
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text("⚙", color = KianMuted, fontSize = 18.sp)
                Text("تنظیمات", color = KianMuted, fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun ShortcutTile(
    modifier: Modifier = Modifier,
    icon: String,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(KianPanel)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, fontSize = 14.sp)
        Spacer(Modifier.width(7.dp))
        Text(title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
