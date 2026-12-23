// First launch: Log, Insights and Budgets as they look in the app, built from the same parts, with made-up entries.
// Each plays once, while its page is still sliding in, then can be tried. Nothing in them is saved.
package com.dime.tracker.ui.screens

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.model.CurrencyOption
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.ui.components.DimeBudgetMeter
import com.dime.tracker.ui.components.DimeDualAmountText
import com.dime.tracker.ui.components.DimeInsightsCard
import com.dime.tracker.ui.components.dimePressableScale
import com.dime.tracker.ui.dime.CategoryIcon
import com.dime.tracker.ui.dime.DayHeader
import com.dime.tracker.ui.dime.TransactionRow
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.theme.BaryaTheme
import com.dime.tracker.ui.theme.LocalReducedMotion
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/** An amount in the app's two tones that rolls over to its new value. */
@Composable
private fun RollingAmount(amount: Double, currency: CurrencyOption, style: TextStyle, modifier: Modifier = Modifier, color: Color = BaryaTheme.colors.primaryText) = AnimatedContent(
    amount, modifier, label = "roll",
    transitionSpec = {
        (slideInVertically(spring(0.9f, 1400f)) { it / 2 } + fadeIn(tween(90))) togetherWith
            (slideOutVertically(tween(90)) { -it / 2 } + fadeOut(tween(60))) using SizeTransform(clip = false)
    },
) { DimeDualAmountText(DimeAnalytics.splitCurrency(it, currency), style, digitColor = color) }

/** What tapping the picture does. */
@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, style = appFont(15, FontWeight.Medium), color = BaryaTheme.colors.subtitleText, maxLines = 1, modifier = modifier)

/** A light tap, as on the number pad. */
@Composable
private fun rememberTap(): () -> Unit {
    val view = LocalView.current
    return remember(view) { { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); Unit } }
}

private class Sample(val note: String, val category: String, val emoji: String, val color: Color, val amount: Double)

private val CoffeeColor = Color(0xFFFDBC3B)
private val FoodColor = Color(0xFFFE724E)

private val Samples = listOf(
    Sample("Iced latte", "Coffee", "☕", CoffeeColor, 165.0),
    Sample("Lunch with friends", "Food", "🍔", FoodColor, 320.0),
    Sample("Ride home", "Transport", "🚌", Color(0xFF279AF4), 48.0),
)

/** The Log screen: what was spent today over its entries. The add button logs the next one. */
@Composable
internal fun LoggingPicture(here: Boolean, currency: CurrencyOption) {
    val colors = BaryaTheme.colors
    val still = LocalReducedMotion.current
    val tap = rememberTap()
    var count by remember { mutableIntStateOf(if (still) 1 else 0) }
    LaunchedEffect(here) { if (here && count == 0) count = 1 }
    val spent = Samples.take(count).sumOf { it.amount }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        Text("Spent today", style = appFont(20, FontWeight.Medium), color = colors.subtitleText)
        RollingAmount(spent, currency, appFont(65))
        DayHeader("TODAY", DimeAnalytics.formatCurrency(-spent, currency), Modifier.padding(horizontal = 10.dp))
        // Room for all three is kept, so nothing jumps.
        Column(Modifier.fillMaxWidth().height(180.dp)) {
            Samples.forEachIndexed { i, sample ->
                AnimatedVisibility(
                    i < count,
                    enter = expandVertically(spring(1f, 1400f)) + fadeIn(tween(100)),
                    exit = shrinkVertically(spring(1f, 1400f)) + fadeOut(tween(80)),
                ) {
                    TransactionRow(
                        title = sample.note,
                        subtitle = sample.category,
                        amount = DimeAnalytics.formatCurrency(-sample.amount, currency),
                        amountColor = colors.primaryText,
                        icon = { CategoryIcon(emoji = sample.emoji, color = sample.color) },
                        onClick = {},
                    )
                }
            }
        }
        val interaction = remember { MutableInteractionSource() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .dimePressableScale(interaction, 0.92f)
                .size(76.dp, 48.dp)
                .clip(CircleShape)
                .background(colors.darkBackground)
                .clickable(interaction, null) {
                    tap()
                    count = if (count == Samples.size) 0 else count + 1
                },
        ) { Icon(painterResource(R.drawable.ic_plus_bold), null, tint = colors.lightIcon, modifier = Modifier.size(20.dp)) }
        Hint(if (count == Samples.size) "Tap to start over" else "Tap to log one", Modifier.padding(top = 8.dp))
    }
}

