package com.dime.tracker.ui.theme

import android.app.Activity
import android.provider.Settings
import androidx.annotation.DrawableRes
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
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
    /** The app icon's two layers in this theme's colours. */
    @DrawableRes val iconBackground: Int,
    @DrawableRes val iconForeground: Int,
    // Exact Dime Settings icon square colors (100..130 in Assets.xcassets)
    val badgeBlue: Color = Color(0xFF279AF4),      // 100 / 115
    val badgeOrange: Color = Color(0xFFFE724E),    // 101
    val badgeMint: Color = Color(0xFF6FD298),      // 103
    val badgeSalmon: Color = Color(0xFFFE6663),    // 104
    val badgePeriwinkle: Color = Color(0xFF8E94F2),// 105
    val badgeLeaf: Color = Color(0xFF86CD82),      // 106
    val badgeDustyRose: Color = Color(0xFFDF928E), // 107
    val badgeOcean: Color = Color(0xFF158AB1),     // 108
    val badgeApricot: Color = Color(0xFFF39B6D),   // 109
    val badgeIndigo: Color = Color(0xFF6A7CF9),    // 110
    val badgePink: Color = Color(0xFFFF78A3),      // 114
    val badgeCoral: Color = Color(0xFFFF6B6B),     // 123
    val badgeMagenta: Color = Color(0xFFDE639A)    // 130
) {
    /** Dime's `Settings` colour: the rounded sections behind Settings rows (#FBFBFB / #1C1C1E). */
    val settings: Color get() = budgetBackground
    /** Dime's `Alert` colour. */
    val alert: Color get() = Color(0xFFFDECED)
}

private val DimeLightColors = BaryaColors(
    isDark = false,
    // The page is a clear grey, so white cards, menus and fields stand apart from it.
    primaryBackground = Color(0xFFE6E7EC),
    secondaryBackground = Color(0xFFD9DAE0),
    tertiaryBackground = Color(0xFFDEDFE5),
    budgetBackground = Color(0xFFFFFFFF),
    settingsBackground = Color(0xFFFFFFFF),
    outline = Color(0xFFD3D5DC),
    primaryText = Color(0xFF010101),
    subtitleText = Color(0xFF606068),
    evenLighterText = Color(0xFF74747C),
    darkBackground = Color(0xFF3C3C3C),
    lightIcon = Color(0xFFFFFFFF),
    darkIcon = Color(0xFF3D3D3D),
    greyIcon = Color(0xFF8A8A93),
    incomeGreen = Color(0xFF007A50),
    alertRed = Color(0xFFC9281C),
    budgetRed = Color(0xFFC43A3C),
    yellow = Color(0xFFFDCC41),
    switchGreen = Color(0xFF34C759),
    iconBackground = R.drawable.ic_launcher_background_light,
    iconForeground = R.drawable.ic_launcher_foreground_light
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
    subtitleText = Color(0xFF9C9CA2),
    evenLighterText = Color(0xFF8E8E93),
    darkBackground = Color(0xFFFFFFFF),
    lightIcon = Color(0xFF1C1C1E),
    darkIcon = Color(0xFFFBFBFB),
    greyIcon = Color(0x8CDADADA),
    incomeGreen = Color(0xFF0FFFA9),
    alertRed = Color(0xFFFF6B60),
    budgetRed = Color(0xFFF17879),
    yellow = Color(0xFFFDCC41),
    switchGreen = Color(0xFF30D158),
    iconBackground = R.drawable.ic_launcher_background,
    iconForeground = R.drawable.ic_launcher_foreground
)

/** Pink theme built from Blush #FFC4C4, Cream #FCF5EE and Raspberry #D4497D. */
private val PinkBlush = Color(0xFFFFC4C4)
private val PinkCream = Color(0xFFFCF5EE)
private val PinkRaspberry = Color(0xFFD4497D)

