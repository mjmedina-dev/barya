package com.dime.tracker.ui.screens

import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.data.Account
import com.dime.tracker.data.Transfer
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Category
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.DimeColorPalette
import com.dime.tracker.model.LogSummaryMode
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.ui.components.DimeChoicePill
import com.dime.tracker.ui.components.DimeDualAmountText
import com.dime.tracker.ui.components.DimeEmptyState
import com.dime.tracker.ui.components.DimeGlassCircleButton
import com.dime.tracker.ui.dime.CategoryIcon
import com.dime.tracker.ui.dime.DayHeader
import com.dime.tracker.ui.dime.GlassCapsuleButton
import com.dime.tracker.ui.dime.GlassPopoverMenu
import com.dime.tracker.ui.dime.GlassPopoverRow
import com.dime.tracker.ui.dime.TransactionRow
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.dime.tabBarClearance
import com.dime.tracker.ui.dime.glass
import com.dime.tracker.ui.dime.glassTint
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import com.dime.tracker.ui.theme.BaryaTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LOG_DAY_FMT = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)
private val LOG_YEAR_DAY_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private val LOG_FUTURE_SUBTITLE_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.US)

/** One day of the log. Its heading is worked out when it's first shown: with years of entries most never are. */
@Stable
private class DaySectionModel(
    val epochDay: Long,
    val isFuture: Boolean,
    val items: List<Transaction>,
    val transfers: List<Transfer>,
    dateText: () -> String,
    totalText: () -> String
) {
    val dateText by lazy(LazyThreadSafetyMode.NONE, dateText)
    val totalText by lazy(LazyThreadSafetyMode.NONE, totalText)
}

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
    transfers: List<Transfer> = emptyList(),
    accounts: List<Account> = emptyList(),
    onUndoTransfer: (Transfer) -> Unit = {},
    /** Deletes at once; the user can undo it. */
    onDeleteTransaction: (Long) -> Unit = {},
    today: LocalDate = LocalDate.now(),
    modifier: Modifier = Modifier
) {
    var searchMode by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    androidx.activity.compose.BackHandler(enabled = searchMode) {
        searchMode = false
        searchQuery = ""
    }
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

    // Loans moving in and out ("Debts & Loans") aren't spending or income, as in Insights and budgets.
    val totalExpense = remember(periodTransactions, categoriesById) {
        periodTransactions
            .filter { it.type == TransactionType.EXPENSE && DimeAnalytics.isOwnEntry(it, categoriesById) }
            .sumOf { it.amount }
    }
    val totalIncome = remember(periodTransactions, categoriesById) {
        periodTransactions
            .filter { it.type == TransactionType.INCOME && DimeAnalytics.isOwnEntry(it, categoriesById) }
            .sumOf { it.amount }
    }
    val netTotal = totalIncome - totalExpense

    val upcomingPreviews = remember(transactions, today) {
        DimeAnalytics.buildUpcomingPreviewList(transactions, today)
    }

    // Amounts as searched for, each written out once instead of on every keystroke.
    val amountTexts = remember(transactions) { HashMap<Long, String>() }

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

        // An amount ("1250.00") or a date ("2026-12-14") only holds digits, "." and "-", so they are only
        // formatted for queries made of those, instead of for every entry on every keystroke.
        val queryMayBeAmount = searchQuery.all { it.isDigit() || it == '.' || it == '-' }
        val queryMayBeDate = searchQuery.all { it.isDigit() || it == '-' }
        base.filter { tx ->
            if (searchMode) {
                if (searchQuery.isBlank()) return@filter false
                val catName = categoriesById[tx.categoryId]?.name.orEmpty()
                tx.note.contains(searchQuery, ignoreCase = true) ||
                    catName.contains(searchQuery, ignoreCase = true) ||
                    (queryMayBeAmount && amountTexts.getOrPut(tx.id) { "%.2f".format(Locale.US, tx.amount) }.contains(searchQuery)) ||
                    (queryMayBeDate && tx.localDate.toString().contains(searchQuery))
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

    // Money moved between accounts: listed with the day's entries, but neither spending nor income, so in no total.
    val visibleTransfers = remember(transfers, accounts, searchMode, searchQuery, filterMode, selectedDateFilter, todayEpoch, settings.startWeekOnMonday) {
        val past = transfers.filter { it.dateEpochDay <= todayEpoch }
        when {
            searchMode -> if (searchQuery.isBlank()) emptyList() else past.filter {
                "Transfer ${accounts.nameOf(it.fromAccountId)} ${accounts.nameOf(it.toAccountId)}".contains(searchQuery, ignoreCase = true)
            }
            filterMode == LogFilterMode.ALL -> past
            filterMode == LogFilterMode.DATE -> {
                val ids = DimeAnalytics.filterByPeriod(
                    transactions = past.map { Transaction(id = it.id, amount = it.amount, note = "", categoryId = 0L, type = TransactionType.EXPENSE, dateEpochDay = it.dateEpochDay) },
                    period = selectedDateFilter,
                    referenceDate = today,
                    startWeekOnMonday = settings.startWeekOnMonday
                ).mapTo(HashSet()) { it.id }
                past.filter { it.id in ids }
            }
            else -> emptyList()
        }.groupBy { it.dateEpochDay }
    }
    var undoing by remember { mutableStateOf<Transfer?>(null) }
    undoing?.let { t ->
        UndoTransferDialog(t, accounts, { DimeAnalytics.formatCurrency(it, currency) }, onDismiss = { undoing = null }) {
            onUndoTransfer(t)
            undoing = null
        }
    }

    val groupedByDay = remember(visibleTransactions, visibleTransfers, filterMode, searchMode) {
        val comparator = if (!searchMode && filterMode == LogFilterMode.UPCOMING) {
            compareBy<Long> { it }
        } else {
            compareByDescending<Long> { it }
        }
        (visibleTransfers.mapValues { emptyList<Transaction>() } + visibleTransactions.groupBy { it.dateEpochDay }).toSortedMap(comparator)
    }

    // What a list of entries comes to, without loans, as in the total at the top; nothing when it's only loans.
    fun netText(list: List<Transaction>): String {
        val counted = list.filter { DimeAnalytics.isOwnEntry(it, categoriesById) }
        if (counted.isEmpty()) return ""
        val net = counted.sumOf { if (it.type == TransactionType.INCOME) it.amount else -it.amount }
        return DimeAnalytics.formatCurrency(net, currency, signed = net > 0.005)
    }

    val daySections = remember(groupedByDay, visibleTransfers, todayEpoch, today.year, currency, categoriesById) {
        groupedByDay.map { (epochDay, dayList) ->
            DaySectionModel(
                epochDay = epochDay,
                isFuture = epochDay > todayEpoch,
                items = dayList,
                transfers = visibleTransfers[epochDay].orEmpty(),
                dateText = {
                    val date = LocalDate.ofEpochDay(epochDay)
                    when (epochDay) {
                        todayEpoch -> "TODAY"
                        todayEpoch - 1L -> "YESTERDAY"
                        todayEpoch + 1L -> "TOMORROW"
                        else -> date.format(if (date.year == today.year) LOG_DAY_FMT else LOG_YEAR_DAY_FMT).uppercase(Locale.US)
                    }
                },
                totalText = { netText(dayList) }
            )
        }
    }

    val upcomingTotalStr = remember(upcomingPreviews, currency, categoriesById) { netText(upcomingPreviews) }

    // Asked about before it goes: a short swipe, or one that takes a debt with it.
    var deleting by remember { mutableStateOf<Transaction?>(null) }
    deleting?.let { tx ->
        com.dime.tracker.ui.dime.DeleteDialog(
            title = if (tx.type == TransactionType.INCOME) "Delete Income?" else "Delete Expense?",
            message = if (tx.debtId != null) "It belongs to a debt, which changes with it. You can undo this right after deleting." else "You can undo this right after deleting.",
            onDismiss = { deleting = null },
            onDelete = { deleting = null; onDeleteTransaction(tx.id) }
        )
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
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // The search field widens out of its button, and folds back into it.
            androidx.compose.animation.AnimatedContent(
                targetState = searchMode,
                transitionSpec = {
                    (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                        androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(260), initialScale = 0.85f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)))
                        .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)))
                },
                label = "search",
                modifier = Modifier.weight(1f)
            ) { searching ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (searching) {
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .glass(CircleShape)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            tint = BaryaTheme.colors.primaryText,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.search_placeholder),
                                    style = appFont(17),
                                    color = BaryaTheme.colors.subtitleText
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = appFont(17).copy(
                                    color = BaryaTheme.colors.primaryText
                                ),
                                cursorBrush = SolidColor(BaryaTheme.colors.primaryText),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp, 44.dp)
                                    .clickable { searchQuery = "" },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_sf_xmark_circle_fill),
                                    contentDescription = "Clear search",
                                    tint = BaryaTheme.colors.subtitleText,
                                    modifier = Modifier.size(17.dp)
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
                        color = Color.Transparent,
                        modifier = Modifier
                            .height(44.dp)
                            .glass(CircleShape)
                            .clip(CircleShape)                            .clickable {
                                filterMode = LogFilterMode.ALL
                                selectedCategoryFilterId = null
                            }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxHeight().padding(start = 16.dp, end = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = filterMode.tagLabel,
                                style = appFont(17, FontWeight.Medium),
                                color = BaryaTheme.colors.primaryText
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_sf_xmark),
                                contentDescription = "Remove filter",
                                tint = BaryaTheme.colors.subtitleText,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))
            }
                }
            }

            Box {
                val filterActive = !searchMode && filterMode != LogFilterMode.ALL
                DimeGlassCircleButton(
                    iconRes = if (searchMode) R.drawable.ic_sf_xmark else R.drawable.ic_filter,
                    contentDescription = if (searchMode) "Close search" else "Filter logs",
                    containerColor = if (filterActive) {
                        BaryaTheme.colors.primaryText.copy(alpha = 0.25f)
                    } else {
                        BaryaTheme.colors.glassTint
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

                if (showFilterMenu) GlassPopoverMenu(onDismiss = { showFilterMenu = false }, alignment = Alignment.End) {
                    LogFilterMode.entries.forEach { mode ->
                        if (mode == LogFilterMode.TYPE && !settings.incomeTracking) return@forEach
                        GlassPopoverRow(
                            title = mode.label,
                            selected = filterMode == mode,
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
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (filterMode) {
                    LogFilterMode.CATEGORY -> {
                        categories.forEach { cat ->
                            DimeChoicePill(
                                label = "${cat.emoji} ${cat.name}",
                                isSelected = selectedCategoryFilterId == cat.id,
                                onClick = { selectedCategoryFilterId = cat.id }
                            )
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
                        com.dime.tracker.ui.dime.GlassSegmentedPicker(selectedTypeFilter, TransactionType.entries.map { it to it.label }, { selectedTypeFilter = it })
                    }

                    else -> Unit
                }
            }
        }

        if (transactions.isEmpty() && transfers.isEmpty() && !searchMode) {
            com.dime.tracker.ui.components.EmptyPage(R.drawable.ic_sf_tray, stringResource(R.string.log_empty_title))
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
                // Rows and day headers add 10 of their own, for 30 in all.
                start = 20.dp,
                end = 20.dp,
                top = 4.dp,
                bottom = tabBarClearance()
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
                        signed = effectiveMode == LogSummaryMode.NET_TOTAL
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 225.dp)
                            .padding(bottom = 20.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box {
                                // A button like the period beside it; without income there's nothing to switch to.
                                if (settings.incomeTracking) GlassCapsuleButton(
                                    title = effectiveMode.heading,
                                    trailingIcon = R.drawable.ic_sf_chevron_up_chevron_down,
                                    onClick = { showSummaryModeMenu = true },
                                    style = appFont(20, FontWeight.Medium)
                                ) else Text(effectiveMode.heading, style = appFont(20, FontWeight.Medium), color = BaryaTheme.colors.subtitleText)
                                if (showSummaryModeMenu) GlassPopoverMenu(onDismiss = { showSummaryModeMenu = false }) {
                                    LogSummaryMode.entries.forEach { mode ->
                                        GlassPopoverRow(
                                            title = mode.menuLabel,
                                            selected = mode == effectiveMode,
                                            onClick = {
                                                onSelectSummaryMode(mode)
                                                showSummaryModeMenu = false
                                            }
                                        )
                                    }
                                }
                            }

                            Box {
                                GlassCapsuleButton(
                                    title = selectedPeriod.dimeSubtitle,
                                    trailingIcon = R.drawable.ic_sf_chevron_up_chevron_down,
                                    onClick = { showTimeMenu = true },
                                    style = appFont(20, FontWeight.Medium)
                                )
                                if (showTimeMenu) GlassPopoverMenu(onDismiss = { showTimeMenu = false }) {
                                    TimePeriod.entries.forEach { period ->
                                        GlassPopoverRow(
                                            title = period.dimeSubtitle,
                                            selected = period == selectedPeriod,
                                            onClick = {
                                                onSelectPeriod(period)
                                                showTimeMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(1.dp))

                        DimeDualAmountText(
                            parts = heroParts,
                            style = appFont(65),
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
                            Spacer(modifier = Modifier.height(0.dp))
                            Row(
                                modifier = Modifier.padding(bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = DimeAnalytics.formatCurrency(totalIncome, currency, signed = true),
                                    style = appFont(20, FontWeight.Medium),
                                    color = BaryaTheme.colors.incomeGreen
                                )
                                Box(Modifier.size(1.7.dp, 15.dp).background(BaryaTheme.colors.outline, CircleShape))
                                Text(
                                    text = DimeAnalytics.formatCurrency(-totalExpense, currency),
                                    style = appFont(20, FontWeight.Medium),
                                    color = BaryaTheme.colors.alertRed
                                )
                            }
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
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            val showingUpcomingSection = !searchMode && filterMode == LogFilterMode.ALL && settings.showUpcomingLogs && upcomingPreviews.isNotEmpty()
            if (daySections.isEmpty() && !showingUpcomingSection) {
                item(key = "empty_filtered", contentType = "empty") {
                    DimeEmptyState(
                        iconRes = R.drawable.ic_sf_tray,
                        title = if (filterMode == LogFilterMode.UPCOMING) "No upcoming transactions"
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
                        Box(Modifier.animateItem()) {
                        DimeSingleTransactionRow(
                            transaction = tx,
                            category = categoriesById[tx.categoryId],
                            settings = settings,
                            isFuture = section.isFuture,
                            onClick = { onEditTransaction(editableTarget) },
                            // A repeating entry's next date isn't an entry yet: swiping it would delete the one it repeats from.
                            onSwipeDelete = if (tx.dateEpochDay != editableTarget.dateEpochDay) null
                            else { sure -> if (sure && editableTarget.debtId == null) onDeleteTransaction(editableTarget.id) else deleting = editableTarget }
                        )
                        }
                    }
                    items(section.transfers, key = { "move_${it.id}" }, contentType = { "tx_row" }) { t ->
                        TransactionRow(
                            title = "${accounts.nameOf(t.fromAccountId)} → ${accounts.nameOf(t.toAccountId)}",
                            subtitle = "Transfer",
                            amount = DimeAnalytics.formatCurrency(t.amount, currency),
                            amountColor = BaryaTheme.colors.subtitleText,
                            icon = { CategoryIcon(category = null, income = false, transfer = true) },
                            onClick = { undoing = t },
                            modifier = Modifier.animateItem()
                        )
                    }
                    item(key = "spc_${section.epochDay}", contentType = "day_spacer") {
                        Spacer(modifier = Modifier.height(20.dp))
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
    // Dime's day header: title and total in 16 sp semibold, over a 1.3 dp rule.
    DayHeader(
        title = dateText,
        total = totalText,
        modifier = Modifier.padding(horizontal = 10.dp).semantics(mergeDescendants = true) { heading() }
    )
}

@Composable
private fun DimeSingleTransactionRow(
    transaction: Transaction,
    category: Category?,
    settings: AppSettings,
    isFuture: Boolean,
    onClick: () -> Unit,
    onSwipeDelete: ((confirmed: Boolean) -> Unit)? = null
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
            DimeAnalytics.formatCurrency(transaction.amount, settings.currency, signed = true)
        } else {
            DimeAnalytics.formatCurrency(-transaction.amount, settings.currency)
        }
    } else {
        DimeAnalytics.formatCurrency(transaction.amount, settings.currency)
    }

    // Dime's `SingleTransactionView`: a 41 dp emoji tile, a 17 sp title over a 15 sp subtitle, and a 20 sp amount.
    TransactionRow(
        title = displayTitle,
        subtitle = subtitle,
        amount = amountText,
        amountColor = when {
            // Someone else's money passing through: shown, but never like the user's own income.
            category?.systemKey == Category.SYSTEM_KEY_HELD -> BaryaTheme.colors.subtitleText
            transaction.type == TransactionType.INCOME -> BaryaTheme.colors.incomeGreen
            else -> BaryaTheme.colors.primaryText
        },
        icon = {
            CategoryIcon(
                emoji = emoji,
                color = Color(colorHex),
                future = isFuture
            )
        },
        onClick = onClick,
        future = isFuture,
        repeating = isRecurring,
        onSwipeDelete = onSwipeDelete
    )
}
