// Adapted from Dime's Android port (rafsoh/dimeApp, components/TransactionRow.kt, commit 9eb8de5). GPL-3.0.
package com.dime.tracker.ui.dime

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** An item in a row's long-press menu. */
data class RowAction(val title: String, val onClick: () -> Unit)

/**
 * iOS `SingleTransactionView`: a transaction's [icon] (a [CategoryIcon]), title, subtitle and amount, with
 * [convertedAmount] under an amount in another currency. Upcoming rows ([future]) are greyed out, and
 * [repeating] ones carry a repeat badge.
 *
 * A tap calls [onClick], a long press shows [actions]. With [onSwipeDelete], swiping left reveals a delete
 * button: letting go past a fifth of the screen asks first (`confirmed` false), and past 42 % slides the row
 * away and deletes straight away (`confirmed` true).
 */
@Composable
fun TransactionRow(
    title: String,
    subtitle: String,
    amount: String,
    amountColor: Color,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    convertedAmount: String? = null,
    future: Boolean = false,
    repeating: Boolean = false,
    actions: List<RowAction> = emptyList(),
    onSwipeDelete: ((confirmed: Boolean) -> Unit)? = null,
) {
    val colors = Dime.colors
    val haptics = LocalHapticFeedback.current
    val screenWidth = LocalWindowInfo.current.containerSize.width.toFloat().coerceAtLeast(1f)

    // Read while drawing, never while composing, so a swipe only moves the row instead of redoing it every frame.
    var offset by remember { mutableFloatStateOf(0f) }
    val swiped by remember { derivedStateOf { offset != 0f } }

    val interaction = remember { MutableInteractionSource() }
    val highlighted = interaction.collectIsPressedAsState().value && !swiped
    val scale by animateFloatAsState(if (highlighted) 0.98f else 1f, spring(dampingRatio = 0.7f, stiffness = 630f))
    var showMenu by remember { mutableStateOf(false) }

    Box(modifier) {
        // Only there while the row is swiped.
        if (onSwipeDelete != null && swiped) SwipeDeleteButton({ offset }, screenWidth, Modifier.align(Alignment.CenterEnd))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .graphicsLayer {
                    translationX = offset
                    scaleX = scale
                    scaleY = scale
                }
                .background(if (highlighted) colors.settings else Color.Transparent, RoundedCornerShape(14.dp))
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onLongClick = if (actions.isEmpty()) null else {
                        {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            showMenu = true
                        }
                    },
                    onClick = onClick,
                )
                .then(
                    if (onSwipeDelete == null) Modifier else Modifier.draggable(
                        state = rememberDraggableState { offset = min(0f, offset + it) },
                        orientation = Orientation.Horizontal,
                        onDragStopped = {
                            val distance = abs(offset)
                            when {
                                distance > screenWidth * 0.42f -> {
                                    animate(offset, -screenWidth, animationSpec = tween(300)) { value, _ -> offset = value }
                                    onSwipeDelete(true)
                                }
                                else -> {
                                    if (distance > screenWidth * 0.2f) onSwipeDelete(false)
                                    animate(offset, 0f, animationSpec = tween(300)) { value, _ -> offset = value }
                                }
                            }
                        },
                    ),
                )
                .padding(vertical = 8.dp, horizontal = 10.dp),
        ) {
            Box {
                icon()
                if (repeating) RepeatBadge(Modifier.align(Alignment.BottomEnd).offset(5.dp, 5.dp))
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = appFont(17, FontWeight.Medium),
                    color = if (future) colors.subtitleText else colors.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = appFont(15, FontWeight.Medium),
                    color = if (future) colors.evenLighterText else colors.subtitleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                BasicText(
                    amount,
                    style = appFont(17, FontWeight.SemiBold).copy(color = if (future) colors.subtitleText else amountColor),
                    maxLines = 1,
                    // Finding a size measures the text several times over: only for amounts long enough to need it.
                    autoSize = if (amount.length > 14) TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 17.sp) else null,
                )
                if (convertedAmount != null) {
                    Text(convertedAmount, style = appFont(13, FontWeight.Medium), color = colors.subtitleText, maxLines = 1)
                }
            }
        }

        if (showMenu) {
            GlassPopoverMenu(onDismiss = { showMenu = false }, alignment = Alignment.End) {
                actions.forEach { action ->
                    GlassPopoverRow(action.title, onClick = {
                        showMenu = false
                        action.onClick()
                    })
                }
            }
        }
    }
}

/** The delete button a swiped row uncovers, growing with the swipe and turning red once letting go deletes. */
@Composable
private fun SwipeDeleteButton(offset: () -> Float, screenWidth: Float, modifier: Modifier) {
    val colors = Dime.colors
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(offset)
    val asks by remember(screenWidth) { derivedStateOf { abs(current()) > screenWidth * 0.2f } }
    val deletes by remember(screenWidth) { derivedStateOf { abs(current()) > screenWidth * 0.42f } }
    LaunchedEffect(asks) { if (asks) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    LaunchedEffect(deletes) { if (deletes) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
    // The bounce as it crosses the line where letting go deletes.
    val armed by animateFloatAsState(if (deletes) 1.08f else 1f, spring(dampingRatio = 0.55f, stiffness = 440f))
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .padding(end = 10.dp)
            .graphicsLayer {
                val reveal = min(1f, abs(current()) / (screenWidth * 0.2f))
                translationX = max(0f, 66.dp.toPx() + current())
                val size = (0.6f + 0.4f * reveal) * armed
                scaleX = size
                scaleY = size
                alpha = reveal
            }
            .size(44.dp)
            .background(if (deletes) colors.alertRed.copy(alpha = 0.35f) else colors.glassTint, CircleShape),
    ) {
        Icon(
            painterResource(if (deletes) R.drawable.ic_sf_trash_fill else R.drawable.ic_sf_trash),
            contentDescription = null,
            tint = if (deletes) colors.alertRed else colors.primaryText,
        )
    }
}

@Composable
fun RepeatBadge(modifier: Modifier = Modifier) {
    val colors = Dime.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(20.dp)
            .background(colors.primaryBackground, CircleShape)
            .background(colors.incomeGreen.copy(alpha = 0.25f), CircleShape),
    ) {
        Icon(painterResource(R.drawable.ic_sf_repeat), contentDescription = null, tint = colors.incomeGreen, modifier = Modifier.size(12.dp))
    }
}
