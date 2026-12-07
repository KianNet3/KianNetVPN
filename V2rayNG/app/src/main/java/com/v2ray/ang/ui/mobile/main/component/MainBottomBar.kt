package com.v2ray.ang.ui.mobile.main.component

import android.content.Intent
import android.net.Uri

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.main.MainAction

private val KianOrange = Color(0xFFFF8500)
private val KianGreen = Color(0xFF35C98A)
private val KianBlack = Color(0xFF080808)
private val KianPanel = Color(0xFF151515)
private val KianMuted = Color(0xFFB8B8B8)
private val KianNetOrange = Color(0xFFFF8500)
private val KianNetBlack = Color(0xFF080808)
private val KianNetMuted = Color(0xFFB8B8B8)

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
    val connectionColor = if (isRunning) KianGreen else KianOrange

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                if (isDarkTheme) KianBlack
                else MaterialTheme.colorScheme.background
            )
            .navigationBarsPadding()
            .padding(horizontal = 18.dp)
            .padding(top = 8.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF151515))
                .clickable {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/kian_Net1"))
                        )
                    } catch (_: Exception) {}
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(KianNetOrange),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "K",
                    color = KianNetBlack,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "کانال رسمی KianNet",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "کانفیگ رایگان، اخبار و اطلاعیه‌ها",
                    color = KianNetMuted,
                    fontSize = 11.sp
                )
            }
            Text(
                text = "مشاهده کانال",
                color = KianNetOrange,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(KianPanel)
                    .clickable { onAction(MainAction.OpenReferralBot) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text("🎁", fontSize = 15.sp)
                Spacer(Modifier.width(6.dp))
                Text("دعوت دوستان", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(KianPanel)
                    .clickable { onAction(MainAction.OpenKianNetSupport) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text("💬", fontSize = 15.sp)
                Spacer(Modifier.width(6.dp))
                Text("پشتیبانی", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(61.dp)
                    .height(88.dp)
                    .shadow(
                        elevation = 10.dp,
                        shape = RoundedCornerShape(14.dp),
                        ambientColor = connectionColor.copy(alpha = 0.20f),
                        spotColor = connectionColor.copy(alpha = 0.30f)
                    )
                    .border(
                        width = 4.dp,
                        color = connectionColor,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .background(KianBlack, RoundedCornerShape(14.dp))
                    .clickable {
                        onAction(MainAction.ToggleService)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(android.R.drawable.ic_lock_power_off),
                    contentDescription = if (isRunning) "قطع اتصال" else "اتصال",
                    tint = connectionColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = if (isRunning) "متصل به شبکه" else "برای اتصال لمس کنید",
                    color = connectionColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = displayText,
                    color = KianMuted,
                    fontSize = 11.sp,
                    maxLines = 2
                )

            if (isRunning && livePingMillis != null) {
                Text(
                    text = "Ping: ${livePingMillis} ms",
                    color = KianMuted,
                    fontSize = 9.sp,
                    maxLines = 1
                )
            }
            val remainingMs = freeQuotaRemainingMs
                if (remainingMs != null) {
                    val totalSeconds = remainingMs.coerceAtLeast(0L) / 1000L
                    Text(
                        text = "سهمیه رایگان: %02d:%02d".format(totalSeconds / 60L, totalSeconds % 60L),
                        color = KianGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("all" to "خانه", "favorites" to "علاقه‌مندی", "history" to "تاریخچه").forEach { (tab, label) ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onQuickTabSelected(tab) }
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = when (tab) {
                            "favorites" -> "★"
                            "history" -> "◷"
                            else -> "⌂"
                        },
                        color = if (selectedQuickTab == tab) KianOrange else KianMuted,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = label,
                        color = if (selectedQuickTab == tab) KianOrange else KianMuted,
                        fontSize = 10.sp,
                        fontWeight = if (selectedQuickTab == tab) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onSettingsClick)
                    .padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("⚙", color = KianMuted, fontSize = 18.sp)
                Text("تنظیمات", color = KianMuted, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun BottomToolButton(
    icon: Int,
    title: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = title,
            tint = KianOrange,
            modifier = Modifier.size(23.dp)
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = title,
            color = Color.White,
            fontSize = 10.sp
        )
    }
}
