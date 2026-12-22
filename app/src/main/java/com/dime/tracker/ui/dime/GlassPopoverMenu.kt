// Adapted from Dime's Android port (rafsoh/dimeApp, components/GlassPopoverMenu.kt, commit 9eb8de5). GPL-3.0.
package com.dime.tracker.ui.dime

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import kotlinx.coroutines.launch
import android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.dime.tracker.R

/** A raised surface over the blur, dense enough that what is behind shows only as a soft tone, never as smudges. */
private fun MenuSurface(colors: DimeColors): Color =
    (if (colors.isDark) colors.tertiaryBackground else colors.budgetBackground).copy(alpha = if (colors.isDark) 0.82f else 0.94f)

/** Room around the menu for its shadow, which a popup window would otherwise clip. */
private val ShadowRoom = 24.dp

/**
 * iOS `GlassPopoverMenu`: a rounded menu that pops up 10 points below its anchor ([above] it for a control at
 * the bottom of the screen), [alignment] to it. Put [GlassPopoverRow]s in it, or other content with [padding].
 */
@Composable
fun GlassPopoverMenu(
    onDismiss: () -> Unit,
    alignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    above: Boolean = false,
    cornerRadius: Dp = 22.dp,
    padding: PaddingValues = PaddingValues(vertical = 6.dp),
    focusable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Dime.colors
    val density = LocalDensity.current
    val position = remember(alignment, above, density) {
        Anchored(alignment, gap = with(density) { 10.dp.roundToPx() }, room = with(density) { ShadowRoom.roundToPx() }, above)
    }
    val shape = RoundedCornerShape(cornerRadius)
    // On a small screen, or on its side, a long menu scrolls and a wide one stops at the edges.
    val screen = LocalWindowInfo.current.containerSize
    val maxHeight = with(density) { screen.height.toDp() } - 72.dp
    val maxWidth = with(density) { screen.width.toDp() } - 24.dp

    val flags = FLAG_HARDWARE_ACCELERATED or FLAG_WATCH_OUTSIDE_TOUCH or
        (if (focusable) 0 else FLAG_NOT_FOCUSABLE)
    // Grows out of the control that opened it, and shrinks back before it goes.
    val shown = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 520f)) }
    val close: (() -> Unit) -> Unit = { then ->
        if (!closing) {
            closing = true
            scope.launch { shown.animateTo(0f, tween(130)); then() }
        }
    }
    Popup(popupPositionProvider = position, onDismissRequest = { close(onDismiss) }, properties = PopupProperties(flags = flags)) {
        CompositionLocalProvider(LocalMenuClose provides close) {
            Column(
                content = content,
                modifier = Modifier
                    .graphicsLayer {
                        val scale = 0.8f + 0.2f * shown.value
                        scaleX = scale
                        scaleY = scale
                        alpha = shown.value.coerceIn(0f, 1f)
                        val x = when (alignment) { Alignment.Start -> 0.15f; Alignment.End -> 0.85f; else -> 0.5f }
                        transformOrigin = TransformOrigin(x, if (position.isOver) 1f else 0f)
                    }
                    .padding(ShadowRoom)
                    .widthIn(max = maxWidth)
                    .heightIn(max = maxHeight.coerceAtLeast(160.dp))
                    .width(IntrinsicSize.Max)
                    .dropShadow(shape, Shadow(radius = 16.dp, color = Color.Black.copy(alpha = if (colors.isDark) 0.3f else 0.12f), offset = DpOffset(0.dp, 6.dp)))
                    .glassBackdrop(shape, MenuSurface(colors), popover = true)
                    .border(1.dp, colors.primaryText.copy(alpha = 0.1f), shape)
                    .verticalScroll(rememberScrollState())
                    .padding(padding),
            )
        }
    }
}

/** Closes the menu a row is in, then does what the row is for. */
private val LocalMenuClose = staticCompositionLocalOf<(() -> Unit) -> Unit> { { it() } }

/** iOS `GlassPopoverRow`: an optional [icon], a title, an optional detail, and a checkmark when [selected]. */
@Composable
fun GlassPopoverRow(title: String, onClick: () -> Unit, selected: Boolean = false, detail: String? = null, icon: (@Composable () -> Unit)? = null, subtitle: String? = null) {
    val close = LocalMenuClose.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(min = 220.dp)
            .defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Button) { close(onClick) }
            .semantics { this.selected = selected }
            .padding(horizontal = 16.dp),
    ) {
        if (icon != null) Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { icon() }
        if (subtitle == null) Text(title, style = appFont(17.sp, FontWeight.Medium), color = Dime.colors.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        // A short note under the title, so a narrow menu never cuts the title to make room for it.
        else androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(title, style = appFont(17.sp, FontWeight.Medium), color = Dime.colors.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = appFont(14.sp), color = Dime.colors.subtitleText, maxLines = 2)
        }
        if (detail != null) Text(detail, style = appFont(17.sp), color = Dime.colors.subtitleText, maxLines = 1)
        // iOS: the checkmark is a little smaller than the title, semibold.
        Icon(
            painterResource(R.drawable.ic_sf_checkmark),
            contentDescription = null,
            tint = Dime.colors.primaryText,
            modifier = Modifier.size(15.dp).alpha(if (selected) 1f else 0f),
        )
    }
}

private class Anchored(val alignment: Alignment.Horizontal, val gap: Int, val room: Int, val above: Boolean) : PopupPositionProvider {
    /** Whether it ended up above its anchor. */
    var isOver by mutableStateOf(above)
        private set

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val menuWidth = popupContentSize.width - 2 * room
        val x = anchorBounds.left + alignment.align(menuWidth, anchorBounds.width, layoutDirection) - room
        val over = anchorBounds.top - gap - popupContentSize.height + room
        val under = anchorBounds.bottom + gap - room
        // On the other side when it only fits there.
        val fitsOver = over + room >= 0
        val fitsUnder = under + popupContentSize.height - room <= windowSize.height
        isOver = if (above) fitsOver || !fitsUnder else fitsOver && !fitsUnder
        val y = if (isOver) over else under
        // Fitting neither above nor below, it slides over its anchor rather than off the screen.
        return IntOffset(
            x.coerceIn(-room, (windowSize.width - popupContentSize.width + room).coerceAtLeast(-room)),
            y.coerceIn(-room, (windowSize.height - popupContentSize.height + room).coerceAtLeast(-room))
        )
    }
}

/** A [GlassPopoverRow] icon: [icon] in the subtitle colour at the title's size. */
@Composable
fun PopoverIcon(icon: Int) = Icon(painterResource(icon), contentDescription = null, tint = Dime.colors.subtitleText, modifier = Modifier.size(19.dp))
