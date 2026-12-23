package com.dime.tracker.ui.components

import androidx.compose.ui.draw.drawWithCache
import android.view.HapticFeedbackConstants
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.R
import com.dime.tracker.model.CurrencyParts
import com.dime.tracker.ui.dime.RepeatBadge
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.dime.glass
import com.dime.tracker.ui.dime.glassTint
import com.dime.tracker.ui.theme.BaryaTheme
import com.dime.tracker.ui.theme.LocalReducedMotion
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * High-FPS (90Hz/120Hz+) draw-phase press scale modifier:
 * Reads animated float strictly inside `graphicsLayer` (RenderNode GPU draw phase) so
 * zero recomposition and zero relayout occur during press/release frames.
 */
@Composable
fun Modifier.dimePressableScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.95f
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val reduceMotion = LocalReducedMotion.current
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed && !reduceMotion) pressedScale else 1f,
        animationSpec = spring(
            stiffness = Spring.StiffnessHigh,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "dimePressScale"
    )
    return this.graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}

@Composable
fun DimeDualAmountText(
    parts: CurrencyParts,
    style: TextStyle,
    modifier: Modifier = Modifier,
    symbolColor: Color = BaryaTheme.colors.subtitleText,
    digitColor: Color = BaryaTheme.colors.primaryText,
    maxLines: Int = 1
) {
    val annotated = remember(parts, symbolColor, digitColor) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = symbolColor)) {
                append(parts.prefix)
            }
            withStyle(SpanStyle(color = digitColor)) {
                append(parts.digits)
            }
        }
    }
    Text(
        text = annotated,
        style = style,
        maxLines = maxLines,
        // A long amount shrinks until all of it fits; it's never cut short.
        overflow = TextOverflow.Clip,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
        modifier = modifier
    )
}

/**
 * A key that, held down, repeats like a keyboard's Delete: once on the press, again after a short pause, then
 * faster and faster until let go. Returns the click to give the key, so a tap still acts once.
 */
@Composable
fun rememberHoldToRepeat(interaction: MutableInteractionSource, enabled: Boolean, action: () -> Unit): () -> Unit {
    val pressed by interaction.collectIsPressedAsState()
    val latest by rememberUpdatedState(action)
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(pressed, enabled) {
        if (!pressed || !enabled) return@LaunchedEffect
        repeated = false
        kotlinx.coroutines.delay(400)
        repeated = true
        var gap = 100L
        while (true) {
            latest()
            kotlinx.coroutines.delay(gap)
            gap = (gap - 10).coerceAtLeast(40)
        }
    }
    // Letting go after it repeated is not one more tap.
    return { if (!repeated) latest(); repeated = false }
}

@Composable
fun DimeGlassCircleButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = BaryaTheme.colors.glassTint,
    iconTint: Color = BaryaTheme.colors.primaryText,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    /** Held down, it repeats, like a keyboard's Delete. */
    repeatOnHold: Boolean = false
) {
    // Dime's `GlassIconButton`: a 44 dp glass circle (blurred backdrop, 10 % tint, hairline edge).
    val interactionSource = remember { MutableInteractionSource() }
    val click = if (repeatOnHold) rememberHoldToRepeat(interactionSource, true, onClick) else onClick
    Surface(
        shape = CircleShape,
        color = Color.Transparent,
        modifier = modifier
            .size(size)
            .dimePressableScale(interactionSource, pressedScale = 0.93f)
            .glass(CircleShape, containerColor)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = click
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun DimeChoicePill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Dime's glass capsule: the chosen one filled, the rest glass.
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = if (isSelected) BaryaTheme.colors.darkBackground else Color.Transparent,
        modifier = modifier
            .dimePressableScale(interactionSource, pressedScale = 0.96f)
            .semantics { selected = isSelected }
            .then(if (isSelected) Modifier else Modifier.glass(CircleShape))
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.RadioButton,
                onClick = onClick
            )
    ) {
        Text(
            text = label,
            style = appFont(17, FontWeight.Medium),
            color = if (isSelected) BaryaTheme.colors.lightIcon else BaryaTheme.colors.primaryText,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

@Composable
fun DimeInsightsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = BaryaTheme.colors.settings,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.dimePressableScale(interaction, 0.98f).clip(shape).clickable(interactionSource = interaction, indication = null, onClick = onClick)
                else Modifier
            ),
        shape = shape,
        color = containerColor
    ) {
        Column(
            modifier = Modifier.padding(padding),
            content = content
        )
    }
}

