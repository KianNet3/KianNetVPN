package com.v2ray.ang.ui.mobile.main.component

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.ui.mobile.main.MainAction

private val KianBlue = Color(0xFF168CFF)
private val KianPurple = Color(0xFF7047E8)
private val KianBlack = Color(0xFF070B14)
private val KianPanel = Color(0xFF101A2D)
private val KianRaised = Color(0xFF172640)
private val KianMuted = Color(0xFF9BAEC7)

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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(KianBlack)
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, top = 9.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        if (selectedQuickTab == "home") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(KianPanel)
                    .border(1.dp, Color(0xFF263D60), RoundedCornerShape(16.dp))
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
                        .shadow(5.dp, RoundedCornerShape(11.dp))
                        .clip(RoundedCornerShape(11.dp))
                        .background(KianPurple),
                    contentAlignment = Alignment.Center
                ) {
                    Text("K", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("کانال رسمی KianNet", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("اخبار، اطلاعیه‌ها و کانفیگ‌های رایگان", color = KianMuted, fontSize = 10.sp)
                }
                Text("مشاهده", color = KianBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(14.dp, RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp))
                .background(KianPanel)
                .border(1.dp, Color(0xFF29466D), RoundedCornerShape(20.dp))
                .padding(horizontal = 5.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val tabs = listOf(
                Triple("home", Icons.Filled.Home, "خانه"),
                Triple("configs", Icons.Filled.FolderOpen, "کانفیگ‌ها"),
                Triple("history", Icons.Filled.History, "تاریخچه")
            )
            tabs.forEach { (tab, icon, label) ->
                val selected = selectedQuickTab == tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 3.dp)
                        .shadow(if (selected) 9.dp else 3.dp, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) Color(0xFF123B70) else KianRaised)
                        .border(
                            1.dp,
                            if (selected) KianBlue else Color(0xFF263D60),
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { onQuickTabSelected(tab) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (selected) Color.White else KianMuted,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        label,
                        color = if (selected) Color.White else KianMuted,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }

            val settingsSelected = false
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 3.dp)
                    .shadow(3.dp, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(KianRaised)
                    .border(1.dp, if (settingsSelected) KianBlue else Color(0xFF263D60), RoundedCornerShape(14.dp))
                    .clickable(onClick = onSettingsClick)
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(Icons.Filled.Settings, contentDescription = "تنظیمات", tint = KianMuted, modifier = Modifier.size(22.dp))
                Text("تنظیمات", color = KianMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
