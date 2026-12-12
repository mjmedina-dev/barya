package com.dime.tracker.ui.theme

import android.app.Activity
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.dime.tracker.R
import com.dime.tracker.model.AppFontChoice
import com.dime.tracker.model.ThemeMode

/**
 * Exact 1:1 Dime semantic color tokens transcribed from dimeApp/Assets.xcassets/Colors.
 */
@Immutable
data class BaryaColors(
    val isDark: Boolean,
    val primaryBackground: Color,
    val secondaryBackground: Color,
    val tertiaryBackground: Color,
    val budgetBackground: Color,
    val settingsBackground: Color,
    val outline: Color,
    val primaryText: Color,
    val subtitleText: Color,
    val evenLighterText: Color,
    val darkBackground: Color,
    val lightIcon: Color,
    val darkIcon: Color,
    val greyIcon: Color,
    val incomeGreen: Color,
    val alertRed: Color,
    val budgetRed: Color,
    val yellow: Color,
    val switchGreen: Color,
    // Exact Dime Settings icon square colors (100..130 in Assets.xcassets)
    val badgeBlue: Color = Color(0xFF279AF4),      // 100 / 115
    val badgeOrange: Color = Color(0xFFFE724E),    // 101
    val badgeGold: Color = Color(0xFFF4D35E),      // 102
    val badgeMint: Color = Color(0xFF6FD298),      // 103
    val badgeSalmon: Color = Color(0xFFFE6663),    // 104
    val badgePeriwinkle: Color = Color(0xFF8E94F2),// 105
    val badgeLeaf: Color = Color(0xFF86CD82),      // 106
    val badgeDustyRose: Color = Color(0xFFDF928E), // 107
    val badgeOcean: Color = Color(0xFF158AB1),     // 108
    val badgeApricot: Color = Color(0xFFF39B6D),   // 109
    val badgeIndigo: Color = Color(0xFF6A7CF9),    // 110
    val badgeAmber: Color = Color(0xFFFDBC3B),     // 111
    val badgePlum: Color = Color(0xFFB1638B),      // 113
    val badgePink: Color = Color(0xFFFF78A3),      // 114
    val badgeRoyal: Color = Color(0xFF556BF5),     // 121
    val badgeCoral: Color = Color(0xFFFF6B6B),     // 123
    val badgeMagenta: Color = Color(0xFFDE639A)    // 130
)

private val DimeLightColors = BaryaColors(
    isDark = false,
    primaryBackground = Color(0xFFFFFFFF),
    secondaryBackground = Color(0xFFF6F6F6),
    tertiaryBackground = Color(0xFFEBEBED),
    budgetBackground = Color(0xFFFBFBFB),
    settingsBackground = Color(0xFFF4F4F5),
    outline = Color(0xFFECF0F4),
    primaryText = Color(0xFF010101),
    subtitleText = Color(0xFFA6A6A6),
    evenLighterText = Color(0xFFC7C7CC),
    darkBackground = Color(0xFF3C3C3C),
    lightIcon = Color(0xFFFFFFFF),
    darkIcon = Color(0xFF3D3D3D),
    greyIcon = Color(0xFFDADADA),
    incomeGreen = Color(0xFF00A86F),
    alertRed = Color(0xFFFE473A),
    budgetRed = Color(0xFFF17879),
    yellow = Color(0xFFFDCC41),
    switchGreen = Color(0xFF34C759)
)

private val DimeDarkColors = BaryaColors(
    isDark = true,
    primaryBackground = Color(0xFF000000),
    secondaryBackground = Color(0xFF2C2C2E),
    tertiaryBackground = Color(0xFF1C1C1E),
    budgetBackground = Color(0xFF1C1C1E),
    settingsBackground = Color(0xFF1C1C1E),
    outline = Color(0xFF38383A),
    primaryText = Color(0xFFFFFFFF),
    subtitleText = Color(0xFF8E8E93),
    evenLighterText = Color(0xFF636366),
    darkBackground = Color(0xFFFFFFFF),
    lightIcon = Color(0xFF1C1C1E),
    darkIcon = Color(0xFFFBFBFB),
    greyIcon = Color(0xFF545458),
    incomeGreen = Color(0xFF0FFFA9),
    alertRed = Color(0xFFFE473A),
    budgetRed = Color(0xFFF17879),
    yellow = Color(0xFFFDCC41),
    switchGreen = Color(0xFF30D158)
)

@Immutable
data class BaryaSpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 20.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp
)

