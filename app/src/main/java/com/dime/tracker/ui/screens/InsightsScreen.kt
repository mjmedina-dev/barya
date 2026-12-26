// Insights laid out and behaving as Dime's (rafsoh/dimeApp, InsightsView), on Barya's data. GPL-3.0.
package com.dime.tracker.ui.screens

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.dime.tracker.ui.dime.glassTint
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.model.CurrencyOption
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Category
import com.dime.tracker.model.CategoryBreakdownItem
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.ui.components.DimeDualAmountText
import com.dime.tracker.ui.components.DimeInsightsCard
import com.dime.tracker.ui.dime.CategoryIcon
import com.dime.tracker.ui.dime.DimeSheet
import com.dime.tracker.ui.dime.SheetHeader
import com.dime.tracker.ui.dime.TransactionRow
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.dime.tabBarClearance
import com.dime.tracker.ui.theme.BaryaTheme
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val NARROW_DAY = DateTimeFormatter.ofPattern("EEEEE", Locale.US)
private val MONTH_SHORT = DateTimeFormatter.ofPattern("MMM", Locale.US)
private val DAY_MONTH_SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val MONTH_NARROW = DateTimeFormatter.ofPattern("MMMMM", Locale.US)
private val WEEKDAY_SHORT = DateTimeFormatter.ofPattern("EEE", Locale.US)
private val MONTH_YEAR = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private val WEEKDAY_DAY_MONTH = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)

/** Dime's Insights detail pages, opened from the dashboard's cards and bars. */
private sealed interface InsightsRoute {
    data object AllCategories : InsightsRoute
    data class CategoryDetail(val categoryId: Long) : InsightsRoute
    data object Largest : InsightsRoute
    data object Recurring : InsightsRoute
    data class Bar(val start: Long, val end: Long, val title: String) : InsightsRoute
}

/** Dime's Insights time frames: week, month, year and a custom range. */
private enum class Frame(val label: String) { WEEK("Week"), MONTH("Month"), YEAR("Year"), CUSTOM("Custom Range") }

private enum class BarUnit { DAY, WEEK, MONTH }

/** A repeating expense: the entry it repeats from, its next charge, and the newest entry of its series. */
private class RecurringExpense(val root: Transaction, val next: LocalDate, val newest: Transaction)

/** One bar: a day, a week or a month of the period. */
internal class ChartBucket(val start: LocalDate, val end: LocalDate, val label: String, val value: Double, val isCurrent: Boolean, val isFuture: Boolean)

private fun frameRange(frame: Frame, today: LocalDate, mondayFirst: Boolean, offset: Int): Pair<LocalDate, LocalDate> = when (frame) {
    Frame.WEEK -> {
        val s = today.with(TemporalAdjusters.previousOrSame(if (mondayFirst) DayOfWeek.MONDAY else DayOfWeek.SUNDAY)).plusWeeks(offset.toLong())
        s to s.plusDays(6)
    }
    Frame.MONTH -> YearMonth.from(today).plusMonths(offset.toLong()).let { it.atDay(1) to it.atEndOfMonth() }
    Frame.YEAR, Frame.CUSTOM -> (today.year + offset).let { LocalDate.of(it, 1, 1) to LocalDate.of(it, 12, 31) }
}

/** A week's and a month's bars are days, a year's months; a custom range's by its length. */
private fun barUnit(frame: Frame, days: Long) = when (frame) {
    Frame.WEEK -> BarUnit.DAY
    Frame.MONTH -> BarUnit.DAY
    Frame.YEAR -> BarUnit.MONTH
    Frame.CUSTOM -> if (days <= 31) BarUnit.DAY else if (days <= 26 * 7) BarUnit.WEEK else BarUnit.MONTH
}

private fun chartBuckets(frame: Frame, start: LocalDate, end: LocalDate, list: List<Transaction>, today: LocalDate): List<ChartBucket> {
    val unit = barUnit(frame, ChronoUnit.DAYS.between(start, end) + 1)
    val ranges = mutableListOf<Pair<LocalDate, LocalDate>>()
    var d = start
    while (!d.isAfter(end)) {
        val e = when (unit) {
            BarUnit.DAY -> d
            BarUnit.WEEK -> minOf(d.plusDays(6), end)
            BarUnit.MONTH -> minOf(YearMonth.from(d).atEndOfMonth(), end)
        }
        ranges += d to e
        d = e.plusDays(1)
    }
    val every = if (frame == Frame.CUSTOM) max(1, (ranges.size + 7) / 8) else 1
    val byDay = list.groupBy { it.dateEpochDay }.mapValues { (_, v) -> v.sumOf { it.amount } }
    return ranges.mapIndexed { i, (s, e) ->
        val label = when {
            frame == Frame.WEEK -> s.format(NARROW_DAY)
            frame == Frame.MONTH -> if (i % 7 == 0) s.dayOfMonth.toString() else ""
            frame == Frame.YEAR -> s.format(MONTH_NARROW)
            i % every != 0 -> ""
            unit == BarUnit.MONTH -> s.format(MONTH_SHORT)
            else -> s.dayOfMonth.toString()
        }
        var sum = 0.0
        for (x in s.toEpochDay()..e.toEpochDay()) sum += byDay[x] ?: 0.0
        ChartBucket(s, e, label, sum, !today.isBefore(s) && !today.isAfter(e), s.isAfter(today))
    }
}

