package com.v2ray.ang.ui.mobile.compose

import android.app.Activity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.v2ray.ang.handler.AppNotificationManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.AppConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val KianNetColor = darkColorScheme(
    primary = Color(0xFFFF8500),
    onPrimary = Color(0xFF17100A),
    primaryContainer = Color(0xFF663500),
    onPrimaryContainer = Color(0xFFFFDCC0),
    secondary = Color(0xFFC0C0C0),
    onSecondary = Color(0xFF202020),
    secondaryContainer = Color(0xFF414141),
    onSecondaryContainer = Color(0xFFE5E5E5),
    tertiary = Color(0xFF62C99B),
    onTertiary = Color(0xFF003824),
    tertiaryContainer = Color(0xFF005236),
    onTertiaryContainer = Color(0xFFB5F2D1),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF080808),
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF101010),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF292929),
    onSurfaceVariant = Color(0xFFBDBDBD),
    outline = Color(0xFF686868),
    outlineVariant = Color(0xFF393939),
    inverseSurface = Color(0xFFE5E5E5),
    inverseOnSurface = Color(0xFF171717),
    inversePrimary = Color(0xFF8A4700),
    scrim = Color(0xFF000000),
    surfaceTint = Color(0xFFFF8500),
    surfaceContainerLowest = Color(0xFF050505),
    surfaceContainerLow = Color(0xFF0D0D0D),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1D1D1D),
    surfaceContainerHighest = Color(0xFF262626),
)

val colorPing = Color(0xFF35C98A)
val colorPingRed = Color(0xFFFF5252)
val colorConfigType = Color(0xFFFF8500)
val colorFabActive = Color(0xFFFF8500)
val colorFabInactiveLight = Color(0xFF777777)
val colorFabInactiveDark = Color(0xFF555555)
val dividerColorLight = Color(0xFF333333)
val dividerColorDark = Color(0xFF292929)

object ThemeManager {
    private val _themeMode = MutableStateFlow(
        MmkvManager.decodeSettingsString(AppConfig.PREF_UI_MODE_NIGHT, "2") ?: "2"
    )
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _dynamicColorEnabled = MutableStateFlow(false)
    val dynamicColorEnabled: StateFlow<Boolean> = _dynamicColorEnabled.asStateFlow()

    fun setThemeMode(mode: String) {
        MmkvManager.encodeSettings(AppConfig.PREF_UI_MODE_NIGHT, "2")
        _themeMode.value = "2"
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_DYNAMIC_COLOR, false)
        _dynamicColorEnabled.value = false
    }

    fun refresh() {
        _themeMode.value = "2"
        _dynamicColorEnabled.value = false
    }
}

@Composable
fun resolveDarkTheme(): Boolean = true

val LocalDarkTheme = compositionLocalOf { true }

@Composable
fun AppTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            window.statusBarColor = android.graphics.Color.rgb(8, 8, 8)
            window.navigationBarColor = android.graphics.Color.rgb(8, 8, 8)
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    CompositionLocalProvider(
        LocalDarkTheme provides true,
        LocalAppNotification provides AppNotificationManager
    ) {
        MaterialTheme(
            colorScheme = KianNetColor
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AppNotificationBridge()
                content()
            }
        }
    }
}