val LocalBaryaColors = staticCompositionLocalOf { DimeLightColors }
val LocalBaryaSpacing = staticCompositionLocalOf { BaryaSpacing() }
val LocalReducedMotion = staticCompositionLocalOf { false }

object BaryaTheme {
    val colors: BaryaColors
        @Composable
        @ReadOnlyComposable
        get() = LocalBaryaColors.current

    val spacing: BaryaSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalBaryaSpacing.current
}

private val AlloFontFamily = FontFamily(
    Font(R.font.allo_regular, FontWeight.Normal),
    Font(R.font.allo_medium, FontWeight.Medium),
    Font(R.font.allo_semibold, FontWeight.SemiBold),
    Font(R.font.allo_bold, FontWeight.Bold)
)

private val AtkinsonFontFamily = FontFamily(
    Font(R.font.atkinson_regular, FontWeight.Normal),
    Font(R.font.atkinson_medium, FontWeight.Medium),
    Font(R.font.atkinson_semibold, FontWeight.SemiBold),
    Font(R.font.atkinson_bold, FontWeight.Bold)
)

private val BaryaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private fun buildBaryaTypography(fontChoice: AppFontChoice): Typography {
    val family = when (fontChoice) {
        AppFontChoice.ROUNDED -> AlloFontFamily
        AppFontChoice.ATKINSON -> AtkinsonFontFamily
        AppFontChoice.SYSTEM -> FontFamily.SansSerif
    }
    return Typography(
        displayLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 60.sp,
            lineHeight = 66.sp,
            letterSpacing = (-1.2).sp,
            fontFeatureSettings = "tnum"
        ),
        displayMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSize = 50.sp,
            lineHeight = 56.sp,
            letterSpacing = (-1.0).sp,
            fontFeatureSettings = "tnum"
        ),
        displaySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 32.sp,
            lineHeight = 38.sp,
            letterSpacing = (-0.6).sp,
            fontFeatureSettings = "tnum"
        ),
        headlineMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            letterSpacing = (-0.4).sp
        ),
        titleLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontFeatureSettings = "tnum"
        ),
        titleMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            fontFeatureSettings = "tnum"
        ),
        bodyLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 21.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 19.sp
        ),
        labelLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            lineHeight = 18.sp
        ),
        labelMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
    )
}

@Composable
fun DimeTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    appFont: AppFontChoice = AppFontChoice.ROUNDED,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val baryaColors = if (isDark) DimeDarkColors else DimeLightColors

    val m3Scheme = if (isDark) {
        darkColorScheme(
            primary = baryaColors.darkBackground,
            onPrimary = baryaColors.lightIcon,
            primaryContainer = baryaColors.secondaryBackground,
            onPrimaryContainer = baryaColors.primaryText,
            secondary = baryaColors.incomeGreen,
            onSecondary = baryaColors.primaryBackground,
            secondaryContainer = baryaColors.tertiaryBackground,
            onSecondaryContainer = baryaColors.primaryText,
            background = baryaColors.primaryBackground,
            onBackground = baryaColors.primaryText,
            surface = baryaColors.primaryBackground,
            onSurface = baryaColors.primaryText,
            surfaceVariant = baryaColors.secondaryBackground,
            onSurfaceVariant = baryaColors.subtitleText,
            outline = baryaColors.outline,
            error = baryaColors.alertRed
        )
    } else {
        lightColorScheme(
            primary = baryaColors.darkBackground,
            onPrimary = baryaColors.lightIcon,
            primaryContainer = baryaColors.secondaryBackground,
            onPrimaryContainer = baryaColors.primaryText,
            secondary = baryaColors.incomeGreen,
            onSecondary = baryaColors.lightIcon,
            secondaryContainer = baryaColors.settingsBackground,
            onSecondaryContainer = baryaColors.primaryText,
            background = baryaColors.primaryBackground,
            onBackground = baryaColors.primaryText,
            surface = baryaColors.primaryBackground,
            onSurface = baryaColors.primaryText,
            surfaceVariant = baryaColors.secondaryBackground,
            onSurfaceVariant = baryaColors.subtitleText,
            outline = baryaColors.outline,
            error = baryaColors.alertRed
        )
    }

    val context = LocalContext.current
    val reduceMotion = remember {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDark
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !isDark
        }
    }

    val typography = remember(appFont) { buildBaryaTypography(appFont) }

    CompositionLocalProvider(
        LocalBaryaColors provides baryaColors,
        LocalBaryaSpacing provides BaryaSpacing(),
        LocalReducedMotion provides reduceMotion
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = typography,
            shapes = BaryaShapes,
            content = content
        )
    }
}