/** A recurring charge's cost spread over a month. */
private fun monthly(t: Transaction) = when (t.repeatCycle) {
    RepeatCycle.DAILY -> t.amount * 365 / 12
    RepeatCycle.WEEKLY -> t.amount * 52 / 12
    RepeatCycle.TWICE_MONTHLY -> t.amount * 2
    RepeatCycle.MONTHLY -> t.amount
    RepeatCycle.YEARLY -> t.amount / 12
    RepeatCycle.NONE -> 0.0
}

@Composable
fun InsightsScreen(
    transactions: List<Transaction>,
    categoriesById: Map<Long, Category>,
    selectedPeriod: TimePeriod,
    onSelectPeriod: (TimePeriod) -> Unit,
    settings: AppSettings,
    onEditTransaction: (Transaction) -> Unit,
    today: LocalDate = LocalDate.now(),
    modifier: Modifier = Modifier
) {
    val colors = BaryaTheme.colors
    val currency = settings.currency
    val todayEpoch = today.toEpochDay()
    val clearance = tabBarClearance()
    val monday = settings.startWeekOnMonday
    fun money(v: Double) = DimeAnalytics.formatCurrency(v, currency)

    var frame by rememberSaveable {
        // The week, unless a longer period was picked.
        mutableStateOf(when (selectedPeriod) { TimePeriod.MONTH -> Frame.MONTH; TimePeriod.YEAR -> Frame.YEAR; else -> Frame.WEEK })
    }
    var offset by rememberSaveable(frame) { mutableIntStateOf(0) }
    var customStart by rememberSaveable { mutableStateOf<Long?>(null) }
    var customEnd by rememberSaveable { mutableStateOf<Long?>(null) }
    var route by remember { mutableStateOf<InsightsRoute?>(null) }
    var showCalendar by remember { mutableStateOf(false) }
    // Opened from "Custom Range", the calendar starts on picking a range.
    var pickRange by remember { mutableStateOf(false) }

    val custom = frame == Frame.CUSTOM && customStart != null && customEnd != null
    val (start, end) = if (custom) LocalDate.ofEpochDay(customStart!!) to LocalDate.ofEpochDay(customEnd!!) else frameRange(frame, today, monday, offset)
    val length = ChronoUnit.DAYS.between(start, end) + 1
    val isCurrent = !today.isBefore(start) && !today.isAfter(end)
    // Dime compares with the whole previous period.
    val (prevStart, prevEnd) = if (custom) start.minusDays(length) to start.minusDays(1) else frameRange(frame, today, monday, offset - 1)

    // Loans moving in and out ("Debts & Loans") and money held for others are not spending or income, as budgets treat them.
    val past = remember(transactions, todayEpoch, categoriesById) {
        transactions.filter { it.dateEpochDay <= todayEpoch && DimeAnalytics.isOwnEntry(it, categoriesById) }
    }
    val firstDay = remember(past) { past.minOfOrNull { it.dateEpochDay } }
    val current = remember(past, start, end) { past.filter { it.dateEpochDay in start.toEpochDay()..end.toEpochDay() } }
    val previous = remember(past, prevStart, prevEnd) { past.filter { it.dateEpochDay in prevStart.toEpochDay()..prevEnd.toEpochDay() } }
    fun total(list: List<Transaction>, type: TransactionType) = list.sumOf { if (it.type == type) it.amount else 0.0 }
    val spent = remember(current) { total(current, TransactionType.EXPENSE) }
    val income = remember(current) { total(current, TransactionType.INCOME) }
    val expenses = remember(current) { current.filter { it.type == TransactionType.EXPENSE } }
    val bars = remember(expenses, frame, start, end, todayEpoch) { chartBuckets(frame, start, end, expenses, today) }
    // Dime's averageSpan: days (months in a year) from the first thing logged to today.
    val last = minOf(end, today)
    val average = spent / if (frame == Frame.YEAR) {
        val first = current.minOfOrNull { it.localDate } ?: start
        max(1L, ChronoUnit.MONTHS.between(first.withDayOfMonth(1), last.withDayOfMonth(1)) + 1)
    } else {
        max(1L, ChronoUnit.DAYS.between(maxOf(start, firstDay?.let(LocalDate::ofEpochDay) ?: start), last) + 1)
    }
    val breakdown = remember(current, categoriesById) { DimeAnalytics.calculateCategoryBreakdown(current, categoriesById, TransactionType.EXPENSE) }
    val largest = remember(expenses) { expenses.sortedByDescending { it.amount } }
    // Dime's recurring: repeating expenses at their next charge, soonest first, in a current period only.
    val recurring = remember(transactions, todayEpoch, categoriesById) {
        val charges = transactions.filter { it.templateId != null }.groupBy { it.templateId }
        transactions.filter { it.repeatCycle != RepeatCycle.NONE && it.templateId == null && it.type == TransactionType.EXPENSE && DimeAnalytics.isOwnEntry(it, categoriesById) }
            .map { root ->
                // What a tap opens: the one it repeats from may be months old, and changing that would rewrite an old record.
                val newest = (charges[root.id].orEmpty() + root).maxWith(compareBy({ it.dateEpochDay }, { it.id }))
                RecurringExpense(root, DimeAnalytics.nextCharge(root, today), newest)
            }
            .sortedWith(compareBy<RecurringExpense> { it.next }.thenByDescending { it.root.amount })
    }
    val prevSpent = remember(previous) { total(previous, TransactionType.EXPENSE) }
    val forecast = remember(expenses, transactions, categoriesById, isCurrent, custom, start, end, todayEpoch) {
        if (!isCurrent || custom) null
        else DimeAnalytics.forecastSpending(
            expenses, transactions.filter { DimeAnalytics.isOwnEntry(it, categoriesById) },
            trackedFrom = maxOf(start, firstDay?.let(LocalDate::ofEpochDay) ?: start), today, end
        )
    }
    // A period that isn't over is compared by where it's heading; until that's known, not at all.
    val spentChange = (forecast ?: spent.takeIf { !today.isBefore(end) && it > 0.005 })?.let { now ->
        if (prevSpent > 0.005) ((now - prevSpent) / prevSpent * 100).roundToInt().takeIf { it != 0 } else null
    }
    val previousName = when {
        custom -> if (length == 1L) "the day before" else "the $length days before"
        isCurrent -> "last ${frame.label.lowercase()}"
        else -> "the ${frame.label.lowercase()} before"
    }

    val title = when {
        custom -> rangeTitle(start.toEpochDay(), end.toEpochDay(), today)
        else -> DimeAnalytics.formatPeriodStepperTitle(
            when (frame) { Frame.WEEK -> TimePeriod.WEEK; Frame.YEAR -> TimePeriod.YEAR; else -> TimePeriod.MONTH }, today, monday, offset
        )
    }
    val emptyText = if (isCurrent) "Nothing spent yet" else "No spending in this period"

    val chart: @Composable () -> Unit = {
        InsightsBarChart(
            bars = bars,
            average = average,
            emptyText = emptyText,
            currency = currency,
            onSelect = { b ->
                val heading = when {
                    b.start == b.end -> b.start.format(WEEKDAY_DAY_MONTH)
                    b.start.dayOfMonth == 1 && b.end == YearMonth.from(b.start).atEndOfMonth() -> b.start.format(MONTH_YEAR)
                    else -> rangeTitle(b.start.toEpochDay(), b.end.toEpochDay(), today)
                }
                route = InsightsRoute.Bar(b.start.toEpochDay(), b.end.toEpochDay(), heading)
            }
        )
    }

    com.dime.tracker.ui.dime.HeaderPage(modifier, header = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp).heightIn(min = 44.dp)
        ) {
            if (past.isEmpty()) Text("Insights", style = appFont(28, FontWeight.SemiBold), color = colors.primaryText, modifier = Modifier.weight(1f).semantics { heading() })
            else Box(Modifier.weight(1f)) {
                com.dime.tracker.ui.dime.TitleMenu(
                    "Insights", frame.label, frame, listOf(Frame.WEEK, Frame.MONTH, Frame.YEAR).map { it to it.label },
                    onSelect = { f ->
                        frame = f
                        offset = 0
                        onSelectPeriod(when (f) { Frame.WEEK -> TimePeriod.WEEK; Frame.YEAR -> TimePeriod.YEAR; else -> TimePeriod.MONTH })
                    }
                )
            }
            if (past.isNotEmpty()) com.dime.tracker.ui.dime.GlassIconButton(
                R.drawable.ic_sf_calendar, "Choose dates", { pickRange = true; showCalendar = true },
                tint = if (custom) colors.primaryText.copy(alpha = 0.3f) else colors.glassTint, iconSize = 20.dp
            )
        }
    }) {
        val headerInset = com.dime.tracker.ui.dime.LocalHeaderInset.current
        if (past.isEmpty()) {
            com.dime.tracker.ui.components.EmptyPage(R.drawable.ic_sf_chart_bar, "No insights yet")
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = headerInset, bottom = clearance)
                    .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            ) {
                // Dime's Spent card: the total, where it's heading and how that compares, then the chart.
                DimeInsightsCard(
                    padding = PaddingValues(16.dp),
                    // Swiping the card goes to the period before or after, as its arrows do.
                    modifier = Modifier.pointerInput(custom, frame) {
                        if (custom) return@pointerInput
                        var moved = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { moved = 0f },
                            onDragEnd = { if (moved > 60.dp.toPx()) offset -= 1 else if (moved < -60.dp.toPx()) offset += 1 }
                        ) { _, by -> moved += by }
                    }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            title,
                            style = appFont(17, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"),
                            color = colors.primaryText,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        // The arrows step through weeks, months and years, with or without entries in them; a custom range has no neighbours.
                        if (!custom) {
                            Chevron(R.drawable.ic_sf_chevron_left, "Previous", enabled = true) { offset -= 1 }
                            Chevron(R.drawable.ic_sf_chevron_right, "Next", enabled = true) { offset += 1 }
                        }
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Amount(spent, settings, 44)
                        Text("spent", style = appFont(17, FontWeight.Medium), color = colors.subtitleText, modifier = Modifier.padding(bottom = 7.dp))
                    }
                    if (forecast != null) Text(
                        "On track for ${money(forecast)}",
                        style = appFont(15, FontWeight.Medium), color = colors.subtitleText, maxLines = 1, modifier = Modifier.padding(top = 2.dp)
                    )
                    if (spentChange != null) ChangeLabel(spentChange, previousName, Modifier.padding(top = 2.dp))
                    Box(Modifier.padding(top = 16.dp)) { chart() }
                }

                // Dime's cash flow: six whole periods once tracking covers them, else finer slots ending now.
                if (settings.incomeTracking && !custom) {
                    val (usesPeriods, slots) = remember(frame, todayEpoch, monday, offset, firstDay, start, end, isCurrent) {
                        val tracked = firstDay?.let(LocalDate::ofEpochDay) ?: start
                        val periods = (5 downTo 0).map { back -> frameRange(frame, today, monday, offset - back) }
                        val whole = periods.count { it.second.isAfter(tracked) || it.second == tracked } >= 5
                        val list: List<Triple<LocalDate, LocalDate, String>> = if (whole) periods.map { (s, e) ->
                            Triple(s, e, when (frame) { Frame.WEEK -> s.format(DAY_MONTH_SHORT); Frame.MONTH -> s.plusDays(15).format(MONTH_SHORT); else -> s.year.toString() })
                        } else {
                            val reference = if (frame == Frame.WEEK || !isCurrent) end else today
                            when (frame) {
                                Frame.WEEK -> (6 downTo 0).map { reference.minusDays(it.toLong()).let { d -> Triple(d, d, d.format(WEEKDAY_SHORT)) } }
                                Frame.MONTH -> {
                                    val wk = reference.with(TemporalAdjusters.previousOrSame(if (monday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY))
                                    (5 downTo 0).map { wk.minusWeeks(it.toLong()).let { d -> Triple(d, d.plusDays(6), d.format(DAY_MONTH_SHORT)) } }
                                }
                                else -> (5 downTo 0).map { reference.withDayOfMonth(1).minusMonths(it.toLong()).let { d -> Triple(d, YearMonth.from(d).atEndOfMonth(), d.format(MONTH_SHORT)) } }
                            }
                        }
                        whole to list
                    }
                    val points = remember(past, slots, usesPeriods, start, end) {
                        slots.map { (s, e, label) ->
                            val inSlot = past.filter { it.dateEpochDay in s.toEpochDay()..e.toEpochDay() }
                            CashPoint(label, total(inSlot, TransactionType.INCOME), total(inSlot, TransactionType.EXPENSE), if (usesPeriods) s == start else !e.isBefore(start) && !s.isAfter(end))
                        }
                    }
                    if ((income > 0 || spent > 0) && points.any { it.income > 0 }) {
                        val net = income - spent
                        DimeInsightsCard(padding = PaddingValues(16.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CardTitle("Income"); SignedAmount("", income, settings)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CardTitle("Net"); SignedAmount(if (net < 0) "−" else "+", abs(net), settings)
                                }
                            }
                            CashFlowChart(points, Modifier.padding(top = 12.dp))
                        }
                    }
                }

                if (breakdown.isNotEmpty()) {
                    DimeInsightsCard(padding = PaddingValues(bottom = 12.dp), onClick = { route = InsightsRoute.AllCategories }) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)
                        ) {
                            CardTitle("Top Categories")
                            ShareBar(breakdown.map { it.percentage / 100.0 to Color(it.category.colorHex) })
                        }
                        breakdown.take(3).forEach { item ->
                            CategoryRow(item, settings) { route = InsightsRoute.CategoryDetail(item.category.id) }
                        }
                    }
                }

                if (largest.isNotEmpty()) {
                    DimeInsightsCard(padding = PaddingValues(bottom = 12.dp), onClick = { route = InsightsRoute.Largest }) {
                        CardTitle("Largest Expenses", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp))
                        largest.take(3).forEach { tx ->
                            InsightsTransactionRow(tx, categoriesById[tx.categoryId], settings, onEditTransaction, Modifier.padding(horizontal = 6.dp))
                        }
                    }
                }

                if (isCurrent && !custom && recurring.isNotEmpty()) {
                    val perMonth = recurring.sumOf { monthly(it.root) }
                    DimeInsightsCard(padding = PaddingValues(bottom = 12.dp), onClick = { route = InsightsRoute.Recurring }) {
                        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CardTitle("Recurring")
                                Spacer(Modifier.weight(1f))
                                Text("${money(perMonth * 12)}/year", style = appFont(15, FontWeight.Medium), color = colors.subtitleText, maxLines = 1)
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                Amount(perMonth, settings, 22)
                                Text("/month", style = appFont(17, FontWeight.Medium), color = colors.subtitleText, maxLines = 1, modifier = Modifier.padding(start = 2.dp, bottom = 2.dp))
                            }
                        }
                        recurring.take(3).forEach { item ->
                            InsightsTransactionRow(item.root, categoriesById[item.root.categoryId], settings, { onEditTransaction(item.newest) }, Modifier.padding(horizontal = 6.dp), subtitle = dueText(item.next, today))
                        }
                    }
                }
            }
        }
    }

    if (showCalendar) {
        InsightsCalendarSheet(
            initialStart = customStart,
            initialEnd = customEnd,
            today = today,
            startWeekOnMonday = monday,
            range = pickRange,
            onDismiss = { showCalendar = false },
            onPick = { s, e ->
                customStart = s
                customEnd = e
                frame = Frame.CUSTOM
                showCalendar = false
            }
        )
    }

    route?.let { open ->
        DimeSheet(onDismiss = { route = null }) { dismiss ->
            Column(Modifier.padding(top = 20.dp, bottom = 12.dp)) {
                val back = open is InsightsRoute.CategoryDetail
                androidx.activity.compose.BackHandler(enabled = back) { route = InsightsRoute.AllCategories }
                val heading = when (open) {
                    InsightsRoute.AllCategories -> "Categories"
                    is InsightsRoute.CategoryDetail -> categoriesById[open.categoryId]?.name ?: "Category"
                    InsightsRoute.Largest -> "Largest Expenses"
                    InsightsRoute.Recurring -> "Recurring"
                    is InsightsRoute.Bar -> open.title
                }
                SheetHeader(heading, onClose = { if (back) route = InsightsRoute.AllCategories else dismiss() }, back = back, modifier = Modifier.padding(horizontal = 20.dp))
                // The entries of a category's or a bar's page, newest first.
                val entries = remember(open, expenses, past) {
                    when (open) {
                        is InsightsRoute.CategoryDetail -> expenses.filter { it.categoryId == open.categoryId }.sortedByDescending { it.dateEpochDay }
                        is InsightsRoute.Bar -> past.filter { it.type == TransactionType.EXPENSE && it.dateEpochDay in open.start..open.end }.sortedByDescending { it.dateEpochDay }
                        else -> emptyList<Transaction>()
                    }
                }
                // Lazy: a year holds hundreds of entries, too many to build while the sheet slides up.
                LazyColumn(
                    modifier = Modifier.padding(top = 12.dp).heightIn(max = 560.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    when (open) {
                        InsightsRoute.AllCategories -> items(breakdown, key = { it.category.id }, contentType = { "category_row" }) { item ->
                            CategoryRow(item, settings) { route = InsightsRoute.CategoryDetail(item.category.id) }
                        }
                        InsightsRoute.Largest -> items(largest, key = { it.id }, contentType = { "tx_row" }) { InsightsTransactionRow(it, categoriesById[it.categoryId], settings, onEditTransaction) }
                        InsightsRoute.Recurring -> {
                            item(key = "recurring_total", contentType = "total") { Box(Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) { Amount(recurring.sumOf { monthly(it.root) }, settings, 34) } }
                            items(recurring, key = { it.root.id }, contentType = { "tx_row" }) { item ->
                                InsightsTransactionRow(item.root, categoriesById[item.root.categoryId], settings, { onEditTransaction(item.newest) }, subtitle = "${dueText(item.next, today)} · ${item.root.repeatCycle.shortLabel}")
                            }
                        }
                        is InsightsRoute.CategoryDetail, is InsightsRoute.Bar -> {
                            item(key = "detail_total", contentType = "total") {
                                Column(Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                                    val sum = entries.sumOf { it.amount }
                                    Amount(sum, settings, 34)
                                    if (open is InsightsRoute.CategoryDetail) {
                                        // A period that isn't over is compared with the one before up to the same day.
                                        val soFar = !custom && isCurrent && today.isBefore(end)
                                        val until = if (soFar) prevStart.plusDays(ChronoUnit.DAYS.between(start, today)) else prevEnd
                                        val was = total(previous.filter { it.categoryId == open.categoryId && !it.localDate.isAfter(until) }, TransactionType.EXPENSE)
                                        val more = DimeAnalytics.roundToCents(sum - was)
                                        if (was > 0.005 && more != 0.0) ChangeLabel(money(abs(more)), more > 0, if (soFar) "this time $previousName" else previousName, Modifier.padding(top = 2.dp))
                                    }
                                }
                            }
                            items(entries, key = { it.id }, contentType = { "tx_row" }) { InsightsTransactionRow(it, categoriesById[it.categoryId], settings, onEditTransaction) }
                        }
                    }
                }
            }
        }
    }
}

