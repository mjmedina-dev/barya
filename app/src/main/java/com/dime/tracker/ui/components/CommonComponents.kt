package com.dime.tracker.ui.components

import android.view.HapticFeedbackConstants
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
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
import com.dime.tracker.model.CategoryBreakdownItem
import com.dime.tracker.model.CurrencyOption
import com.dime.tracker.model.CurrencyParts
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.TrendBar
import com.dime.tracker.ui.theme.BaryaTheme
import com.dime.tracker.ui.theme.LocalReducedMotion
import kotlin.math.atan2
import kotlin.math.hypot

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
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

@Composable
fun DimeGlassCircleButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = BaryaTheme.colors.secondaryBackground,
    iconTint: Color = BaryaTheme.colors.primaryText,
    size: Dp = 44.dp,
    iconSize: Dp = 19.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = modifier
            .size(size)
            .dimePressableScale(interactionSource, pressedScale = 0.93f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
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
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = if (isSelected) BaryaTheme.colors.darkBackground else BaryaTheme.colors.secondaryBackground,
        modifier = modifier
            .dimePressableScale(interactionSource, pressedScale = 0.96f)
            .semantics { selected = isSelected }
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
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) BaryaTheme.colors.lightIcon else BaryaTheme.colors.primaryText,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun DimeInsightsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = BaryaTheme.colors.budgetBackground,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.large
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick)
                else Modifier
            ),
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.3.dp, BaryaTheme.colors.outline)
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
    val baseColor = Color(colorHex)
    val shape = MaterialTheme.shapes.small
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(baseColor.copy(alpha = if (isSelected) 0.30f else 0.22f))
                .then(
                    if (isSelected) Modifier.border(1.8.dp, baseColor, shape)
                    else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = emoji,
                fontSize = (size.value * 0.45f).sp
            )
        }

        if (showRepeatBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .size(19.dp)
                    .clip(CircleShape)
                    .background(BaryaTheme.colors.primaryBackground)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(BaryaTheme.colors.incomeGreen.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_repeat),
                    contentDescription = null,
                    tint = BaryaTheme.colors.incomeGreen,
                    modifier = Modifier.size(10.dp)
                )
            }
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
    val trackColor = BaryaTheme.colors.secondaryBackground
    val tickColor = BaryaTheme.colors.primaryText.copy(alpha = 0.45f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(MaterialTheme.shapes.extraSmall)
    ) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = trackColor,
            size = size,
            cornerRadius = r
        )

        val clamped = progressRatio.coerceIn(0f, 1f)
        if (clamped > 0.005f) {
            val fillWidth = (size.width * clamped).coerceAtLeast(size.height)
            drawRoundRect(
                color = fillColor,
                size = Size(fillWidth.coerceAtMost(size.width), size.height),
                cornerRadius = r
            )
        }

        if (elapsedRatio != null && elapsedRatio in 0.03f..0.97f) {
            val tickX = size.width * elapsedRatio
            drawLine(
                color = tickColor,
                start = Offset(tickX, 1.5.dp.toPx()),
                end = Offset(tickX, size.height - 1.5.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun DimeSparklineGraph(
    points: List<Double>,
    isPositive: Boolean,
    modifier: Modifier = Modifier
) {
    val strokeColor = if (isPositive) BaryaTheme.colors.incomeGreen else BaryaTheme.colors.alertRed
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
    ) {
        if (points.size < 2) return@Canvas
        val minVal = points.minOrNull() ?: 0.0
        val maxVal = points.maxOrNull() ?: 1.0
        val span = (maxVal - minVal).takeIf { it > 0.001 } ?: 1.0
        val stepX = size.width / (points.size - 1).toFloat()

        val path = Path()
        points.forEachIndexed { idx, v ->
            val x = idx * stepX
            val normY = ((v - minVal) / span).toFloat()
            val y = size.height - (normY * (size.height - 4.dp.toPx())) - 2.dp.toPx()
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = strokeColor,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun DimeDonutChart(
    items: List<CategoryBreakdownItem>,
    selectedCategoryId: Long?,
    onSelectCategory: (Long?) -> Unit,
    centerTitle: String,
    centerParts: CurrencyParts,
    centerSubtitle: String,
    animated: Boolean,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReducedMotion.current
    var animPlayed by remember { mutableStateOf(!animated || reduceMotion) }
    LaunchedEffect(items, animated, reduceMotion) { animPlayed = true }
    val sweepScale by animateFloatAsState(
        targetValue = if (animPlayed) 1f else 0f,
        animationSpec = tween(durationMillis = if (!animated || reduceMotion) 0 else 450),
        label = "donutSweep"
    )

    val ringTrackColor = BaryaTheme.colors.secondaryBackground

    Box(
        modifier = modifier.size(216.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
                .pointerInput(items, selectedCategoryId) {
                    detectTapGestures { offset ->
                        if (items.isEmpty()) return@detectTapGestures
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val dx = offset.x - center.x
                        val dy = offset.y - center.y
                        val dist = hypot(dx, dy)
                        val outerR = minOf(size.width, size.height) / 2f
                        val innerR = outerR * 0.55f
                        if (dist < innerR || dist > outerR * 1.15f) {
                            onSelectCategory(null)
                            return@detectTapGestures
                        }
                        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                        if (angle < 0f) angle += 360f
                        var startAngle = 0f
                        for (item in items) {
                            val sweep = (item.percentage / 100f) * 360f
                            if (angle in startAngle..(startAngle + sweep)) {
                                val next = if (selectedCategoryId == item.category.id) null else item.category.id
                                onSelectCategory(next)
                                return@detectTapGestures
                            }
                            startAngle += sweep
                        }
                    }
                }
        ) {
            val strokePx = 28.dp.toPx()
            val selectedStrokePx = 34.dp.toPx()

            if (items.isEmpty()) {
                drawArc(
                    color = ringTrackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokePx)
                )
            } else {
                var startAngle = -90f
                val baseGap = if (items.size > 1) 2.2f else 0f
                items.forEach { item ->
                    val rawSweep = (item.percentage / 100f) * 360f * sweepScale
                    val effectiveGap = if (rawSweep > baseGap * 2.2f) baseGap else 0f
                    val sweep = (rawSweep - effectiveGap).coerceAtLeast(0.4f)
                    val isSelected = selectedCategoryId == item.category.id
                    val alpha = if (selectedCategoryId == null || isSelected) 1f else 0.30f
                    drawArc(
                        color = Color(item.category.colorHex).copy(alpha = alpha),
                        startAngle = startAngle + effectiveGap / 2f,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = Stroke(
                            width = if (isSelected) selectedStrokePx else strokePx,
                            cap = StrokeCap.Butt
                        )
                    )
                    startAngle += rawSweep
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 36.dp)
        ) {
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.labelMedium,
                color = BaryaTheme.colors.subtitleText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            DimeDualAmountText(
                parts = centerParts,
                style = MaterialTheme.typography.titleLarge
            )
            if (centerSubtitle.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = centerSubtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = BaryaTheme.colors.subtitleText
                )
            }
        }
    }
}

@Composable
fun DimeTrendBarChart(
    bars: List<TrendBar>,
    currency: CurrencyOption,
    showCents: Boolean,
    isIncomeMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val values = remember(bars, isIncomeMode) {
        bars.map { if (isIncomeMode) it.income else it.expense }
    }
    val maxVal = values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    val nonZero = values.filter { it > 0.0 }
    val avgVal = if (nonZero.isNotEmpty()) values.sum() / bars.size else 0.0

    val activeBarColor = if (isIncomeMode) BaryaTheme.colors.incomeGreen else BaryaTheme.colors.darkBackground
    val mutedBarColor = if (isIncomeMode) {
        BaryaTheme.colors.incomeGreen.copy(alpha = 0.35f)
    } else {
        BaryaTheme.colors.darkBackground.copy(alpha = 0.24f)
    }
    val trackColor = BaryaTheme.colors.secondaryBackground
    val avgLineColor = BaryaTheme.colors.subtitleText.copy(alpha = 0.55f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isIncomeMode) "Income Trend" else "Spending Trend",
                style = MaterialTheme.typography.labelLarge,
                color = BaryaTheme.colors.subtitleText,
                modifier = Modifier.semantics { heading() }
            )
            if (avgVal > 0.0) {
                Text(
                    text = "Avg ${DimeAnalytics.formatCurrency(avgVal, currency, showCents)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = BaryaTheme.colors.subtitleText
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (bars.size <= 7) {
            Row(modifier = Modifier.fillMaxWidth()) {
                bars.forEachIndexed { idx, _ ->
                    val v = values[idx]
                    Text(
                        text = DimeAnalytics.formatCompactBarValue(v),
                        style = MaterialTheme.typography.labelMedium,
                        color = BaryaTheme.colors.subtitleText,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (bars.isEmpty()) return@Canvas
                val count = bars.size
                val slotWidth = size.width / count
                val barWidth = (slotWidth * 0.54f).coerceIn(8.dp.toPx(), 32.dp.toPx())
                val corner = CornerRadius(8.dp.toPx(), 8.dp.toPx())

                if (avgVal > 0.0) {
                    val avgY = size.height - ((avgVal / maxVal).toFloat().coerceIn(0f, 1f) * (size.height - 6.dp.toPx()))
                    drawLine(
                        color = avgLineColor,
                        start = Offset(0f, avgY),
                        end = Offset(size.width, avgY),
                        strokeWidth = 1.3.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 9f), 0f)
                    )
                }

                bars.forEachIndexed { index, bar ->
                    val left = index * slotWidth + (slotWidth - barWidth) / 2f
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(left, 0f),
                        size = Size(barWidth, size.height),
                        cornerRadius = corner
                    )

                    val v = values[index]
                    if (v > 0.0) {
                        val ratio = (v / maxVal).toFloat().coerceIn(0.06f, 1f)
                        val barH = ratio * size.height
                        drawRoundRect(
                            color = if (bar.isCurrent) activeBarColor else mutedBarColor,
                            topLeft = Offset(left, size.height - barH),
                            size = Size(barWidth, barH),
                            cornerRadius = corner
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            bars.forEach { bar ->
                Text(
                    text = bar.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (bar.isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (bar.isCurrent) BaryaTheme.colors.primaryText else BaryaTheme.colors.subtitleText,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * 1:1 Dime `NumberPad.swift`:
 * Supports both Type 1 (`centsShiftMode = true` -> bottom-left key is Dime's `tag-cross.svg` backspace)
 * and Type 2 (`centsShiftMode = false` -> bottom-left key is `.`), plus the `+ − × ÷ =` calculator bar.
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
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    fun tapHaptic() {
        if (hapticsEnabled) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    val keyShape = MaterialTheme.shapes.large
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9")
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showOperatorRow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("÷", "×", "−", "+", "=").forEach { op ->
                    val opInteraction = remember { MutableInteractionSource() }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = BaryaTheme.colors.secondaryBackground,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .dimePressableScale(opInteraction, pressedScale = 0.94f)
                            .clip(MaterialTheme.shapes.medium)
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
                                style = MaterialTheme.typography.titleLarge,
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
                        color = BaryaTheme.colors.secondaryBackground,
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp)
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
                                fontSize = 29.sp,
                                fontWeight = FontWeight.Normal,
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
            val useBackspaceSlot = centsShiftMode && !showOperatorRow
            val leftInteraction = remember { MutableInteractionSource() }
            Surface(
                shape = keyShape,
                color = BaryaTheme.colors.secondaryBackground,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
                    .dimePressableScale(leftInteraction, pressedScale = 0.95f)
                    .clip(keyShape)
                    .clickable(
                        interactionSource = leftInteraction,
                        indication = LocalIndication.current
                    ) {
                        tapHaptic()
                        if (useBackspaceSlot) onBackspaceClick() else onKeyClick(".")
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (useBackspaceSlot) {
                        Icon(
                            painter = painterResource(R.drawable.ic_backspace),
                            contentDescription = "Delete last digit",
                            tint = BaryaTheme.colors.primaryText,
                            modifier = Modifier.size(26.dp)
                        )
                    } else {
                        Text(
                            text = ".",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Normal,
                            color = BaryaTheme.colors.primaryText
                        )
                    }
                }
            }

            val zeroInteraction = remember { MutableInteractionSource() }
            Surface(
                shape = keyShape,
                color = BaryaTheme.colors.secondaryBackground,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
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
                        fontSize = 29.sp,
                        fontWeight = FontWeight.Normal,
                        color = BaryaTheme.colors.primaryText
                    )
                }
            }

            val submitInteraction = remember { MutableInteractionSource() }
            Surface(
                shape = keyShape,
                color = if (submitEnabled) {
                    BaryaTheme.colors.darkBackground
                } else {
                    BaryaTheme.colors.darkBackground.copy(alpha = 0.35f)
                },
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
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
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = "Submit transaction",
                        tint = BaryaTheme.colors.lightIcon,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun DimeFloatingPeriodStepper(
    title: String,
    selectedPeriod: TimePeriod,
    canStepForward: Boolean,
    onStepBackward: () -> Unit,
    onStepForward: () -> Unit,
    onSelectPeriod: (TimePeriod) -> Unit,
    modifier: Modifier = Modifier
) {
    var showPeriodMenu by remember { mutableStateOf(false) }

    Surface(
        shape = CircleShape,
        color = BaryaTheme.colors.secondaryBackground,
        border = BorderStroke(1.3.dp, BaryaTheme.colors.outline),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.height(48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedPeriod != TimePeriod.ALL) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onStepBackward),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_left),
                        contentDescription = "Previous period",
                        tint = BaryaTheme.colors.primaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(18.dp))
            }

            Box {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { showPeriodMenu = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = BaryaTheme.colors.primaryText
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_up_down),
                        contentDescription = "Change period type",
                        tint = BaryaTheme.colors.subtitleText,
                        modifier = Modifier.size(15.dp)
                    )
                }

                DropdownMenu(
                    expanded = showPeriodMenu,
                    onDismissRequest = { showPeriodMenu = false }
                ) {
                    listOf(TimePeriod.WEEK, TimePeriod.MONTH, TimePeriod.YEAR, TimePeriod.ALL).forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.label,
                                    fontWeight = if (option == selectedPeriod) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                onSelectPeriod(option)
                                showPeriodMenu = false
                            }
                        )
                    }
                }
            }

            if (selectedPeriod != TimePeriod.ALL) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canStepForward, role = Role.Button, onClick = onStepForward),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = "Next period",
                        tint = if (canStepForward) BaryaTheme.colors.primaryText else BaryaTheme.colors.evenLighterText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(18.dp))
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
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 64.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = BaryaTheme.colors.evenLighterText,
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = BaryaTheme.colors.subtitleText,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(20.dp))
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
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    trailingText: String? = null,
    onTrailingClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = BaryaTheme.colors.subtitleText,
            modifier = Modifier.semantics { heading() }
        )
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelLarge,
                color = if (onTrailingClick != null) BaryaTheme.colors.primaryText else BaryaTheme.colors.subtitleText,
                modifier = if (onTrailingClick != null) {
                    Modifier
                        .clip(MaterialTheme.shapes.extraSmall)
                        .clickable(onClick = onTrailingClick)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                } else Modifier
            )
        }
    }
}
