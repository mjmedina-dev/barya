// Adapted from Dime's Android port (rafsoh/dimeApp, components/GlassSegmentedPicker.kt, commit 9eb8de5). GPL-3.0.
package com.dime.tracker.ui.dime

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.launch
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** iOS `GlassSegmentedPicker`: titled segments in a glass capsule, the selected one on a darker capsule. */
@Composable
fun <T> GlassSegmentedPicker(
    selection: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    segmentPadding: Dp = 16.dp,
    /** Segments share the whole width equally, for a picker that spans the page. */
    fill: Boolean = false,
) {
    val colors = Dime.colors
    // Where each segment sits, so the highlight can slide from one to the next instead of jumping.
    val spots = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val chosen = options.indexOfFirst { it.first == selection }
    val left = remember { Animatable(0f) }
    val width = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(false) }
    val target = spots[chosen]
    LaunchedEffect(target) {
        val (x, w) = target ?: return@LaunchedEffect
        if (!shown) {
            // Where it starts: no slide in from the edge.
            left.snapTo(x); width.snapTo(w); shown = true
        } else {
            val glide = spring<Float>(dampingRatio = 0.78f, stiffness = 420f)
            launch { left.animateTo(x, glide) }
            width.animateTo(w, glide)
        }
    }
    val highlight = colors.primaryText.copy(alpha = 0.18f)
    // Drawn, not laid out: a slide only repaints the capsule, frame by frame.
    Box(modifier.glass(CircleShape).padding(4.dp).drawBehind {
        if (shown) drawRoundRect(highlight, Offset(left.value, 0f), Size(width.value, size.height), CornerRadius(size.height / 2))
    }) {
        Row(if (fill) Modifier.fillMaxWidth() else Modifier) {
            options.forEachIndexed { index, (value, title) ->
                val selected = value == selection
                val text by animateColorAsState(if (selected) colors.primaryText else colors.subtitleText, label = "segmentText")
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .then(if (fill) Modifier.weight(1f) else Modifier)
                        .height(36.dp)
                        .onPlaced {
                            val spot = it.positionInParent().x to it.size.width.toFloat()
                            if (spots[index] != spot) spots[index] = spot
                        }
                        .clip(CircleShape)
                        // The sliding highlight is the feedback: no tap shading on top of it.
                        .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(value) }
                        .semantics { this.selected = selected }
                        .padding(horizontal = segmentPadding),
                ) {
                    BasicText(
                        title,
                        style = appFont(17, FontWeight.SemiBold).copy(color = text),
                        maxLines = 1,
                        // iOS shrinks it to 80% before cutting it short.
                        autoSize = TextAutoSize.StepBased(minFontSize = 13.6.sp, maxFontSize = 17.sp, stepSize = 0.5.sp),
                    )
                }
            }
        }
    }
}