/** Dime's InsightsBarChart: tracks with bars that spring up, a dashed average line, and each bar's label below. */
@Composable
internal fun InsightsBarChart(
    bars: List<ChartBucket>,
    average: Double,
    emptyText: String,
    currency: CurrencyOption,
    /** The first launch's picture: there and gone in a moment, so its bars are up at once. */
    onSelect: (ChartBucket) -> Unit
) {
    val colors = BaryaTheme.colors
    val n = max(1, bars.size)
    val spacing = if (n > 20) 3.dp else if (n > 8) 5.dp else if (n > 5) 8.dp else 10.dp
    val radius = if (n > 20) 3f else if (n > 8) 7f else if (n > 5) 12f else 14f
    val maxV = max(bars.maxOfOrNull { it.value } ?: 0.0, average).let { if (it > 0) it * 1.12 else 1.0 }
    val withData = bars.count { it.value > 0 }
    val elapsed = bars.count { !it.isFuture }
    val showsAverage = average > 0 && withData > 1 && withData >= elapsed * 0.25
    val trackAlpha = if (n > 20) 0.055f else 0.07f
    val height = 150f

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(height.dp)) {
            if (showsAverage) {
                Canvas(Modifier.matchParentSize()) {
                    val y = size.height - size.height * (average / maxV).toFloat()
                    drawLine(
                        colors.subtitleText, Offset(0f, y), Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                    )
                }
            }
            // The bars are drawn, not laid out, so springing up redraws them without rebuilding the chart every frame.
            val highlightsCurrent = bars.any { it.isCurrent }
            Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                bars.forEachIndexed { i, b ->
                    key(i) {
                        val target = if (b.value > 0) max(8f, height * (b.value / maxV).toFloat()) else 0f
                        val grow = remember { Animatable(0f) }
                        LaunchedEffect(target) {
                            delay(i * 18L)
                            grow.animateTo(target, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow))
                        }
                        val track = colors.primaryText.copy(alpha = if (b.isFuture) trackAlpha / 2 else trackAlpha)
                        val fill = colors.primaryText.copy(alpha = if (highlightsCurrent && !b.isCurrent) 0.55f else 1f)
                        val under = colors.settings
                        Box(
                            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(radius.dp))
                                .clickable(role = Role.Button) { onSelect(b) }
                                .semantics { contentDescription = "${b.start.format(DAY_MONTH)}, ${DimeAnalytics.formatCurrency(b.value, currency)}" }
                                .drawBehind {
                                    drawRect(track)
                                    val h = min(grow.value.dp.toPx(), size.height)
                                    if (h > 0.5f) {
                                        val corner = androidx.compose.ui.geometry.CornerRadius(min(radius.dp.toPx(), h / 2))
                                        val top = Offset(0f, size.height - h)
                                        val bar = androidx.compose.ui.geometry.Size(size.width, h)
                                        drawRoundRect(under, top, bar, corner)
                                        drawRoundRect(fill, top, bar, corner)
                                    }
                                }
                        )
                    }
                }
            }
            if (showsAverage) {
                val avgY = height - height * (average / maxV).toFloat()
                val labelY = if (avgY - 25f >= 0f) avgY - 25f else min(avgY + 3f, height - 22f)
                Text(
                    "avg ${DimeAnalytics.formatCurrency(average, currency)}",
                    style = appFont(13, FontWeight.Medium),
                    color = colors.subtitleText,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(y = labelY.dp)
                        .background(colors.settings.copy(alpha = 0.9f), CircleShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            if (withData == 0) {
                Text(emptyText, style = appFont(15, FontWeight.Medium), color = colors.subtitleText, modifier = Modifier.align(Alignment.Center))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
            bars.forEach { b ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    b.label,
                    style = appFont(13, if (b.isCurrent) FontWeight.SemiBold else FontWeight.Medium).copy(textAlign = TextAlign.Center),
                    color = if (b.isCurrent) colors.primaryText else colors.subtitleText,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.wrapContentWidth(unbounded = true)
                )
                }
            }
        }
    }
}

