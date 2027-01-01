package com.xtulaw.assistant.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

// BiliPai / iOS / Miuix 级极简高审美色彩系统
val BrandBlueLight = Color(0xFF007AFF)
val BrandBlueDark = Color(0xFF3399FF)

// 湘潭大学校徽正红「湘大红」（精确采样自校徽主色 #A2010F，深色模式自适应提亮确保对比度）
val XtuRedLight = Color(0xFFA2010F)
val XtuRedDark = Color(0xFFE04653)

object ThemeAccent {
    const val CLASSIC_BLUE = "CLASSIC_BLUE"
    const val XTU_RED = "XTU_RED"
}

val MintGreen = Color(0xFF34C759)
val SoftAmber = Color(0xFFFF9F0A)
val SoftCoral = Color(0xFFFF453A)

val StatusGreen = Color(0xFF28B463)
val StatusGreenBgLight = Color(0xFFE9F8EF)
val StatusGreenBgDark = Color(0xFF142D1E)

val StatusAmber = Color(0xFFE58E17)
val StatusAmberBgLight = Color(0xFFFFF4E3)
val StatusAmberBgDark = Color(0xFF2F2312)

val StatusRed = Color(0xFFFF453A)
val StatusRedBgLight = Color(0xFFFFECEB)
val StatusRedBgDark = Color(0xFF321616)

// 向后兼容旧常量别名
val StatusGreenBg = StatusGreenBgLight
val StatusAmberBg = StatusAmberBgLight
val StatusRedBg = StatusRedBgLight

private val LightColors = lightColorScheme(
    primary = BrandBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6F2FF),
    onPrimaryContainer = Color(0xFF004C9E),
    secondary = MintGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8F9EE),
    onSecondaryContainer = Color(0xFF126B31),
    tertiary = SoftAmber,
    background = Color(0xFFF4F5F8),
    onBackground = Color(0xFF111318),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111318),
    surfaceVariant = Color(0xFFECEEF3),
    onSurfaceVariant = Color(0xFF6B7280),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF0F2F6),
    outline = Color(0xFFDCE0E8),
    outlineVariant = Color(0xFFEAECEF),
    surfaceTint = Color.Transparent
)

private val DarkColors = darkColorScheme(
    primary = BrandBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF132C4A),
    onPrimaryContainer = Color(0xFF8CC5FF),
    secondary = MintGreen,
    onSecondary = Color(0xFF072912),
    secondaryContainer = Color(0xFF142D1E),
    onSecondaryContainer = Color(0xFF7BE399),
    tertiary = SoftAmber,
    background = Color(0xFF0A0B0E),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF14161C),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF1E212B),
    onSurfaceVariant = Color(0xFF9096A4),
    surfaceContainer = Color(0xFF161820),
    surfaceContainerHigh = Color(0xFF20232E),
    outline = Color(0xFF2E3240),
    outlineVariant = Color(0xFF222530),
    surfaceTint = Color.Transparent
)

private val LightColorsXtuRed = LightColors.copy(
    primary = XtuRedLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFDECEE),
    onPrimaryContainer = Color(0xFF7A000A)
)

private val DarkColorsXtuRed = DarkColors.copy(
    primary = XtuRedDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B1218),
    onPrimaryContainer = Color(0xFFFFB4BA)
)

private val CleanTypography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 14.sp)
)

@Composable
fun XtuLawTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeAccent: String = ThemeAccent.CLASSIC_BLUE,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    val isXtuRed = themeAccent == ThemeAccent.XTU_RED
    val colorScheme = when {
        darkTheme && isXtuRed -> DarkColorsXtuRed
        darkTheme -> DarkColors
        isXtuRed -> LightColorsXtuRed
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = CleanTypography,
        content = content
    )
}
