package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val KianFolderOrange = Color(0xFFFF8500)
private val KianFolderBlack = Color(0xFF111111)
private val KianFolderMuted = Color(0xFFB8B8B8)

@Composable
fun KianNetFolders(
    dedicatedCount: Int,
    modifier: Modifier = Modifier,
    kianNetContent: @Composable ColumnScope.() -> Unit = {},
    dedicatedContent: @Composable ColumnScope.() -> Unit = {}
) {
    var kianExpanded by rememberSaveable {
        mutableStateOf(false)
    }

    var dedicatedExpanded by rememberSaveable {
        mutableStateOf(false)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        FolderCard(
            title = "KianNet",
            subtitle = "سرورهای اصلی و کانفیگ‌های رایگان",
            count = null,
            expanded = kianExpanded,
            highlighted = true,
            onClick = {
                kianExpanded = !kianExpanded
            }
        ) {
            if (kianExpanded) {
                kianNetContent()
            } else {
                Text(
                    text = "برای مشاهده سرورهای KianNet باز کنید",
                    color = KianFolderMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(
                        horizontal = 14.dp,
                        vertical = 12.dp
                    )
                )
            }
        }

        if (dedicatedCount > 0) {
            FolderCard(
                title = "اختصاصی",
                subtitle = "کانفیگ‌های شخصی شما",
                count = dedicatedCount,
                expanded = dedicatedExpanded,
                highlighted = false,
                onClick = {
                    dedicatedExpanded = !dedicatedExpanded
                }
            ) {
                if (dedicatedExpanded) {
                    dedicatedContent()
                }
            }
        }
    }
}

@Composable
private fun FolderCard(
    title: String,
    subtitle: String,
    count: Int?,
    expanded: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val accent = if (highlighted) {
        KianFolderOrange
    } else {
        MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = if (highlighted) Color(0xFF19130D) else KianFolderBlack,
                shape = RoundedCornerShape(if (highlighted) 19.dp else 15.dp)
            )
            .border(
                width = if (highlighted) 1.4.dp else 1.dp,
                color = if (highlighted) KianFolderOrange.copy(alpha = 0.72f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(if (highlighted) 19.dp else 15.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(
                    horizontal = 15.dp,
                    vertical = if (highlighted) 16.dp else 12.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (highlighted) 45.dp else 39.dp)
                    .background(
                        color = accent.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(
                        if (highlighted) 27.dp else 23.dp
                    )
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = if (highlighted) 16.sp else 14.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = subtitle,
                    color = KianFolderMuted,
                    fontSize = 10.sp
                )
            }

            if (count != null) {
                Text(
                    text = count.toString(),
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.width(8.dp))
            }

            Icon(
                imageVector = if (expanded) {
                    Icons.Default.ExpandLess
                } else {
                    Icons.Default.ExpandMore
                },
                contentDescription = if (expanded) "بستن" else "باز کردن",
                tint = accent
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 10.dp,
                        end = 10.dp,
                        bottom = 10.dp
                    ),
                content = content
            )
        }
    }
}
