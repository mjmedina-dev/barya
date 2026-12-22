// Barya's bridge to the components adapted from Dime's Android port (rafsoh/dimeApp, commit 9eb8de5). GPL-3.0.
package com.dime.tracker.ui.dime

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import com.dime.tracker.ui.theme.BaryaColors
import com.dime.tracker.ui.theme.BaryaTheme
import java.util.Locale

/** Dime's components read `DimeColors`; in Barya those are the active theme's colours (Light, Dark, Pink or Coastal). */
typealias DimeColors = BaryaColors

/** `Dime.colors.primaryText` and friends, as in Dime. */
object Dime {
    val colors: BaryaColors
        @Composable @ReadOnlyComposable get() = BaryaTheme.colors
}

/** The font family chosen in Settings > Font; provided by [com.dime.tracker.ui.theme.DimeTheme]. */
val LocalAppFontFamily = androidx.compose.runtime.staticCompositionLocalOf<FontFamily> { FontFamily.Default }

/** Dime's `Font.app(size:weight:)`: points map 1:1 to sp, in the chosen font. */
@Composable
@ReadOnlyComposable
fun appFont(size: TextUnit, weight: FontWeight = FontWeight.Medium) =
    TextStyle(fontFamily = LocalAppFontFamily.current, fontSize = size, fontWeight = weight)

@Composable
@ReadOnlyComposable
fun appFont(size: Int, weight: FontWeight = FontWeight.Medium) = appFont(size.sp, weight)

/** Dime looks strings up by their English key; Barya's UI strings are English, so the key is the text. */
fun t(key: String, vararg args: Any?): String =
    if (args.isEmpty()) key else String.format(Locale.getDefault(), key.replace("%lld", "%d").replace("%@", "%s"), *args)

/** Dime pads the tab bar `bottomEdge - 10`, with 15 for `bottomEdge` where there's no gesture bar. */
@Composable
fun tabBarBottomPadding(): Dp {
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return max(0.dp, (if (bottomInset == 0.dp) 15.dp else bottomInset) + 4.dp)
}

/** How far a tab's list pads its bottom to scroll clear of the tab bar: the bar's height and 24 more. */
@Composable
fun tabBarClearance(): Dp = 30.dp + 15.dp + 38.dp + 15.dp + tabBarBottomPadding() + 24.dp