@Composable
private fun CardTitle(title: String, modifier: Modifier = Modifier) = Text(
    title,
    style = appFont(15, FontWeight.SemiBold),
    color = BaryaTheme.colors.subtitleText,
    maxLines = 1,
    modifier = modifier.semantics { heading() }
)

@Composable
private fun Amount(amount: Double, settings: AppSettings, size: Int, signed: Boolean = false) {
    DimeDualAmountText(
        parts = DimeAnalytics.splitCurrency(
            amount = if (signed) amount else abs(amount),
            currency = settings.currency,
            signed = signed
        ),
        style = appFont(size, FontWeight.SemiBold)
    )
}

/** Dime's `InsightsChangeLabel`: an arrow and a percentage, red for more spending, green for less. */
@Composable
internal fun ChangeLabel(percent: Int, previous: String, modifier: Modifier = Modifier) = ChangeLabel("${abs(percent)}%", percent > 0, previous, modifier)

/** The same for a [change] already written out: a percentage, or an amount. */
@Composable
private fun ChangeLabel(change: String, more: Boolean, previous: String, modifier: Modifier = Modifier) {
    val tint = if (more) BaryaTheme.colors.alertRed else BaryaTheme.colors.incomeGreen
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Icon(
            painterResource(R.drawable.ic_sf_arrow_up),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(11.dp, 13.dp).rotate(if (more) 0f else 180f)
        )
        Text(" $change ${if (more) "more" else "less"} than $previous", style = appFont(15, FontWeight.Medium), color = tint, maxLines = 2)
    }
}