@Composable
fun CategoryEmojiTile(
    emoji: String,
    colorHex: Long,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    isSelected: Boolean = false,
    showRepeatBadge: Boolean = false
) {
    // Dime's `EmojiLogView`: a 41 dp tile, 12 dp corners, the category colour at 25 %, a 20 sp emoji; other sizes
    // keep those proportions.
    val baseColor = Color(colorHex)
    val shape = RoundedCornerShape(size * (12f / 41f))
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(baseColor.copy(alpha = if (isSelected) 0.35f else 0.25f))
                .then(
                    if (isSelected) Modifier.border(2.dp, baseColor.copy(alpha = 0.73f), shape)
                    else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = emoji,
                fontSize = (size.value * (20f / 41f)).sp
            )
        }

        if (showRepeatBadge) {
            RepeatBadge(Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = 5.dp))
        }
    }
}

@Composable
fun DimeBudgetMeter(
    progressRatio: Float,
    fillColor: Color,
    elapsedRatio: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 14.dp
) {
    val trackColor = BaryaTheme.colors.primaryText.copy(alpha = 0.12f)
    val tickColor = BaryaTheme.colors.primaryText
    val shadowColor = if (tickColor.luminance() > 0.5f) Color.Black else Color.White

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .drawWithCache {
                val r = CornerRadius(size.height / 2f, size.height / 2f)
                val clamped = progressRatio.coerceIn(0f, 1f)
                val filled = Size((size.width * clamped).coerceAtLeast(size.height).coerceAtMost(size.width), size.height)
                val arrow = elapsedRatio?.let {
                    val w = maxOf(10.dp.toPx(), size.height)
                    val top = -3.dp.toPx()
                    val cx = (size.width * it).coerceIn(size.height / 2, maxOf(size.height / 2, size.width - size.height / 2))
                    Path().apply {
                        moveTo(cx - w / 2, top)
                        lineTo(cx + w / 2, top)
                        lineTo(cx, top + w * 0.46f)
                        close()
                    }
                }
                // A soft shadow, so the arrow still shows over a bar of its own colour.
                val shadows = listOf(7.dp to 0.18f, 5.dp to 0.28f, 3.dp to 0.45f).map { (width, alpha) ->
                    shadowColor.copy(alpha = alpha) to Stroke(width = width.toPx(), join = StrokeJoin.Round)
                }
                val edge = Stroke(width = 1.3.dp.toPx(), join = StrokeJoin.Round)
                onDrawBehind {
                    drawRoundRect(color = trackColor, size = size, cornerRadius = r)
                    if (clamped > 0.005f) drawRoundRect(color = fillColor, size = filled, cornerRadius = r)
                    if (arrow != null) {
                        shadows.forEach { (color, stroke) -> drawPath(arrow, color, style = stroke) }
                        drawPath(arrow, tickColor)
                        drawPath(arrow, tickColor, style = edge)
                    }
                }
            }
    )
}

/**
 * 1:1 Dime `NumberPad.swift`:
 * Supports both Type 2 (`centsShiftMode = true` -> bottom-left key is Dime's `tag-cross.svg` backspace)
 * and Type 1 (`centsShiftMode = false` -> bottom-left key is `.`), plus the `+ − × ÷ =` calculator bar.
 */
