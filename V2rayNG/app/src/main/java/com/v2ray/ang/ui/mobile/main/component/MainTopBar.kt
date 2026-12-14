package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import android.net.Uri
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R

private val KianNetBlue = Color(0xFF168CFF)
private val KianNetPurple = Color(0xFF7047E8)
private val KianNetBlack = Color(0xFF080808)
private val KianNetMuted = Color(0xFFB8B8B8)

@Composable
fun MainTopBar(
    isLoading: Boolean,
    showSearch: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchClose: () -> Unit,
    onMenuClick: () -> Unit,
    onSearchClick: () -> Unit,
    onAddClick: () -> Unit,
    onMoreClick: () -> Unit,
    folderContent: @Composable ColumnScope.() -> Unit = {},
    showConfigActions: Boolean = true
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KianNetBlack)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (showSearch) {
                        onSearchClose()
                    } else {
                        onMenuClick()
                    }
                }
            ) {
                Icon(
                    imageVector = if (showSearch) {
                        Icons.AutoMirrored.Filled.ArrowBack
                    } else {
                        Icons.Filled.Menu
                    },
                    contentDescription = if (showSearch) "بازگشت" else "منو",
                    tint = Color.White
                )
            }

            if (showSearch) {
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    cursorBrush = SolidColor(KianNetBlue),
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = 16.sp
                    ),
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Search
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    decorationBox = { innerTextField ->
                        Box {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "جست‌وجوی کانفیگ...",
                                    color = KianNetMuted,
                                    fontSize = 14.sp
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(43.dp)
                            .background(
                                KianNetOrange,
                                RoundedCornerShape(13.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "K",
                            color = Color.White,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Black
                        )
                    }

                    Spacer(modifier = Modifier.width(11.dp))

                    Column {
                        Text(
                            text = "KianNet",
                            color = Color.White,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            text = "VPN CONNECTION",
                            color = KianNetMuted,
                            fontSize = 9.sp,
                            letterSpacing = 2.sp
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (showConfigActions) {
                        IconButton(onClick = onSearchClick, modifier = Modifier.size(36.dp)) {
                            Icon(painter = painterResource(R.drawable.ic_search_24dp), contentDescription = "جست‌وجو", tint = KianNetOrange, modifier = Modifier.size(21.dp))
                        }
                        IconButton(onClick = onAddClick, modifier = Modifier.size(36.dp)) {
                            Icon(painter = painterResource(R.drawable.ic_add_24dp), contentDescription = "افزودن", tint = KianNetOrange, modifier = Modifier.size(21.dp))
                        }
                        IconButton(onClick = onMoreClick, modifier = Modifier.size(36.dp)) {
                            Icon(painter = painterResource(R.drawable.ic_more_vert_24dp), contentDescription = "بیشتر", tint = KianNetOrange, modifier = Modifier.size(21.dp))
                        }
                    }
                }
            }
        }


        folderContent()

        AnimatedVisibility(visible = isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = KianNetOrange,
                trackColor = KianNetBlack
            )
        }
    }
}