private val DimePinkColors = BaryaColors(
    isDark = false,
    primaryBackground = PinkCream,
    secondaryBackground = Color(0xFFFFE3DF),
    tertiaryBackground = PinkBlush,
    budgetBackground = Color(0xFFFFFAF6),
    settingsBackground = Color(0xFFFFECE6),
    outline = Color(0xFFF7D3D0),
    primaryText = Color(0xFF3A1424),
    subtitleText = Color(0xFF884A62),
    evenLighterText = Color(0xFFA0687F),
    darkBackground = Color(0xFFC83B70),
    lightIcon = Color(0xFFFFFFFF),
    darkIcon = Color(0xFF5A2338),
    greyIcon = Color(0xFFC07A92),
    incomeGreen = Color(0xFF007A50),
    alertRed = Color(0xFFC0222A),
    budgetRed = Color(0xFFB81F47),
    yellow = Color(0xFFFDCC41),
    switchGreen = PinkRaspberry,
    iconBackground = R.drawable.ic_launcher_background_pink,
    iconForeground = R.drawable.ic_launcher_foreground_pink
)

/** Coastal theme built from Sand #EAE0CF, Dusty Blue #94B4C1 and Navy #213448. */
private val CoastalSand = Color(0xFFEAE0CF)
private val CoastalBlue = Color(0xFF94B4C1)
private val CoastalNavy = Color(0xFF213448)

private val DimeCoastalColors = BaryaColors(
    isDark = false,
    primaryBackground = CoastalSand,
    secondaryBackground = Color(0xFFD5E1E6),
    tertiaryBackground = CoastalBlue,
    // Cards are a paler sand, so they stand apart from the page.
    budgetBackground = Color(0xFFF7F2E8),
    settingsBackground = Color(0xFFF3ECDF),
    outline = Color(0xFFD3C7B1),
    primaryText = CoastalNavy,
    subtitleText = Color(0xFF4A5D6E),
    evenLighterText = Color(0xFF55687A),
    darkBackground = CoastalNavy,
    lightIcon = Color(0xFFFFFFFF),
    darkIcon = Color(0xFF2B4058),
    greyIcon = Color(0xFF6F8494),
    incomeGreen = Color(0xFF006B46),
    alertRed = Color(0xFFA82A22),
    budgetRed = Color(0xFF9E2F3A),
    yellow = Color(0xFFFDCC41),
    switchGreen = Color(0xFF3E6479),
    iconBackground = R.drawable.ic_launcher_background_coastal,
    iconForeground = R.drawable.ic_launcher_foreground_coastal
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

/**
 * This colour, darkened or lightened only as far as it takes to be read as text on [background]: categories can be
 * any colour, and yellow on white can't be read.
 */
fun Color.readableOn(background: Color): Color {
    fun contrast(c: Color): Float {
        val a = c.luminance() + 0.05f
        val b = background.luminance() + 0.05f
        return maxOf(a, b) / minOf(a, b)
    }
    val towards = if (background.luminance() > 0.4f) Color.Black else Color.White
    var step = 0f
    var color = this
    while (contrast(color) < 4.5f && step < 1f) {
        step += 0.05f
        color = lerp(this, towards, step)
    }
    return color
}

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

private fun fontFamilyFor(fontChoice: AppFontChoice): FontFamily = when (fontChoice) {
    AppFontChoice.ROUNDED -> AlloFontFamily
    AppFontChoice.ATKINSON -> AtkinsonFontFamily
    AppFontChoice.SYSTEM -> FontFamily.SansSerif
}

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
        ThemeMode.PINK, ThemeMode.COASTAL -> false
    }

    val baryaColors = when {
        themeMode == ThemeMode.PINK -> DimePinkColors
        themeMode == ThemeMode.COASTAL -> DimeCoastalColors
        isDark -> DimeDarkColors
        else -> DimeLightColors
    }

    // Kept between redraws: a new one would redraw every page each time any data changed.
    val m3Scheme = remember(baryaColors, isDark) { if (isDark) {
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
    } }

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

    val fontFamily = remember(appFont) { fontFamilyFor(appFont) }
    val typography = remember(appFont) { buildBaryaTypography(appFont) }

    CompositionLocalProvider(
        LocalBaryaColors provides baryaColors,
        LocalBaryaSpacing provides remember { BaryaSpacing() },
        LocalReducedMotion provides reduceMotion,
        com.dime.tracker.ui.dime.LocalAppFontFamily provides fontFamily
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = typography,
            shapes = BaryaShapes,
            content = { com.dime.tracker.ui.dime.GlassWindow(content) }
        )
    }
}