@Composable
private fun ShareBar(segments: List<Pair<Double, Color>>) {
    val shown = segments.filter { it.first >= 0.01 }
    val shownTotal = shown.sumOf { it.first }.coerceAtLeast(0.0001)
    Canvas(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
        val spacing = 2.dp.toPx()
        val available = size.width - spacing * (shown.size - 1).coerceAtLeast(0)
        var x = 0f
        shown.forEach { (share, colour) ->
            val width = max(6.dp.toPx(), available * (share / shownTotal).toFloat())
            drawRect(colour, Offset(x, 0f), Size(width, size.height))
            x += width + spacing
        }
    }
}

@Composable
private fun CategoryRow(item: CategoryBreakdownItem, settings: AppSettings, onClick: () -> Unit) {
    val colors = BaryaTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .defaultMinSize(minHeight = 52.dp)
    ) {
        CategoryIcon(item.category, income = item.category.type == TransactionType.INCOME)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            Text(item.category.name, style = appFont(17, FontWeight.Medium), color = colors.primaryText, maxLines = 1)
            Text("${item.percentage.roundToInt()}% of spending", style = appFont(15), color = colors.subtitleText, maxLines = 1)
        }
        Text(
            DimeAnalytics.formatCurrency(item.totalAmount, settings.currency),
            style = appFont(17, FontWeight.SemiBold),
            color = colors.primaryText,
            maxLines = 1
        )
    }
}

