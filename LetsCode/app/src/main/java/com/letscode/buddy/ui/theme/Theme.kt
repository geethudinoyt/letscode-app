package com.letscode.buddy.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.letscode.buddy.R

/** Brand palette. "Midnight ink + acid lime + soft violet". */
object Buddy {
    val Lime = Color(0xFFC9F73A)
    val LimeInk = Color(0xFF101600)
    val Violet = Color(0xFF8E7CFF)
    val Mint = Color(0xFF3EE0B0)
    val Coral = Color(0xFFFF6B5E)
    val Amber = Color(0xFFFFB454)
    val Sky = Color(0xFF5AB8FF)

    val Ink = Color(0xFF08090C)
    val Surface = Color(0xFF11131A)
    val SurfaceHigh = Color(0xFF191C26)
    val SurfaceHigher = Color(0xFF242836)
    val Outline = Color(0xFF2B3040)
    val Text = Color(0xFFF4F6EF)
    val TextDim = Color(0xFFA3AABB)
    val TextFaint = Color(0xFF70778B)

    val LightBg = Color(0xFFF4F3EC)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceHigh = Color(0xFFECEAE0)
    val LightOutline = Color(0xFFDAD6C8)
    val LightText = Color(0xFF14160F)
    val LightTextDim = Color(0xFF5B6172)
    val LightPrimary = Color(0xFF3F6A00)
    val LightPrimaryContainer = Color(0xFFDDF5A6)
    val LightOnPrimaryContainer = Color(0xFF1B2B00)
}

val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.space_grotesk_medium, FontWeight.Medium, FontStyle.Normal),
    Font(R.font.space_grotesk_bold, FontWeight.SemiBold, FontStyle.Normal),
    Font(R.font.space_grotesk_bold, FontWeight.Bold, FontStyle.Normal),
    Font(R.font.space_grotesk_bold, FontWeight.ExtraBold, FontStyle.Normal),
)

val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_medium, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium, FontStyle.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold, FontStyle.Normal),
)

private val Sans = FontFamily.SansSerif

val BuddyTypography = Typography(
    displayLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 46.sp, lineHeight = 48.sp, letterSpacing = (-1.6).sp),
    displayMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 38.sp, lineHeight = 40.sp, letterSpacing = (-1.2).sp),
    displaySmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 31.sp, lineHeight = 35.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 33.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 29.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
    labelMedium = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = 16.sp, letterSpacing = 0.6.sp),
    labelSmall = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, lineHeight = 14.sp, letterSpacing = 0.5.sp),
)

val BuddyShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

private val DarkScheme = darkColorScheme(
    primary = Buddy.Lime,
    onPrimary = Buddy.LimeInk,
    primaryContainer = Color(0xFF2A3313),
    onPrimaryContainer = Color(0xFFE2F9A6),
    inversePrimary = Color(0xFF4F7A00),
    secondary = Buddy.Violet,
    onSecondary = Color(0xFF140C3A),
    secondaryContainer = Color(0xFF272052),
    onSecondaryContainer = Color(0xFFDAD4FF),
    tertiary = Buddy.Mint,
    onTertiary = Color(0xFF04301F),
    tertiaryContainer = Color(0xFF11402F),
    onTertiaryContainer = Color(0xFFBFF5E3),
    background = Buddy.Ink,
    onBackground = Buddy.Text,
    surface = Buddy.Surface,
    onSurface = Buddy.Text,
    surfaceVariant = Buddy.SurfaceHigh,
    onSurfaceVariant = Buddy.TextDim,
    surfaceTint = Buddy.Lime,
    inverseSurface = Buddy.Text,
    inverseOnSurface = Buddy.Ink,
    outline = Buddy.Outline,
    outlineVariant = Color(0xFF1E222E),
    error = Buddy.Coral,
    onError = Color(0xFF2B0704),
    errorContainer = Color(0xFF4A1511),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF0B0D12),
    surfaceContainerLow = Color(0xFF11131A),
    surfaceContainer = Color(0xFF151822),
    surfaceContainerHigh = Buddy.SurfaceHigh,
    surfaceContainerHighest = Buddy.SurfaceHigher,
)

private val LightScheme = lightColorScheme(
    primary = Buddy.LightPrimary,
    onPrimary = Color.White,
    primaryContainer = Buddy.LightPrimaryContainer,
    onPrimaryContainer = Buddy.LightOnPrimaryContainer,
    inversePrimary = Buddy.Lime,
    secondary = Color(0xFF5A48D6),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5E0FF),
    onSecondaryContainer = Color(0xFF1B1155),
    tertiary = Color(0xFF0E7A5C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC2F2E2),
    onTertiaryContainer = Color(0xFF00261B),
    background = Buddy.LightBg,
    onBackground = Buddy.LightText,
    surface = Buddy.LightSurface,
    onSurface = Buddy.LightText,
    surfaceVariant = Buddy.LightSurfaceHigh,
    onSurfaceVariant = Buddy.LightTextDim,
    surfaceTint = Buddy.LightPrimary,
    inverseSurface = Color(0xFF1B1D18),
    inverseOnSurface = Color(0xFFF2F1EA),
    outline = Color(0xFFC9C5B5),
    outlineVariant = Color(0xFFE4E1D6),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    scrim = Color(0xFF000000),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAF9F4),
    surfaceContainer = Color(0xFFF4F3EC),
    surfaceContainerHigh = Color(0xFFECEAE0),
    surfaceContainerHighest = Color(0xFFE5E2D6),
)

@Composable
fun LetsCodeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dyn = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (darkTheme) {
                dyn.copy(
                    primary = Buddy.Lime,
                    onPrimary = Buddy.LimeInk,
                    primaryContainer = Color(0xFF2A3313),
                    onPrimaryContainer = Color(0xFFE2F9A6),
                    surfaceTint = Buddy.Lime,
                )
            } else {
                dyn.copy(
                    primary = Buddy.LightPrimary,
                    onPrimary = Color.White,
                    primaryContainer = Buddy.LightPrimaryContainer,
                    onPrimaryContainer = Buddy.LightOnPrimaryContainer,
                    surfaceTint = Buddy.LightPrimary,
                )
            }
        }
        darkTheme -> DarkScheme
        else -> LightScheme
    }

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

    MaterialTheme(
        colorScheme = colorScheme,
        typography = BuddyTypography,
        shapes = BuddyShapes,
        content = content,
    )
}