@Composable
fun DimeNumberPad(
    centsShiftMode: Boolean,
    showOperatorRow: Boolean,
    onKeyClick: (String) -> Unit,
    onBackspaceClick: () -> Unit,
    onOperatorClick: (String) -> Unit,
    onEqualsClick: () -> Unit,
    onSubmit: () -> Unit,
    submitEnabled: Boolean,
    hapticsEnabled: Boolean,
    submitColor: Color? = null,
    allowDecimal: Boolean = true,
    /** The height of its four rows of digits; by default a share of the screen. */
    keysHeight: Dp? = null,
    /** The bottom-right key's icon; null leaves its place empty. */
    @DrawableRes submitIcon: Int? = R.drawable.ic_sf_checkmark,
    submitDescription: String = "Submit transaction",
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    fun tapHaptic() {
        if (hapticsEnabled) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    val padHeight = keysHeight ?: ((LocalConfiguration.current.screenHeightDp.dp / 2.5f) - 15.dp).coerceAtMost(400.dp)
    val keyHeight = padHeight * 0.22f
    val keySpacing = padHeight * 0.04f
    val keyShape = RoundedCornerShape(keyHeight * 0.4f)
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9")
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(keySpacing)
    ) {
        if (showOperatorRow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("÷", "×", "−", "+", "=").forEach { op ->
                    val opInteraction = remember { MutableInteractionSource() }
                    Surface(
                        shape = CircleShape,
                        color = Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .dimePressableScale(opInteraction, pressedScale = 0.94f)
                            .glass(CircleShape)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = opInteraction,
                                indication = LocalIndication.current
                            ) {
                                tapHaptic()
                                if (op == "=") onEqualsClick() else onOperatorClick(op)
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = op,
                                style = appFont(20, FontWeight.Medium),
                                color = BaryaTheme.colors.primaryText
                            )
                        }
                    }
                }
            }
        }

        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { digit ->
                    val digitInteraction = remember { MutableInteractionSource() }
                    Surface(
                        shape = keyShape,
                        color = Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .height(keyHeight)
                            .glass(keyShape)
                            .dimePressableScale(digitInteraction, pressedScale = 0.95f)
                            .clip(keyShape)
                            .clickable(
                                interactionSource = digitInteraction,
                                indication = LocalIndication.current
                            ) {
                                tapHaptic()
                                onKeyClick(digit)
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = digit,
                                style = appFont(34),
                                color = BaryaTheme.colors.primaryText
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val useBackspaceSlot = (centsShiftMode || !allowDecimal) && !showOperatorRow
            val leftInteraction = remember { MutableInteractionSource() }
            // As Delete it repeats while held; as "." it types once.
            val deleteKey = rememberHoldToRepeat(leftInteraction, useBackspaceSlot) { tapHaptic(); onBackspaceClick() }
            Surface(
                shape = keyShape,
                color = Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .height(keyHeight)
                    .glass(keyShape)
                    .dimePressableScale(leftInteraction, pressedScale = 0.95f)
                    .clip(keyShape)
                    .clickable(
                        interactionSource = leftInteraction,
                        indication = LocalIndication.current
                    ) {
                        if (useBackspaceSlot) deleteKey() else { tapHaptic(); onKeyClick(".") }
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (useBackspaceSlot) {
                        Icon(
                            painter = painterResource(R.drawable.ic_tag_cross),
                            contentDescription = "Delete last digit",
                            tint = BaryaTheme.colors.primaryText,
                            modifier = Modifier.size(32.dp)
                        )
                    } else {
                        Text(
                            text = ".",
                            style = appFont(34),
                            color = BaryaTheme.colors.primaryText
                        )
                    }
                }
            }

            val zeroInteraction = remember { MutableInteractionSource() }
            Surface(
                shape = keyShape,
                color = Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .height(keyHeight)
                    .glass(keyShape)
                    .dimePressableScale(zeroInteraction, pressedScale = 0.95f)
                    .clip(keyShape)
                    .clickable(
                        interactionSource = zeroInteraction,
                        indication = LocalIndication.current
                    ) {
                        tapHaptic()
                        onKeyClick("0")
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "0",
                        style = appFont(34),
                        color = BaryaTheme.colors.primaryText
                    )
                }
            }

            val submitInteraction = remember { MutableInteractionSource() }
            if (submitIcon == null) Spacer(Modifier.weight(1f).height(keyHeight)) else Surface(
                shape = keyShape,
                color = (submitColor ?: BaryaTheme.colors.darkBackground).let { if (submitEnabled) it else it.copy(alpha = 0.35f) },
                modifier = Modifier
                    .weight(1f)
                    .height(keyHeight)
                    .dimePressableScale(submitInteraction, pressedScale = 0.95f)
                    .clip(keyShape)
                    .clickable(
                        enabled = submitEnabled,
                        interactionSource = submitInteraction,
                        indication = LocalIndication.current
                    ) {
                        tapHaptic()
                        onSubmit()
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(submitIcon),
                        contentDescription = submitDescription,
                        tint = if (submitColor != null) Color.White else BaryaTheme.colors.lightIcon,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun DimeEmptyState(
    @DrawableRes iconRes: Int,
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 64.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        EmptyMessage(iconRes, title)
        if (actionLabel != null && onAction != null) Box(Modifier.padding(top = 20.dp)) { EmptyActions(actionLabel, onAction) }
    }
}

/** Dime's `EmptyStateView`: a 46 dp symbol over a 20 sp medium message, both in the subtitle colour. */
@Composable
private fun EmptyMessage(@DrawableRes iconRes: Int, title: String) = Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier.widthIn(max = 280.dp)
) {
    Icon(painterResource(iconRes), contentDescription = null, tint = BaryaTheme.colors.subtitleText, modifier = Modifier.size(46.dp))
    Text(title, style = appFont(20, FontWeight.Medium), color = BaryaTheme.colors.subtitleText, textAlign = TextAlign.Center)
}

@Composable
private fun EmptyActions(actionLabel: String, onAction: () -> Unit, secondaryActionLabel: String? = null, onSecondaryAction: (() -> Unit)? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = CircleShape,
            color = BaryaTheme.colors.darkBackground,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onAction)
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = BaryaTheme.colors.lightIcon,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
            )
        }
        if (secondaryActionLabel != null && onSecondaryAction != null) {
            Surface(
                shape = CircleShape,
                color = BaryaTheme.colors.secondaryBackground,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onSecondaryAction)
            ) {
                Text(
                    text = secondaryActionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = BaryaTheme.colors.primaryText,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
    }
}

