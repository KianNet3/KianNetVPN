package com.v2ray.ang.ui.mobile.main.component

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
private val KianPanel = Color(0xFF151515)
private val KianMuted = Color(0xFFB8B8B8)

@Composable
fun MainBottomBar(
    displayText: String,
    isRunning: Boolean,
    isDarkTheme: Boolean,
    onAction: (MainAction) -> Unit,
    onSearchClick: () -> Unit,
    onAddClick: () -> Unit,
    onMoreClick: () -> Unit,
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
        Box(
            modifier = Modifier
                .size(158.dp)
                .shadow(
                    elevation = 12.dp,
                    shape = CircleShape,
                    ambientColor = connectionColor.copy(alpha = 0.20f),
                    spotColor = connectionColor.copy(alpha = 0.30f)
                )
                .border(
                    width = 10.dp,
                    color = connectionColor,
                    shape = CircleShape
                )
                .background(KianBlack, CircleShape)
                .clickable {
                    onAction(MainAction.ToggleService)
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(
                    android.R.drawable.ic_lock_power_off
                ),
                contentDescription = if (isRunning) "قطع اتصال" else "اتصال",
                tint = connectionColor,
                modifier = Modifier.size(58.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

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

        Spacer(modifier = Modifier.height(8.dp))

        KianNetTrafficMonitor(
            isRunning = isRunning,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KianPanel)
                .clickable {
                    try {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://t.me/kian_Net1")
                            )
                        )
                    } catch (_: Exception) {
                    }
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(KianOrange),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "K",
                    color = KianBlack,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Black
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "کانال رسمی KianNet",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "کانفیگ رایگان، اخبار و اطلاعیه‌ها",
                    color = KianMuted,
                    fontSize = 11.sp
                )
            }

            Text(
                text = "مشاهده کانال",
                color = KianOrange,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(KianPanel)
                .padding(vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomToolButton(
                icon = R.drawable.ic_search_24dp,
                title = "جست‌وجو",
                onClick = onSearchClick
            )

            BottomToolButton(
                icon = R.drawable.ic_add_24dp,
                title = "افزودن",
                onClick = onAddClick
            )

            BottomToolButton(
                icon = R.drawable.ic_more_vert_24dp,
                title = "بیشتر",
                onClick = onMoreClick
            )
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
