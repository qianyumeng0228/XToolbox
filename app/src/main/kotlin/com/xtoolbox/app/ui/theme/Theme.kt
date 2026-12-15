package com.xtoolbox.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColors = darkColorScheme(
    primary = BrandBlue,
    secondary = BrandViolet,
    background = BgDark,
    surface = SurfaceDark,
    surfaceVariant = SurfaceDarkHigh,
    onBackground = androidx.compose.ui.graphics.Color(0xFFE8EEFC),
    onSurface = androidx.compose.ui.graphics.Color(0xFFE8EEFC),
)

private val LightColors = lightColorScheme(
    primary = BrandBlue,
    secondary = BrandViolet,
    background = BgLight,
    surface = SurfaceLight,
    surfaceVariant = SurfaceLightHigh,
    onBackground = androidx.compose.ui.graphics.Color(0xFF111827),
    onSurface = androidx.compose.ui.graphics.Color(0xFF111827),
)

/**
 * X工具箱主题：深色优先（跟随系统），品牌蓝紫主色。
 * 说明：暂不启用动态取色（Material You），保证品牌色与图标一致；
 * 后续若做主题色跟随可在 Settings 中提供开关。
 */
@Composable
fun XToolboxTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        content = content,
    )
}
