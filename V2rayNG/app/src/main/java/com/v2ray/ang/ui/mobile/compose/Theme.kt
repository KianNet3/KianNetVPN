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
    primary = Color(0xFF8B5CF6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF38205F),
    onPrimaryContainer = Color(0xFFE9DDFE),
    secondary = Color(0xFF4F9BFF),
    onSecondary = Color(0xFF071426),
    secondaryContainer = Color(0xFF17365D),
    onSecondaryContainer = Color(0xFFDCEBFF),
    tertiary = Color(0xFF9B8CFF),
    onTertiary = Color(0xFF1D1238),
    tertiaryContainer = Color(0xFF382B70),
    onTertiaryContainer = Color(0xFFE8E1FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF070812),
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF101326),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF202744),
    onSurfaceVariant = Color(0xFFBDBDBD),
    outline = Color(0xFF59658F),
    outlineVariant = Color(0xFF303A61),
    inverseSurface = Color(0xFFE5E5E5),
    inverseOnSurface = Color(0xFF171717),
    inversePrimary = Color(0xFF5636A8),
    scrim = Color(0xFF000000),
    surfaceTint = Color(0xFF8B5CF6),
    surfaceContainerLowest = Color(0xFF050610),
    surfaceContainerLow = Color(0xFF0B0E1D),
    surfaceContainer = Color(0xFF11152A),
    surfaceContainerHigh = Color(0xFF1A2040),
    surfaceContainerHighest = Color(0xFF242D52),
)

val colorPing = Color(0xFF35C98A)
val colorPingRed = Color(0xFFFF5252)
val colorConfigType = Color(0xFF8B5CF6)
val colorFabActive = Color(0xFF4F9BFF)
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
            window.statusBarColor = android.graphics.Color.rgb(7, 8, 18)
            window.navigationBarColor = android.graphics.Color.rgb(7, 8, 18)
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
