package com.dime.tracker.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Category
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.DimeColorPalette
import com.dime.tracker.model.LogSummaryMode
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.ui.components.CategoryEmojiTile
import com.dime.tracker.ui.components.DimeChoicePill
import com.dime.tracker.ui.components.DimeDualAmountText
import com.dime.tracker.ui.components.DimeEmptyState
import com.dime.tracker.ui.components.DimeGlassCircleButton
import com.dime.tracker.ui.components.DimeSparklineGraph
import com.dime.tracker.ui.theme.BaryaTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LOG_DAY_FMT = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)
private val LOG_YEAR_DAY_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private val LOG_FUTURE_SUBTITLE_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.US)

@Immutable
private data class DaySectionModel(
    val epochDay: Long,
    val dateText: String,
    val totalText: String,
    val isFuture: Boolean,
    val items: List<Transaction>
)

private enum class LogFilterMode(val label: String, val tagLabel: String) {
    ALL("All Logs", ""),
    CATEGORY("By Category", "by category"),
    DATE("By Date", "by date"),
    TYPE("By Type", "by type"),
    RECURRING("Recurring", "recurring"),
    UPCOMING("Upcoming", "upcoming")
}

@Composable
fun LogScreen(
    transactions: List<Transaction>,
    transactionsById: Map<Long, Transaction>,
    categories: List<Category>,
    categoriesById: Map<Long, Category>,
    selectedPeriod: TimePeriod,
    onSelectPeriod: (TimePeriod) -> Unit,
    settings: AppSettings,
    onSelectSummaryMode: (LogSummaryMode) -> Unit,
    onAddClick: () -> Unit,
    onEditTransaction: (Transaction) -> Unit,
    today: LocalDate = LocalDate.now(),
    modifier: Modifier = Modifier
) {
    var searchMode by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterMode by rememberSaveable { mutableStateOf(LogFilterMode.ALL) }
    var selectedCategoryFilterId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedDateFilter by rememberSaveable { mutableStateOf(TimePeriod.MONTH) }
    var selectedTypeFilter by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }

    var showFilterMenu by remember { mutableStateOf(false) }
    var showTimeMenu by remember { mutableStateOf(false) }
    var showSummaryModeMenu by remember { mutableStateOf(false) }

    val currency = settings.currency
    val todayEpoch = today.toEpochDay()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(settings.incomeTracking) {
        if (!settings.incomeTracking && filterMode == LogFilterMode.TYPE) {
            filterMode = LogFilterMode.ALL
        }
    }

    val effectiveMode = if (!settings.incomeTracking) {
        LogSummaryMode.TOTAL_SPENT
    } else {
        settings.logSummaryMode
    }

    val periodTransactions = remember(transactions, selectedPeriod, settings.startWeekOnMonday, todayEpoch) {
        DimeAnalytics.filterByPeriod(
            transactions = transactions.filter { it.dateEpochDay <= todayEpoch },
            period = selectedPeriod,
            referenceDate = today,
            startWeekOnMonday = settings.startWeekOnMonday
        )
    }

    val totalExpense = remember(periodTransactions) {
        periodTransactions.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
    }
    val totalIncome = remember(periodTransactions) {
        periodTransactions.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
    }
    val netTotal = totalIncome - totalExpense

    val upcomingPreviews = remember(transactions, today) {
        DimeAnalytics.buildUpcomingPreviewList(transactions, today)
    }

    val visibleTransactions = remember(
        transactions,
        upcomingPreviews,
        searchMode,
        searchQuery,
        filterMode,
        selectedCategoryFilterId,
        selectedDateFilter,
        selectedTypeFilter,
        categoriesById,
        today,
        todayEpoch,
        settings.startWeekOnMonday
    ) {
        if (filterMode == LogFilterMode.UPCOMING && !searchMode) {
            return@remember upcomingPreviews
        }

        val base = if (!searchMode && filterMode == LogFilterMode.DATE) {
            DimeAnalytics.filterByPeriod(
                transactions = transactions.filter { it.dateEpochDay <= todayEpoch },
                period = selectedDateFilter,
                referenceDate = today,
                startWeekOnMonday = settings.startWeekOnMonday
            )
        } else {
            transactions.filter { it.dateEpochDay <= todayEpoch }
        }

        base.filter { tx ->
            if (searchMode) {
                if (searchQuery.isBlank()) return@filter false
                val catName = categoriesById[tx.categoryId]?.name.orEmpty()
                val amtStr = "%.2f".format(Locale.US, tx.amount)
                tx.note.contains(searchQuery, ignoreCase = true) ||
                    catName.contains(searchQuery, ignoreCase = true) ||
                    amtStr.contains(searchQuery) ||
                    tx.localDate.toString().contains(searchQuery)
            } else {
                when (filterMode) {
                    LogFilterMode.ALL, LogFilterMode.DATE -> true
                    LogFilterMode.CATEGORY -> selectedCategoryFilterId == null || tx.categoryId == selectedCategoryFilterId
                    LogFilterMode.TYPE -> tx.type == selectedTypeFilter
                    LogFilterMode.RECURRING -> tx.repeatCycle != RepeatCycle.NONE || tx.templateId != null
                    LogFilterMode.UPCOMING -> true
                }
            }
        }
    }

    val groupedByDay = remember(visibleTransactions, filterMode, searchMode) {
        val comparator = if (!searchMode && filterMode == LogFilterMode.UPCOMING) {
            compareBy<Long> { it }
        } else {
            compareByDescending<Long> { it }
        }
        visibleTransactions.groupBy { it.dateEpochDay }.toSortedMap(comparator)
    }

    val daySections = remember(groupedByDay, todayEpoch, today.year, currency, settings.showCents) {
        groupedByDay.map { (epochDay, dayList) ->
            val date = LocalDate.ofEpochDay(epochDay)
            val dateText = when (epochDay) {
                todayEpoch -> "TODAY"
                todayEpoch - 1L -> "YESTERDAY"
                todayEpoch + 1L -> "TOMORROW"
                else -> if (date.year == today.year) {
                    date.format(LOG_DAY_FMT).uppercase(Locale.US)
                } else {
                    date.format(LOG_YEAR_DAY_FMT).uppercase(Locale.US)
                }
            }
            val daySignedNet = dayList.sumOf {
                if (it.type == TransactionType.INCOME) it.amount else -it.amount
            }
            val dayTotalStr = DimeAnalytics.formatCurrency(
                amount = daySignedNet,
                currency = currency,
                showCents = settings.showCents,
                signed = daySignedNet >= 0.0
            )
            DaySectionModel(
                epochDay = epochDay,
                dateText = dateText,
                totalText = dayTotalStr,
                isFuture = epochDay > todayEpoch,
                items = dayList
            )
        }
    }

    val upcomingTotalStr = remember(upcomingPreviews, currency, settings.showCents) {
        if (upcomingPreviews.isEmpty()) ""
        else {
            val upcomingNet = upcomingPreviews.sumOf {
                if (it.type == TransactionType.INCOME) it.amount else -it.amount
            }
            DimeAnalytics.formatCurrency(
                amount = upcomingNet,
                currency = currency,
                showCents = settings.showCents,
                signed = upcomingNet >= 0.0
            )
        }
    }

    val sparklinePoints = remember(periodTransactions, effectiveMode) {
        DimeAnalytics.calculateSparklinePoints(periodTransactions, effectiveMode)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BaryaTheme.colors.primaryBackground)
    ) {
        // 1:1 Dime Top Header Row (`searchCapsule` left, active filter tag center, `Filter`/`Close` button right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (searchMode) {
                Surface(
                    shape = CircleShape,
                    color = BaryaTheme.colors.secondaryBackground,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            tint = BaryaTheme.colors.primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.search_placeholder),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = BaryaTheme.colors.subtitleText
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = BaryaTheme.colors.primaryText
                                ),
                                cursorBrush = SolidColor(BaryaTheme.colors.primaryText),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable { searchQuery = "" },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = "Clear search",
                                    tint = BaryaTheme.colors.subtitleText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                DimeGlassCircleButton(
                    iconRes = R.drawable.ic_search,
                    contentDescription = "Search",
                    onClick = { searchMode = true }
                )

                Spacer(modifier = Modifier.weight(1f))

                if (filterMode != LogFilterMode.ALL) {
                    Surface(
                        shape = CircleShape,
                        color = BaryaTheme.colors.secondaryBackground,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                filterMode = LogFilterMode.ALL
                                selectedCategoryFilterId = null
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = filterMode.tagLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = BaryaTheme.colors.primaryText
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Remove filter",
                                tint = BaryaTheme.colors.subtitleText,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))
            }

            Box {
                val filterActive = !searchMode && filterMode != LogFilterMode.ALL
                DimeGlassCircleButton(
                    iconRes = if (searchMode) R.drawable.ic_close else R.drawable.ic_filter,
                    contentDescription = if (searchMode) "Close search" else "Filter logs",
                    containerColor = if (filterActive) {
                        BaryaTheme.colors.primaryText.copy(alpha = 0.14f)
                    } else {
                        BaryaTheme.colors.secondaryBackground
                    },
                    onClick = {
                        if (searchMode) {
                            searchMode = false
                            searchQuery = ""
                        } else {
                            showFilterMenu = true
                        }
                    }
                )

                DropdownMenu(
                    expanded = showFilterMenu,
                    onDismissRequest = { showFilterMenu = false }
                ) {
                    LogFilterMode.entries.forEach { mode ->
                        if (mode == LogFilterMode.TYPE && !settings.incomeTracking) return@forEach
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = mode.label,
                                    fontWeight = if (filterMode == mode) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                filterMode = mode
                                if (mode == LogFilterMode.CATEGORY && selectedCategoryFilterId == null) {
                                    selectedCategoryFilterId = categories.firstOrNull()?.id
                                }
                                showFilterMenu = false
                            }
                        )
                    }
                }
            }
        }

        // Supplemental filter strip when filtering by Category, Date, or Type
        AnimatedVisibility(
            visible = !searchMode && filterMode in setOf(
                LogFilterMode.CATEGORY,
                LogFilterMode.DATE,
                LogFilterMode.TYPE
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (filterMode) {
                    LogFilterMode.CATEGORY -> {
                        categories.forEach { cat ->
                            val active = selectedCategoryFilterId == cat.id
                            val catColor = Color(cat.colorHex)
                            Surface(
                                shape = CircleShape,
                                color = if (active) catColor.copy(alpha = 0.24f) else BaryaTheme.colors.secondaryBackground,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { selectedCategoryFilterId = cat.id }
                            ) {
                                Text(
                                    text = "${cat.emoji} ${cat.name}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) catColor else BaryaTheme.colors.primaryText,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    LogFilterMode.DATE -> {
                        listOf(TimePeriod.TODAY, TimePeriod.WEEK, TimePeriod.MONTH, TimePeriod.YEAR).forEach { p ->
                            DimeChoicePill(
                                label = p.label,
                                isSelected = selectedDateFilter == p,
                                onClick = { selectedDateFilter = p }
                            )
                        }
                    }

                    LogFilterMode.TYPE -> {
                        TransactionType.entries.forEach { t ->
                            DimeChoicePill(
                                label = t.label,
                                isSelected = selectedTypeFilter == t,
                                onClick = { selectedTypeFilter = t }
                            )
                        }
                    }

                    else -> Unit
                }
            }
        }

        if (transactions.isEmpty() && !searchMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = navBottom + 72.dp),
                contentAlignment = Alignment.Center
            ) {
                DimeEmptyState(
                    iconRes = R.drawable.ic_tray,
                    title = stringResource(R.string.log_empty_title)
                )
            }
            return
        }

        if (searchMode && searchQuery.isBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = navBottom + 72.dp),
                contentAlignment = Alignment.Center
            ) {
                DimeEmptyState(
                    iconRes = R.drawable.ic_search,
                    title = stringResource(R.string.search_empty_title)
                )
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 4.dp,
                bottom = navBottom + 96.dp
            )
        ) {
            // 1:1 Dime Centered `LogInsightsView` Hero Header (`LogView.swift` lines 712–835)
            if (!searchMode && filterMode == LogFilterMode.ALL) {
                item(key = "hero_summary", contentType = "hero") {
                    val heroAmount = when (effectiveMode) {
                        LogSummaryMode.TOTAL_SPENT -> totalExpense
                        LogSummaryMode.TOTAL_INCOME -> totalIncome
                        LogSummaryMode.NET_TOTAL -> netTotal
                    }
                    val heroParts = DimeAnalytics.splitCurrency(
                        amount = heroAmount,
                        currency = currency,
                        showCents = settings.showCents,
                        signed = effectiveMode == LogSummaryMode.NET_TOTAL,
                        smartOmitZeroCents = true
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp, bottom = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box {
                                Text(
                                    text = effectiveMode.heading,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = BaryaTheme.colors.subtitleText,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            if (settings.incomeTracking) {
                                                showSummaryModeMenu = true
                                            }
                                        }
                                        .padding(vertical = 4.dp, horizontal = 4.dp)
                                )
                                DropdownMenu(
                                    expanded = showSummaryModeMenu,
                                    onDismissRequest = { showSummaryModeMenu = false }
                                ) {
                                    LogSummaryMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = mode.menuLabel,
                                                    fontWeight = if (mode == effectiveMode) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                onSelectSummaryMode(mode)
                                                showSummaryModeMenu = false
                                            }
                                        )
                                    }
                                }
                            }

                            Box {
                                Surface(
                                    shape = CircleShape,
                                    color = BaryaTheme.colors.secondaryBackground,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { showTimeMenu = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = selectedPeriod.dimeSubtitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = BaryaTheme.colors.primaryText
                                        )
                                        Icon(
                                            painter = painterResource(R.drawable.ic_chevron_up_down),
                                            contentDescription = "Change timeframe",
                                            tint = BaryaTheme.colors.subtitleText,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showTimeMenu,
                                    onDismissRequest = { showTimeMenu = false }
                                ) {
                                    TimePeriod.entries.forEach { period ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = period.dimeSubtitle,
                                                    fontWeight = if (period == selectedPeriod) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                onSelectPeriod(period)
                                                showTimeMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        DimeDualAmountText(
                            parts = heroParts,
                            style = MaterialTheme.typography.displayLarge,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.medium)
                                .clickable {
                                    if (settings.incomeTracking) {
                                        val next = when (effectiveMode) {
                                            LogSummaryMode.TOTAL_SPENT -> LogSummaryMode.NET_TOTAL
                                            LogSummaryMode.NET_TOTAL -> LogSummaryMode.TOTAL_INCOME
                                            LogSummaryMode.TOTAL_INCOME -> LogSummaryMode.TOTAL_SPENT
                                        }
                                        onSelectSummaryMode(next)
                                    }
                                }
                                .padding(horizontal = 8.dp)
                        )

                        if (effectiveMode == LogSummaryMode.NET_TOTAL && (totalIncome > 0.0 || totalExpense > 0.0)) {
                            Spacer(modifier = Modifier.height(8.dp))
                            val outlineColor = BaryaTheme.colors.outline
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = DimeAnalytics.formatCurrency(totalIncome, currency, settings.showCents, signed = true),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = BaryaTheme.colors.incomeGreen
                                )
                                Canvas(modifier = Modifier.size(width = 2.dp, height = 15.dp)) {
                                    drawLine(
                                        color = outlineColor,
                                        start = Offset(size.width / 2f, 0f),
                                        end = Offset(size.width / 2f, size.height),
                                        strokeWidth = 1.7.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f), 0f)
                                    )
                                }
                                Text(
                                    text = DimeAnalytics.formatCurrency(-totalExpense, currency, settings.showCents),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = BaryaTheme.colors.alertRed
                                )
                            }
                        }

                        if (settings.showLogLineGraph && sparklinePoints.size >= 2) {
                            Spacer(modifier = Modifier.height(16.dp))
                            val sparkPositive = when (effectiveMode) {
                                LogSummaryMode.TOTAL_INCOME -> true
                                LogSummaryMode.TOTAL_SPENT -> false
                                LogSummaryMode.NET_TOTAL -> sparklinePoints.last() >= sparklinePoints.first()
                            }
                            DimeSparklineGraph(
                                points = sparklinePoints,
                                isPositive = sparkPositive,
                                modifier = Modifier.padding(horizontal = 44.dp)
                            )
                        }
                    }
                }
            }

            // Flattened Upcoming Logs items for 120Hz row-level recycling (`FutureListView` in `LogView.swift`)
            if (!searchMode && filterMode == LogFilterMode.ALL && settings.showUpcomingLogs && upcomingPreviews.isNotEmpty()) {
                item(key = "upcoming_hdr", contentType = "day_header") {
                    DimeDayHeading(
                        dateText = "UPCOMING",
                        totalText = upcomingTotalStr
                    )
                }
                items(
                    items = upcomingPreviews,
                    key = { "up_${it.templateId ?: it.id}_${it.dateEpochDay}" },
                    contentType = { "tx_row" }
                ) { previewTx ->
                    val editableTarget = transactionsById[previewTx.id] ?: previewTx
                    DimeSingleTransactionRow(
                        transaction = previewTx,
                        category = categoriesById[previewTx.categoryId],
                        settings = settings,
                        isFuture = true,
                        onClick = { onEditTransaction(editableTarget) }
                    )
                }
                item(key = "upcoming_spc", contentType = "day_spacer") {
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            val showingUpcomingSection = !searchMode && filterMode == LogFilterMode.ALL && settings.showUpcomingLogs && upcomingPreviews.isNotEmpty()
            if (daySections.isEmpty() && !showingUpcomingSection) {
                item(key = "empty_filtered", contentType = "empty") {
                    DimeEmptyState(
                        iconRes = R.drawable.ic_tray,
                        title = if (filterMode == LogFilterMode.UPCOMING) "No upcoming logs"
                        else stringResource(R.string.log_empty_title),
                        actionLabel = if (filterMode == LogFilterMode.ALL) "Add Transaction" else null,
                        onAction = if (filterMode == LogFilterMode.ALL) onAddClick else null
                    )
                }
            } else {
                daySections.forEach { section ->
                    item(key = "hdr_${section.epochDay}", contentType = "day_header") {
                        DimeDayHeading(
                            dateText = section.dateText,
                            totalText = section.totalText
                        )
                    }
                    items(
                        items = section.items,
                        key = { "tx_${it.id}_${it.dateEpochDay}" },
                        contentType = { "tx_row" }
                    ) { tx ->
                        val editableTarget = transactionsById[tx.id] ?: tx
                        DimeSingleTransactionRow(
                            transaction = tx,
                            category = categoriesById[tx.categoryId],
                            settings = settings,
                            isFuture = section.isFuture,
                            onClick = { onEditTransaction(editableTarget) }
                        )
                    }
                    item(key = "spc_${section.epochDay}", contentType = "day_spacer") {
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DimeDayHeading(
    dateText: String,
    totalText: String
) {
    val outlineColor = BaryaTheme.colors.outline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .padding(top = 8.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) { heading() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.labelLarge,
                color = BaryaTheme.colors.subtitleText
            )
            if (totalText.isNotEmpty()) {
                Text(
                    text = totalText,
                    style = MaterialTheme.typography.labelLarge,
                    color = BaryaTheme.colors.subtitleText
                )
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
        ) {
            drawLine(
                color = outlineColor,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 1.3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun DimeSingleTransactionRow(
    transaction: Transaction,
    category: Category?,
    settings: AppSettings,
    isFuture: Boolean,
    onClick: () -> Unit
) {
    val emoji = category?.emoji ?: "📌"
    val colorHex = category?.colorHex ?: DimeColorPalette.categoryColors.first()
    val catName = category?.name ?: "Other"
    val displayTitle = transaction.note.ifBlank { catName }
    val isRecurring = transaction.repeatCycle != RepeatCycle.NONE || transaction.templateId != null
    val subtitle = when {
        isFuture -> "$catName · ${transaction.localDate.format(LOG_FUTURE_SUBTITLE_FMT)}"
        transaction.note.isNotBlank() -> catName
        isRecurring -> if (transaction.templateId != null) "Recurring" else transaction.repeatCycle.shortLabel
        else -> catName
    }

    val amountText = if (settings.showPlusMinusSign) {
        if (transaction.type == TransactionType.INCOME) {
            DimeAnalytics.formatCurrency(transaction.amount, settings.currency, settings.showCents, signed = true)
        } else {
            DimeAnalytics.formatCurrency(-transaction.amount, settings.currency, settings.showCents)
        }
    } else {
        DimeAnalytics.formatCurrency(transaction.amount, settings.currency, settings.showCents)
    }

    val amountColor = when {
        isFuture -> BaryaTheme.colors.subtitleText
        transaction.type == TransactionType.INCOME -> BaryaTheme.colors.incomeGreen
        else -> BaryaTheme.colors.primaryText
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 9.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        CategoryEmojiTile(
            emoji = emoji,
            colorHex = colorHex,
            size = 44.dp,
            showRepeatBadge = isRecurring
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isFuture) BaryaTheme.colors.subtitleText else BaryaTheme.colors.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isFuture) BaryaTheme.colors.evenLighterText else BaryaTheme.colors.subtitleText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Text(
            text = amountText,
            style = MaterialTheme.typography.titleMedium,
            color = amountColor
        )
    }
}