@Composable
private fun InsightsTransactionRow(
    tx: Transaction,
    category: Category?,
    settings: AppSettings,
    onEdit: (Transaction) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = LocalDate.ofEpochDay(tx.dateEpochDay).format(DAY_MONTH)
) {
    val income = tx.type == TransactionType.INCOME
    TransactionRow(
        title = tx.note.ifBlank { category?.name ?: "Other" },
        subtitle = subtitle,
        amount = DimeAnalytics.formatCurrency(if (income) tx.amount else -tx.amount, settings.currency, signed = income),
        amountColor = if (income) BaryaTheme.colors.incomeGreen else BaryaTheme.colors.primaryText,
        icon = { CategoryIcon(category, income) },
        onClick = { onEdit(tx) },
        repeating = tx.repeatCycle != RepeatCycle.NONE || tx.templateId != null,
        modifier = modifier
    )
}

@Composable
internal fun Chevron(icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(colorsTint())
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.3f)
            .semantics { contentDescription = description }
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = BaryaTheme.colors.primaryText, modifier = Modifier.size(8.dp, 14.dp))
    }
}

private val DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

internal fun rangeTitle(start: Long, end: Long, today: LocalDate): String {
    val s = LocalDate.ofEpochDay(start)
    val e = LocalDate.ofEpochDay(end)
    val fmt = if (s.year == today.year && e.year == today.year) DAY_MONTH else DAY_MONTH_YEAR
    return when {
        start == end && start == today.toEpochDay() -> "Today"
        start == end -> s.format(fmt)
        else -> "${s.format(fmt)} – ${e.format(fmt)}"
    }
}

