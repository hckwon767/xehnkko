package com.xiaohe.vpn.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/** 둥글기 토큰. Components.kt / AppPickerScreen.kt 가 이 이름을 그대로 쓴다. */
object AppRadius {
    val Card = 22.dp
    val Control = 14.dp
    val Sheet = 28.dp
    val Pill = 999.dp
}

/** XVpn 브랜드 색: 보라 → 청록 그라데이션, 상태색. */
object XColors {
    val Violet = Color(0xFF6D4AFF)
    val Cyan = Color(0xFF12C2E9)
    val Online = Color(0xFF2DD4A0)
    val OnlineDeep = Color(0xFF0FA67A)
    val Busy = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)

    val Accent: Brush
        get() = Brush.linearGradient(listOf(Violet, Cyan))
}

/** 현재 테마가 다크인지(홈 배경 그라데이션 등에서 사용). */
val LocalXDark = staticCompositionLocalOf { true }

private val LightScheme = lightColorScheme(
    primary = Color(0xFF6D4AFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFECE8FF),
    onPrimaryContainer = Color(0xFF3B1FBF),
    secondary = Color(0xFF0891B2),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9F5FC),
    onSecondaryContainer = Color(0xFF065A70),
    tertiary = Color(0xFF0FA67A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDF8EE),
    onTertiaryContainer = Color(0xFF05684C),
    background = Color(0xFFF3F5FF),
    onBackground = Color(0xFF0E1230),
    surface = Color.White,
    onSurface = Color(0xFF0E1230),
    surfaceVariant = Color(0xFFE9ECFA),
    onSurfaceVariant = Color(0xFF5B648C),
    outline = Color(0xFFC9CFE8),
    outlineVariant = Color(0xFFE3E7F6),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEECEC),
    onErrorContainer = Color(0xFFB91C1C),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF9A87FF),
    onPrimary = Color(0xFF1A0E57),
    primaryContainer = Color(0xFF2B2370),
    onPrimaryContainer = Color(0xFFE4DEFF),
    secondary = Color(0xFF4FD8F2),
    onSecondary = Color(0xFF05303B),
    secondaryContainer = Color(0xFF0F3A47),
    onSecondaryContainer = Color(0xFFC4F2FC),
    tertiary = Color(0xFF2DD4A0),
    onTertiary = Color(0xFF04271D),
    tertiaryContainer = Color(0xFF0D3B2E),
    onTertiaryContainer = Color(0xFFB5F5E1),
    background = Color(0xFF0A0E1F),
    onBackground = Color(0xFFF1F3FF),
    surface = Color(0xFF131A33),
    onSurface = Color(0xFFF1F3FF),
    surfaceVariant = Color(0xFF1C2547),
    onSurfaceVariant = Color(0xFF9AA4CC),
    outline = Color(0xFF3A4577),
    outlineVariant = Color(0xFF232C52),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF4A1C24),
    onErrorContainer = Color(0xFFFECACA),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun XVpnTheme(themeMode: String = "dark", content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        "light" -> false
        "auto" -> isSystemInDarkTheme()
        else -> true
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(LocalXDark provides dark) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            shapes = AppShapes,
        ) {
            // Surface 밖의 Text 가 기본 검정으로 그려지지 않도록 앱 전체에 기본 글자색을 깔아 준다.
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                content = content,
            )
        }
    }
}

/** Compose 가 주는 Context 는 래핑돼 있어서 Activity 까지 풀어야 window 를 얻는다. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