/** This week and the one before, Monday to Sunday. */
private val Weeks = listOf(
    listOf(165.0, 320.0, 95.0, 540.0, 210.0, 680.0, 440.0),
    listOf(240.0, 410.0, 380.0, 150.0, 620.0, 745.0, 255.0),
)

/** The Insights card with its own chart. The arrows step between two weeks; a tap on a bar shows that day. */
@Composable
internal fun InsightsPicture(here: Boolean, currency: CurrencyOption) {
    val colors = BaryaTheme.colors
    val still = LocalReducedMotion.current
    val tap = rememberTap()
    var back by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Int?>(null) }
    // The bars wait at nothing until the page is here, then spring up.
    var grown by remember { mutableStateOf(still) }
    LaunchedEffect(here) { if (here) grown = true }
    val week = Weeks[back]
    val monday = remember { LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
    val bars = remember(back, selected, grown) {
        week.mapIndexed { i, amount ->
            val day = monday.minusWeeks(back.toLong()).plusDays(i.toLong())
            ChartBucket(day, day, listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[i], if (grown) amount else 0.0, isCurrent = selected == i, isFuture = false)
        }
    }
    val day = selected?.let { listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")[it] }
    fun step() { tap(); selected = null; back = 1 - back }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        DimeInsightsCard(padding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(day ?: if (back == 0) "This Week" else "Last Week", style = appFont(17, FontWeight.SemiBold), color = colors.primaryText, maxLines = 1, modifier = Modifier.weight(1f))
                Chevron(R.drawable.ic_sf_chevron_left, "Previous", enabled = true, onClick = ::step)
                Chevron(R.drawable.ic_sf_chevron_right, "Next", enabled = true, onClick = ::step)
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RollingAmount(selected?.let { week[it] } ?: week.sum(), currency, appFont(44, FontWeight.SemiBold))
                Text("spent", style = appFont(17, FontWeight.Medium), color = colors.subtitleText, modifier = Modifier.padding(bottom = 7.dp))
            }
            val change = ((Weeks[0].sum() / Weeks[1].sum() - 1) * 100).toInt()
            fun money(amount: Double) = DimeAnalytics.formatCurrency(amount, currency)
            if (day == null && back == 0) ChangeLabel(change, "last week", Modifier.padding(top = 2.dp))
            else Text(
                if (day != null) "of ${money(week.sum())} ${if (back == 0) "this week" else "last week"}" else "${money(week.average())} a day",
                style = appFont(15, FontWeight.Medium), color = colors.subtitleText, modifier = Modifier.padding(top = 2.dp),
            )
            Box(Modifier.padding(top = 16.dp)) {
                InsightsBarChart(
                    bars = bars, average = if (grown) week.average() else 0.0, emptyText = "", currency = currency, quick = true,
                    onSelect = { bar -> tap(); bars.indexOf(bar).let { selected = if (selected == it) null else it } },
                )
            }
        }
        Hint("Tap a day to look closer", Modifier.padding(top = 14.dp))
    }
}

private const val OverallLimit = 5000.0
private const val FoodLimit = 2000.0
private const val CoffeeLimit = 800.0
private const val OtherSpent = 950.0
private const val DaysLeft = 12

