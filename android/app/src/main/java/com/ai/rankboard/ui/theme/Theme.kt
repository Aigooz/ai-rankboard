package com.ai.rankboard.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.ai.rankboard.data.ThemeMode

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF006B5F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5F5EF),
    onPrimaryContainer = Color(0xFF003730),
    secondary = Color(0xFF9C4A00),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE1C2),
    onSecondaryContainer = Color(0xFF4F2500),
    tertiary = Color(0xFF9A3654),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDCE5),
    onTertiaryContainer = Color(0xFF481127),
    error = Color(0xFFB3261E),
    background = Color(0xFFF2F5F4),
    onBackground = Color(0xFF171B1B),
    surface = Color(0xFFF7F9F8),
    onSurface = Color(0xFF171B1B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F8F7),
    surfaceContainer = Color(0xFFE9EFED),
    surfaceContainerHigh = Color(0xFFDFE7E4),
    surfaceContainerHighest = Color(0xFFD3DDD9),
    surfaceVariant = Color(0xFFDCE5E1),
    onSurfaceVariant = Color(0xFF4C5A56),
    outline = Color(0xFF6E7D78),
    outlineVariant = Color(0xFFC6D1CD),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFF67E3CF),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF0E4E47),
    onPrimaryContainer = Color(0xFFA1F4E5),
    secondary = Color(0xFFFFBF69),
    onSecondary = Color(0xFF2D1A00),
    secondaryContainer = Color(0xFF553400),
    onSecondaryContainer = Color(0xFFFFDDA7),
    tertiary = Color(0xFFFFB1C5),
    onTertiary = Color(0xFF4A1024),
    tertiaryContainer = Color(0xFF5E2435),
    onTertiaryContainer = Color(0xFFFFD9E2),
    error = Color(0xFFFFB4AB),
    background = Color(0xFF0C0F10),
    onBackground = Color(0xFFF1F5F3),
    surface = Color(0xFF111516),
    onSurface = Color(0xFFF1F5F3),
    surfaceContainerLowest = Color(0xFF171B1C),
    surfaceContainerLow = Color(0xFF1C2122),
    surfaceContainer = Color(0xFF222829),
    surfaceContainerHigh = Color(0xFF2A3031),
    surfaceContainerHighest = Color(0xFF333A3B),
    surfaceVariant = Color(0xFF34403D),
    onSurfaceVariant = Color(0xFFB5C4BF),
    outline = Color(0xFF879690),
    outlineVariant = Color(0xFF3B4844),
)

private val RankboardTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 27.sp,
        lineHeight = 33.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontSize = 21.sp,
        lineHeight = 27.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    ),
)

private val RankboardShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

@Composable
fun RankboardTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            if (darkTheme) {
                androidx.compose.material3.dynamicDarkColorScheme(context)
            } else {
                androidx.compose.material3.dynamicLightColorScheme(context)
            }
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            view.context.findActivity()?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = RankboardTypography,
        shapes = RankboardShapes,
        content = content,
    )
}