private enum class CalendarMode { DAY, RANGE }

/** The calendar behind the date bar and the Log's date filter: one day, or a run of days. */
@Composable
internal fun InsightsCalendarSheet(initialStart: Long?, initialEnd: Long?, today: LocalDate, startWeekOnMonday: Boolean, range: Boolean, onDismiss: () -> Unit, onPick: (Long, Long) -> Unit) {
    var mode by rememberSaveable { mutableStateOf(if (range || initialStart != null && initialStart != initialEnd) CalendarMode.RANGE else CalendarMode.DAY) }
    var start by rememberSaveable { androidx.compose.runtime.mutableLongStateOf(initialStart ?: today.toEpochDay()) }
    // Null while a range waits for its second day.
    var end by rememberSaveable { mutableStateOf(initialEnd ?: today.toEpochDay().takeIf { initialStart == null }) }
    DimeSheet(onDismiss = onDismiss) { dismiss ->
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetHeader("Choose dates", onClose = dismiss)
            // On a phone on its side the month scrolls, and Show stays in view.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            com.dime.tracker.ui.dime.GlassSegmentedPicker(
                mode,
                listOf(CalendarMode.DAY to "Single Day", CalendarMode.RANGE to "Date Range"),
                { mode = it; if (it == CalendarMode.DAY) end = start },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            com.dime.tracker.ui.dime.DimeCalendar(
                start = LocalDate.ofEpochDay(start),
                end = end?.let(LocalDate::ofEpochDay),
                maxDate = today,
                startWeekOnMonday = startWeekOnMonday,
                onPick = { picked ->
                    val day = picked.toEpochDay()
                    if (mode == CalendarMode.DAY) { start = day; end = day }
                    // The first tap starts a new range; the second, on a later day, ends it.
                    else if (end != null || day < start) { start = day; end = null }
                    else end = day
                }
            )
            }
            com.dime.tracker.ui.dime.DimeTextButton(onClick = { onPick(start, end ?: start) }, primary = true) { Text("Show") }
        }
    }
}