/**
 * A page with nothing in it yet: the icon and message in the exact middle of the screen, the same on every page, so
 * switching between them moves nothing. Buttons hang below without shifting it, and [above] (Budgets' accounts) sits
 * over it at the top; only if that reaches the middle does the message move down. A screen too short for it all scrolls.
 */
@Composable
fun EmptyPage(
    @DrawableRes iconRes: Int,
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    above: (@Composable () -> Unit)? = null
) = androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val page = constraints.maxHeight
    val scroll = rememberScrollState()
    val clearance = com.dime.tracker.ui.dime.tabBarClearance()
    val window = androidx.compose.ui.platform.LocalWindowInfo.current
    androidx.compose.ui.layout.Layout(
        contents = listOf(
            { EmptyMessage(iconRes, title) },
            { if (actionLabel != null && onAction != null) EmptyActions(actionLabel, onAction, secondaryActionLabel, onSecondaryAction) },
            { above?.invoke() }
        ),
        modifier = Modifier.fillMaxWidth().verticalScroll(scroll)
    ) { (messages, actions, tops), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val message = messages.first().measure(loose)
        val action = actions.firstOrNull()?.measure(loose)
        val top = tops.firstOrNull()?.measure(loose)
        val gap = 20.dp.roundToPx()
        val middle = (window.containerSize.height - message.height) / 2
        val lowest = if (top == null) 0 else top.height + gap
        val needed = maxOf(middle, lowest) + message.height + (if (action != null) gap + action.height else 0) + clearance.roundToPx()
        layout(constraints.maxWidth, maxOf(page, needed)) {
            // A page may start below the status bar or its buttons: where it starts is taken off, however far it's scrolled.
            val start = (coordinates?.positionInRoot()?.y ?: 0f).toInt() + scroll.value
            val from = maxOf(middle - start, lowest)
            top?.place(0, 0)
            message.place((constraints.maxWidth - message.width) / 2, from)
            action?.place((constraints.maxWidth - action.width) / 2, from + message.height + gap)
        }
    }
}
