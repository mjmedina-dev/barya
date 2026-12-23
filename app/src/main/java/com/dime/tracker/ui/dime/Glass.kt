// Adapted from Dime's Android port (rafsoh/dimeApp, components/Glass.kt, commit 9eb8de5). GPL-3.0.
package com.dime.tracker.ui.dime

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.dime.tracker.ui.components.dimePressableScale
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

/** What's behind the menus of a window, captured only while one of them is open: capturing costs time on every frame. */
private class PopoverBackdrop(val haze: HazeState) {
    var menus by mutableIntStateOf(0)
}

private val LocalPopoverBackdrop = staticCompositionLocalOf<PopoverBackdrop?> { null }

/** [blursQuickly]'s answer, which never changes: asked of the system once, not each time a sheet opens. */
private var quickBlur: Boolean? = null

/** Whether the phone blurs quickly: it needs Android 12, and enough memory. Others get solid menus. */
private fun blursQuickly(context: Context): Boolean = quickBlur ?: measureBlur(context).also { quickBlur = it }

private fun measureBlur(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    val manager = context.getSystemService(ActivityManager::class.java) ?: return false
    val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo).totalMem
    return !manager.isLowRamDevice && memory > 3_500_000_000L
}

/** Lets menus blur the window's content behind them. */
@Composable
internal fun GlassWindow(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val backdrop = remember { if (blursQuickly(context)) PopoverBackdrop(HazeState()) else null }
    CompositionLocalProvider(LocalPopoverBackdrop provides backdrop) {
        Box(if (backdrop != null && backdrop.menus > 0) Modifier.hazeSource(backdrop.haze) else Modifier) { content() }
    }
}

@Composable
internal fun Modifier.glassSource(): Modifier = this

val DimeColors.glassTint: Color get() = primaryText.copy(alpha = 0.1f)

@Composable
internal fun Modifier.glassBackdrop(shape: Shape, tint: Color, popover: Boolean = false): Modifier {
    val colors = Dime.colors
    val clipped = clip(shape)
    // Only menus blur what's behind them. Buttons and capsules sit on plain surfaces, where a blur costs a lot per
    // frame and shows nothing.
    if (!popover) return clipped.background(tint)
    val base = colors.primaryBackground
    val backdrop = LocalPopoverBackdrop.current?.takeIf { LocalView.current.isHardwareAccelerated }
        ?: return clipped.background(base).background(tint)
    DisposableEffect(backdrop) {
        backdrop.menus++
        onDispose { backdrop.menus-- }
    }
    val style = HazeStyle(
        backgroundColor = base,
        tints = emptyList(),
        blurRadius = 40.dp,
        noiseFactor = 0f,
        fallbackTint = HazeTint(base.copy(alpha = 0.95f)),
    )
    return clipped.hazeEffect(backdrop.haze, style) { blurEnabled = true }.background(tint)
}

@Composable
fun Modifier.glass(shape: Shape, tint: Color = Dime.colors.glassTint): Modifier =
    glassBackdrop(shape, tint).border(0.5.dp, Dime.colors.primaryText.copy(alpha = 0.2f), shape)

/** iOS `GlassIconButton`: a 44 dp glass circle with an icon. */
@Composable
fun GlassIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    foreground: Color = Dime.colors.primaryText,
    tint: Color = Dime.colors.glassTint,
    enabled: Boolean = true,
    /** Unspecified uses the icon's own size, which is drawn to match the SF Symbol at body size. */
    iconSize: Dp = Dp.Unspecified,
) {
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .dimePressableScale(interaction, 0.93f)
            .glass(CircleShape, tint)
            .clip(CircleShape)
            .clickable(interaction, androidx.compose.foundation.LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = foreground,
            modifier = if (iconSize.isSpecified) Modifier.size(iconSize) else Modifier,
        )
    }
}