private class CashPoint(val label: String, val income: Double, val spent: Double, val focus: Boolean)

@Composable
private fun SignedAmount(sign: String, amount: Double, settings: AppSettings) {
    val colors = BaryaTheme.colors
    val text = DimeAnalytics.formatCurrency(amount, settings.currency)
    val symbol = settings.currency.symbol
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(color = colors.subtitleText)) { append(sign + symbol) }
            append(text.removePrefix(symbol))
        },
        style = appFont(20, FontWeight.SemiBold), color = colors.primaryText, maxLines = 1
    )
}

/** Dime's `InsightsCashFlowChart`. */
@Composable
private fun CashFlowChart(points: List<CashPoint>, modifier: Modifier = Modifier) {
    val colors = BaryaTheme.colors
    val maxValue = points.maxOfOrNull { max(it.income, it.spent) }?.takeIf { it > 0 }?.times(1.1) ?: 1.0
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(64.dp)) {
            val slot = size.width / points.size
            val w = 12.dp.toPx(); val gap = 3.dp.toPx(); val r = 4.dp.toPx(); val minH = 4.dp.toPx()
            points.forEachIndexed { i, p ->
                val inc = p.income; val out = p.spent
                if (inc <= 0 && out <= 0) return@forEachIndexed
                val focus = if (p.focus) 1f else 0.45f
                val centre = slot * (i + 0.5f)
                listOf(inc to colors.incomeGreen, out to colors.primaryText).forEachIndexed { side, (v, c) ->
                    val h = if (v > 0) max(minH, size.height * (v / maxValue).toFloat()) else minH
                    val a = (if (v > 0) 1f else 0.3f) * focus
                    val x = if (side == 0) centre - gap / 2 - w else centre + gap / 2
                    drawRoundRect(c.copy(alpha = c.alpha * a), Offset(x, size.height - h), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(r, r))
                }
            }
        }
        Row {
            points.forEachIndexed { i, p ->
                Text(
                    p.label,
                    style = appFont(13, if (i == points.lastIndex) FontWeight.SemiBold else FontWeight.Medium).copy(textAlign = TextAlign.Center),
                    color = if (i == points.lastIndex) colors.primaryText else colors.subtitleText,
                    maxLines = 1, softWrap = false, modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/** Dime's due label: "Today", "Tomorrow", "In 5 days", or "14 Jan" further out. */
private fun dueText(next: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, next)
    return when {
        days > 30 -> next.format(DAY_MONTH)
        days <= 0 -> "Today"
        days == 1L -> "Tomorrow"
        else -> "In $days days"
    }
}

@Composable
private fun colorsTint() = BaryaTheme.colors.glassTint