/** The Budgets page: the overall budget over two of its categories. Tapping a category spends on it, and both bars move. */
@Composable
internal fun BudgetPicture(here: Boolean, currency: CurrencyOption) {
    val still = LocalReducedMotion.current
    val tap = rememberTap()
    var started by remember { mutableStateOf(still) }
    var food by remember { mutableStateOf(960.0) }
    var coffee by remember { mutableStateOf(330.0) }
    LaunchedEffect(here) { if (here) started = true }
    // Only the bars fill up as the page arrives; the amounts are there from the start, to be read at once.
    val spent = food + coffee + OtherSpent
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        OverallBudget(spent, started, currency)
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Once over its limit, the next tap starts it over.
            CategoryBudget("🍔", "Food", FoodColor, food, FoodLimit, started, currency, Modifier.weight(1f)) {
                tap(); food = if (food > FoodLimit) 960.0 else food + 320
            }
            CategoryBudget("☕", "Coffee", CoffeeColor, coffee, CoffeeLimit, started, currency, Modifier.weight(1f)) {
                tap(); coffee = if (coffee > CoffeeLimit) 330.0 else coffee + 165
            }
        }
        Hint("Tap Food or Coffee to spend", Modifier.padding(top = 14.dp))
    }
}

/** A budget's bar, filling with a spring. The arrow marks how much of the month has gone. */
@Composable
private fun Meter(spent: Double, limit: Double, started: Boolean, color: Color) {
    val still = LocalReducedMotion.current
    val over = spent > limit
    val part by animateFloatAsState(if (started) (spent / limit).toFloat().coerceAtMost(1f) else 0f, if (still) snap() else spring(0.9f, 600f), label = "part")
    val fill by animateColorAsState(if (over) BaryaTheme.colors.budgetRed else color, tween(140), label = "fill")
    DimeBudgetMeter(progressRatio = part, fillColor = fill, elapsedRatio = 0.6f)
}

@Composable
private fun OverallBudget(spent: Double, started: Boolean, currency: CurrencyOption) {
    val colors = BaryaTheme.colors
    val left = OverallLimit - spent
    fun money(amount: Double) = DimeAnalytics.formatCurrency(amount, currency)
    DimeInsightsCard(padding = PaddingValues(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Overall", style = appFont(17, FontWeight.SemiBold), color = colors.primaryText, modifier = Modifier.weight(1f))
            Text("$DaysLeft days left", style = appFont(15, FontWeight.Medium), color = colors.subtitleText)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RollingAmount(abs(left), currency, appFont(34, FontWeight.SemiBold), color = if (left < 0) colors.budgetRed else colors.primaryText)
            Text(if (left < 0) "over" else "left", style = appFont(17, FontWeight.Medium), color = colors.subtitleText, modifier = Modifier.padding(bottom = 4.dp))
        }
        Spacer(Modifier.height(12.dp))
        Meter(spent, OverallLimit, started, colors.darkBackground)
        Spacer(Modifier.height(12.dp))
        Text("${money(spent)} spent of ${money(OverallLimit)}", style = appFont(15, FontWeight.Medium), color = colors.subtitleText)
        Text("${money(DimeAnalytics.roundToCents(left.coerceAtLeast(0.0) / DaysLeft))} a day for $DaysLeft days", style = appFont(15, FontWeight.Medium), color = colors.subtitleText, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun CategoryBudget(emoji: String, name: String, color: Color, spent: Double, limit: Double, started: Boolean, currency: CurrencyOption, modifier: Modifier, onClick: () -> Unit) {
    val colors = BaryaTheme.colors
    val left = limit - spent
    DimeInsightsCard(modifier, onClick = onClick, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(emoji, style = appFont(17, FontWeight.Medium))
            Text(name, style = appFont(17, FontWeight.SemiBold), color = colors.primaryText, maxLines = 1)
        }
        Spacer(Modifier.height(12.dp))
        RollingAmount(abs(left), currency, appFont(28, FontWeight.SemiBold), color = if (left < 0) colors.budgetRed else colors.primaryText)
        Spacer(Modifier.height(2.dp))
        Text("${if (left < 0) "over" else "left of"} ${DimeAnalytics.formatCurrency(limit, currency)}", style = appFont(15, FontWeight.Medium), color = colors.subtitleText, maxLines = 1)
        Spacer(Modifier.height(12.dp))
        Meter(spent, limit, started, color)
    }
}
