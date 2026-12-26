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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.data.Account
import com.dime.tracker.data.Transfer
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.BudgetStatus
import com.dime.tracker.model.Category
import com.dime.tracker.model.CurrencyOption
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
import com.dime.tracker.ui.dime.NO_ACCOUNT
import com.dime.tracker.ui.dime.RowAction
import com.dime.tracker.ui.dime.TransactionRow
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.dime.tabBarClearance
import com.dime.tracker.ui.dime.glass
import com.dime.tracker.ui.dime.glassTint
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import com.dime.tracker.ui.theme.BaryaTheme
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private val LOG_DAY_FMT = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)
private val LOG_YEAR_DAY_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private val LOG_SHORT_DAY_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val LOG_MONTH_FMT = DateTimeFormatter.ofPattern("MMMM", Locale.US)
private val LOG_YEAR_MONTH_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private val DATE_FILTER_PERIODS = listOf(TimePeriod.TODAY, TimePeriod.WEEK, TimePeriod.MONTH, TimePeriod.YEAR)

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
    ACCOUNT("By Account", "by account"),
    DATE("By Date", "by date"),
    TYPE("By Type", "by type"),
    RECURRING("Recurring", "recurring"),
    UPCOMING("Upcoming", "upcoming")
}

/** The account filter's choice of entries on no account, or on one deleted since. */
private const val ON_NO_ACCOUNT = 0L

/** A month's first and last day. */
private val YearMonth.days: Pair<Long, Long> get() = atDay(1).toEpochDay() to atEndOfMonth().toEpochDay()

/** An amount as a search finds it: "1250.00". */
private fun plainAmount(amount: Double): String {
    val cents = (abs(amount) * 100).roundToLong()
    return "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
}

/** A date as people write it, whatever the order: "Dec 5", "5 December", "December", "Dec 5, 2026". */
private class TypedDate(private val month: Int, private val day: Int?, private val year: String?, /** "Jun", and nothing else. */ val isShortMonth: Boolean) {
    fun matches(date: LocalDate): Boolean = date.monthValue == month && (day == null || date.dayOfMonth == day) &&
        // Cut short while it's typed, or its last two digits.
        (year == null || date.year.toString().let { it.startsWith(year) || (year.length == 2 && it.endsWith(year)) })

    companion object {
        private val WORDS = Regex("\\d+|[a-z]+")
        private val MONTHS = Month.values().map { it.name.lowercase(Locale.US) }

        fun from(text: String): TypedDate? {
            var month: String? = null
            var typedMonth = ""
            var day: Int? = null
            var year: String? = null
            for (word in WORDS.findAll(text.lowercase(Locale.US)).map { it.value }) {
                val number = word.toIntOrNull()
                when {
                    number != null && day == null && word.length <= 2 && number in 1..31 -> day = number
                    number != null && year == null && word.length <= 4 -> year = word
                    number != null -> return null
                    day != null && word in listOf("st", "nd", "rd", "th") -> Unit
                    month != null || word.length < 3 -> return null
                    else -> {
                        month = MONTHS.firstOrNull { it.startsWith(word) } ?: return null
                        typedMonth = word
                    }
                }
            }
            return month?.let { TypedDate(MONTHS.indexOf(it) + 1, day, year, isShortMonth = typedMonth != it && day == null && year == null) }
        }
    }
}

/** What was typed in the search, made ready once so that thousands of entries are gone through quickly on every letter. */
private class LogSearch(
    typed: String,
    entries: List<Transaction>,
    categories: Collection<Category>,
    private val accounts: List<Account>,
    /** Every entry's [plainAmount], kept from one letter to the next. */
    private val amounts: MutableMap<Long, String>
) {
    private val text = typed.trim()
    private val categoryIds = categories.filter { has(it.name) }.mapTo(HashSet()) { it.id }
    private val accountIds = accounts.filter { has(it.name) }.mapTo(HashSet()) { it.id }
    // "1,250" is "1250" too.
    private val number = text.replace(",", "").takeIf { n -> n.any { it.isDigit() } && n.all { it.isDigit() || it == '.' || it == '-' } }
    private val isNumericDate = number != null && text.all { it.isDigit() || it == '-' }
    // A month cut short can be a person's name ("Jun"): on its own it's only a date when no entry says it.
    private val date = TypedDate.from(text)?.takeIf { !it.isShortMonth || entries.none(::says) }
    private val days = HashMap<Long, Boolean>()

    private fun has(words: String) = words.contains(text, ignoreCase = true)

    private fun says(tx: Transaction) = has(tx.note) || tx.categoryId in categoryIds || tx.accountId in accountIds

    private fun isOn(epochDay: Long) = (isNumericDate || date != null) && days.getOrPut(epochDay) {
        val day = LocalDate.ofEpochDay(epochDay)
        date?.matches(day) == true || (isNumericDate && text in day.toString())
    }

    fun finds(tx: Transaction): Boolean = says(tx) || isOn(tx.dateEpochDay) ||
        (number != null && number in amounts.getOrPut(tx.id) { plainAmount(tx.amount) })

    fun finds(transfer: Transfer): Boolean = has("Transfer ${accounts.nameOf(transfer.fromAccountId)} ${accounts.nameOf(transfer.toAccountId)}") ||
        isOn(transfer.dateEpochDay) || (number != null && number in plainAmount(transfer.amount))
}

/** What a filter or a search found, and what it comes to. */
private class FoundTotal(entries: List<Transaction>, transfers: Int, categoriesById: Map<Long, Category>) {
    val title: String = listOfNotNull(counted(entries.size, "entry", "entries"), counted(transfers, "transfer", "transfers")).joinToString(" · ")
    val hasEntries = entries.isNotEmpty()
    private val own = entries.filter { DimeAnalytics.isOwnEntry(it, categoriesById) }
    /** Loans and managed money are left out, unless there's nothing else in the list. */
    val isOwn = own.isNotEmpty()
    val income = sum(entries, TransactionType.INCOME)
    val spent = sum(entries, TransactionType.EXPENSE)

    private fun sum(entries: List<Transaction>, type: TransactionType) =
        DimeAnalytics.roundToCents(own.ifEmpty { entries }.sumOf { if (it.type == type) it.amount else 0.0 })

    private fun counted(count: Int, one: String, many: String): String? =
        if (count == 0) null else "${DimeAnalytics.groupThousands(count.toString())} ${if (count == 1) one else many}"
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
    /** Logs the same entry today; the user can undo it. */
    onLogAgain: (Transaction) -> Unit = {},
    /** Says what is left to spend today. */
    overallBudget: BudgetStatus? = null,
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
    var selectedAccountFilterId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedDateFilter by rememberSaveable { mutableStateOf(TimePeriod.MONTH) }
    // The first and last day of an earlier month, or of a range from the calendar, in place of the period.
    var selectedDays by rememberSaveable { mutableStateOf<Pair<Long, Long>?>(null) }
    var selectedTypeFilter by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }

    var showFilterMenu by remember { mutableStateOf(false) }
    var showCalendar by remember { mutableStateOf(false) }
    var showTimeMenu by remember { mutableStateOf(false) }
    var showSummaryModeMenu by remember { mutableStateOf(false) }

    val currency = settings.currency
    val todayEpoch = today.toEpochDay()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(settings.incomeTracking, accounts.isEmpty()) {
        if ((!settings.incomeTracking && filterMode == LogFilterMode.TYPE) || (accounts.isEmpty() && filterMode == LogFilterMode.ACCOUNT)) {
            filterMode = LogFilterMode.ALL
        }
    }

    val startedBudget = overallBudget?.takeIf { !it.notStarted }
    // In the order a tap on the number goes through them. Without a budget nothing is left of it, and without income there's only spending.
    val summaryModes = remember(startedBudget != null, settings.incomeTracking) {
        listOf(LogSummaryMode.LEFT_TODAY, LogSummaryMode.TOTAL_SPENT, LogSummaryMode.NET_TOTAL, LogSummaryMode.TOTAL_INCOME).filter {
            when (it) {
                LogSummaryMode.LEFT_TODAY -> startedBudget != null
                LogSummaryMode.TOTAL_SPENT -> true
                LogSummaryMode.NET_TOTAL, LogSummaryMode.TOTAL_INCOME -> settings.incomeTracking
            }
        }
    }
    val effectiveMode = settings.logSummaryMode.takeIf { it in summaryModes }
        ?: if (settings.incomeTracking) LogSummaryMode.NET_TOTAL else LogSummaryMode.TOTAL_SPENT

    val pastTransactions = remember(transactions, todayEpoch) { transactions.filter { it.dateEpochDay <= todayEpoch } }

    val periodTransactions = remember(pastTransactions, selectedPeriod, settings.startWeekOnMonday, todayEpoch) {
        DimeAnalytics.filterByPeriod(
            transactions = pastTransactions,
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

    // Until one is picked, the first account.
    val accountFilter = selectedAccountFilterId?.takeIf { id -> id == ON_NO_ACCOUNT || accounts.any { it.id == id } }
        ?: accounts.firstOrNull()?.id ?: ON_NO_ACCOUNT

    val filterDays = remember(selectedDateFilter, selectedDays, today, settings.startWeekOnMonday) {
        val (from, to) = selectedDays
            ?: DimeAnalytics.periodRange(selectedDateFilter, today, settings.startWeekOnMonday)?.let { (first, last) -> first.toEpochDay() to last.toEpochDay() }
            ?: (Long.MIN_VALUE to Long.MAX_VALUE)
        from..to
    }

    val amountTexts = remember(transactions) { HashMap<Long, String>() }
    val search = remember(searchMode, searchQuery, pastTransactions, categoriesById, accounts) {
        if (searchMode && searchQuery.isNotBlank()) LogSearch(searchQuery, pastTransactions, categoriesById.values, accounts, amountTexts) else null
    }

    val visibleTransactions = remember(
        pastTransactions,
        upcomingPreviews,
        searchMode,
        search,
        filterMode,
        selectedCategoryFilterId,
        accountFilter,
        accounts,
        filterDays,
        selectedTypeFilter
    ) {
        when {
            searchMode -> if (search == null) emptyList() else pastTransactions.filter(search::finds)
            filterMode == LogFilterMode.UPCOMING -> upcomingPreviews
            else -> {
                val accountIds = accounts.mapTo(HashSet<Long?>()) { it.id }
                pastTransactions.filter { tx ->
                    when (filterMode) {
                        LogFilterMode.ALL, LogFilterMode.UPCOMING -> true
                        LogFilterMode.CATEGORY -> selectedCategoryFilterId == null || tx.categoryId == selectedCategoryFilterId
                        LogFilterMode.ACCOUNT -> if (accountFilter == ON_NO_ACCOUNT) tx.accountId !in accountIds else tx.accountId == accountFilter
                        LogFilterMode.DATE -> tx.dateEpochDay in filterDays
                        LogFilterMode.TYPE -> tx.type == selectedTypeFilter
                        LogFilterMode.RECURRING -> tx.repeatCycle != RepeatCycle.NONE || tx.templateId != null
                    }
                }
            }
        }
    }

    // Money moved between accounts: listed with the day's entries, but neither spending nor income, so in no total.
    val visibleTransfers = remember(transfers, searchMode, search, filterMode, accountFilter, filterDays, todayEpoch) {
        val past = transfers.filter { it.dateEpochDay <= todayEpoch }
        when {
            searchMode -> if (search == null) emptyList() else past.filter(search::finds)
            filterMode == LogFilterMode.ALL -> past
            filterMode == LogFilterMode.ACCOUNT -> past.filter { it.fromAccountId == accountFilter || it.toAccountId == accountFilter }
            filterMode == LogFilterMode.DATE -> past.filter { it.dateEpochDay in filterDays }
            else -> emptyList()
        }.groupBy { it.dateEpochDay }
    }

    // The plain list has the period's total at its top instead.
    val isFiltered = searchMode || filterMode != LogFilterMode.ALL
    val found = remember(isFiltered, visibleTransactions, visibleTransfers, categoriesById) {
        if (isFiltered) FoundTotal(visibleTransactions, visibleTransfers.values.sumOf { it.size }, categoriesById) else null
    }

    // Another list starts at its top, where its total is; coming back to the page finds it where it was.
    val listState = rememberLazyListState()
    val listShown = remember(searchMode, searchQuery, filterMode, selectedCategoryFilterId, accountFilter, filterDays, selectedTypeFilter) {
        listOf(searchMode, searchQuery, filterMode, selectedCategoryFilterId, accountFilter, filterDays, selectedTypeFilter)
    }
    var listBefore by remember { mutableStateOf(listShown) }
    LaunchedEffect(listShown) {
        if (listShown != listBefore) listState.requestScrollToItem(0)
        listBefore = listShown
    }

    val allAccountNames = remember(accounts) { accounts.associate { it.id to it.name } }
    // With one account there's nothing to tell apart, and the account filter already says which.
    val accountNames = remember(allAccountNames, searchMode, filterMode) {
        if (allAccountNames.size < 2 || (!searchMode && filterMode == LogFilterMode.ACCOUNT)) emptyMap() else allAccountNames
    }

    if (showCalendar) InsightsCalendarSheet(
        initialStart = selectedDays?.first,
        initialEnd = selectedDays?.second,
        today = today,
        startWeekOnMonday = settings.startWeekOnMonday,
        range = true,
        onDismiss = { showCalendar = false },
        onPick = { from, to ->
            selectedDays = from to to
            showCalendar = false
        }
    )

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
    val delete: (Transaction, Boolean) -> Unit = remember(onDeleteTransaction) {
        { tx, sure -> if (sure && tx.debtId == null) onDeleteTransaction(tx.id) else deleting = tx }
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
                                selectedAccountFilterId = null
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
                        if (mode == LogFilterMode.ACCOUNT && accounts.isEmpty()) return@forEach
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

        // Supplemental filter strip when filtering by Category, Account, Date, or Type
        AnimatedVisibility(
            visible = !searchMode && filterMode in setOf(
                LogFilterMode.CATEGORY,
                LogFilterMode.ACCOUNT,
                LogFilterMode.DATE,
                LogFilterMode.TYPE
            )
        ) {
            if (filterMode == LogFilterMode.DATE) {
                // The months before this one that have something in them, latest first.
                val earlierMonths = remember(transactions, transfers, today) {
                    (transactions.asSequence().map { it.dateEpochDay } + transfers.asSequence().map { it.dateEpochDay }).distinct()
                        .map { YearMonth.from(LocalDate.ofEpochDay(it)) }.distinct()
                        .filter { it < YearMonth.from(today) }.sortedDescending().toList()
                }
                val ownRange = selectedDays?.takeIf { days -> earlierMonths.none { it.days == days } }
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(DATE_FILTER_PERIODS, key = { "period_${it.name}" }, contentType = { "pill" }) { p ->
                        DimeChoicePill(
                            label = p.label,
                            isSelected = selectedDays == null && selectedDateFilter == p,
                            onClick = { selectedDateFilter = p; selectedDays = null }
                        )
                    }
                    item(key = "custom_range", contentType = { "pill" }) {
                        DimeChoicePill(
                            label = ownRange?.let { (from, to) -> rangeTitle(from, to, today) } ?: "Custom Range",
                            isSelected = ownRange != null,
                            onClick = { showCalendar = true }
                        )
                    }
                    items(earlierMonths, key = { "month_$it" }, contentType = { "pill" }) { month ->
                        DimeChoicePill(
                            label = month.format(if (month.year == today.year) LOG_MONTH_FMT else LOG_YEAR_MONTH_FMT),
                            isSelected = selectedDays == month.days,
                            onClick = { selectedDays = month.days }
                        )
                    }
                }
            } else Row(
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

                    LogFilterMode.ACCOUNT -> {
                        accounts.forEach { account ->
                            DimeChoicePill(
                                label = "${account.type.emoji} ${account.name}",
                                isSelected = accountFilter == account.id,
                                onClick = { selectedAccountFilterId = account.id }
                            )
                        }
                        DimeChoicePill(
                            label = NO_ACCOUNT,
                            isSelected = accountFilter == ON_NO_ACCOUNT,
                            onClick = { selectedAccountFilterId = ON_NO_ACCOUNT }
                        )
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
            state = listState,
            contentPadding = PaddingValues(
                // Rows and day headers add 10 of their own, for 30 in all.
                start = 20.dp,
                end = 20.dp,
                top = 4.dp,
                bottom = tabBarClearance()
            )
        ) {
            // 1:1 Dime Centered `LogInsightsView` Hero Header (`LogView.swift` lines 712–835)
            if (!isFiltered) {
                item(key = "hero_summary", contentType = "hero") {
                    val leftToday = startedBudget?.leftToday ?: 0.0
                    val overToday = effectiveMode == LogSummaryMode.LEFT_TODAY && leftToday < 0.0
                    val heading = if (overToday) "Over for today" else effectiveMode.heading
                    val heroAmount = when (effectiveMode) {
                        LogSummaryMode.LEFT_TODAY -> abs(leftToday)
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
                                // A button like the period beside it, unless there's nothing to switch to.
                                if (summaryModes.size > 1) GlassCapsuleButton(
                                    title = heading,
                                    trailingIcon = R.drawable.ic_sf_chevron_up_chevron_down,
                                    onClick = { showSummaryModeMenu = true },
                                    style = appFont(20, FontWeight.Medium)
                                ) else Text(heading, style = appFont(20, FontWeight.Medium), color = BaryaTheme.colors.subtitleText)
                                if (showSummaryModeMenu) GlassPopoverMenu(onDismiss = { showSummaryModeMenu = false }) {
                                    summaryModes.sorted().forEach { mode ->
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

                            // What's left is today's, whatever the period: there it would change nothing.
                            if (effectiveMode != LogSummaryMode.LEFT_TODAY) Box {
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
                            digitColor = if (overToday) BaryaTheme.colors.alertRed else BaryaTheme.colors.primaryText,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.medium)
                                .clickable {
                                    if (summaryModes.size > 1) {
                                        onSelectSummaryMode(summaryModes[(summaryModes.indexOf(effectiveMode) + 1) % summaryModes.size])
                                    }
                                }
                                .padding(horizontal = 8.dp)
                        )

                        if (effectiveMode == LogSummaryMode.NET_TOTAL && (totalIncome > 0.0 || totalExpense > 0.0)) {
                            Spacer(modifier = Modifier.height(0.dp))
                            IncomeAndSpent(totalIncome, totalExpense, currency, Modifier.padding(bottom = 12.dp))
                        }
                        // On the budget's last day this is today's number once more.
                        if (startedBudget != null && effectiveMode == LogSummaryMode.LEFT_TODAY && startedBudget.cycleEnd.isAfter(today)) {
                            Text(
                                text = DimeAnalytics.formatCurrency(abs(startedBudget.remaining), currency) +
                                    (if (startedBudget.isOverBudget) " over budget" else " left") +
                                    " until ${startedBudget.cycleEnd.format(LOG_SHORT_DAY_FMT)}",
                                style = appFont(17, FontWeight.Medium),
                                color = BaryaTheme.colors.subtitleText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )
                        }
                    }
                }
            }

            if (found != null && daySections.isNotEmpty()) {
                item(key = "found_total", contentType = "found_total") { FoundHeader(found, currency) }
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
                        val actions = remember(editableTarget, section.isFuture, categoriesById, onLogAgain, onDeleteTransaction) {
                            if (section.isFuture) emptyList() else listOfNotNull(
                                RowAction("Log Again") { onLogAgain(editableTarget) }.takeIf { DimeAnalytics.canLogAgain(editableTarget, categoriesById) },
                                RowAction("Delete") { delete(editableTarget, true) }
                            )
                        }
                        Box(Modifier.animateItem()) {
                        DimeSingleTransactionRow(
                            transaction = tx,
                            category = categoriesById[tx.categoryId],
                            settings = settings,
                            isFuture = section.isFuture,
                            onClick = { onEditTransaction(editableTarget) },
                            accountName = tx.accountId?.let { accountNames[it] },
                            actions = actions,
                            // A repeating entry's next date isn't an entry yet: swiping it would delete the one it repeats from.
                            onSwipeDelete = if (tx.dateEpochDay != editableTarget.dateEpochDay) null else { sure -> delete(editableTarget, sure) }
                        )
                        }
                    }
                    items(section.transfers, key = { "move_${it.id}" }, contentType = { "tx_row" }) { t ->
                        val fromName = allAccountNames[t.fromAccountId] ?: "Deleted account"
                        val toName = allAccountNames[t.toAccountId] ?: "Deleted account"
                        TransactionRow(
                            title = "$fromName → $toName",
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

/** What came in and what went out, under a net total. Money that isn't the user's [own] is grey, as in its rows. */
@Composable
private fun IncomeAndSpent(income: Double, spent: Double, currency: CurrencyOption, modifier: Modifier = Modifier, own: Boolean = true) {
    val colors = BaryaTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = DimeAnalytics.formatCurrency(income, currency, signed = true),
            style = appFont(20, FontWeight.Medium),
            color = if (own) colors.incomeGreen else colors.subtitleText
        )
        Box(Modifier.size(1.7.dp, 15.dp).background(colors.outline, CircleShape))
        Text(
            text = DimeAnalytics.formatCurrency(-spent, currency),
            style = appFont(20, FontWeight.Medium),
            color = if (own) colors.alertRed else colors.subtitleText
        )
    }
}

/** The header of a filtered list or a search: the plain list's, lower, so the entries stay in view. */
@Composable
private fun FoundHeader(found: FoundTotal, currency: CurrencyOption) {
    val colors = BaryaTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = found.title,
            style = appFont(20, FontWeight.Medium),
            color = colors.subtitleText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() }
        )
        if (found.hasEntries) DimeDualAmountText(
            parts = DimeAnalytics.splitCurrency(found.income - found.spent, currency, signed = true),
            style = appFont(44),
            digitColor = if (found.isOwn) colors.primaryText else colors.subtitleText
        )
        if (found.income > 0.0 && found.spent > 0.0) IncomeAndSpent(found.income, found.spent, currency, own = found.isOwn)
    }
}

@Composable
private fun DimeSingleTransactionRow(
    transaction: Transaction,
    category: Category?,
    settings: AppSettings,
    isFuture: Boolean,
    onClick: () -> Unit,
    /** The account it's on, when there are others to tell it from. */
    accountName: String? = null,
    actions: List<RowAction> = emptyList(),
    onSwipeDelete: ((confirmed: Boolean) -> Unit)? = null
) {
    val emoji = category?.emoji ?: "📌"
    val colorHex = category?.colorHex ?: DimeColorPalette.categoryColors.first()
    val catName = category?.name ?: "Other"
    val displayTitle = transaction.note.ifBlank { catName }
    val isRecurring = transaction.repeatCycle != RepeatCycle.NONE || transaction.templateId != null
    val detail = when {
        isFuture -> "$catName · ${transaction.localDate.format(LOG_SHORT_DAY_FMT)}"
        transaction.note.isNotBlank() -> catName
        isRecurring -> if (transaction.templateId != null) "Recurring" else transaction.repeatCycle.shortLabel
        else -> catName
    }
    val subtitle = when {
        // On a narrow screen a coming entry's day needs the room.
        accountName == null || isFuture -> detail
        // Without a note the title has the category already.
        detail == displayTitle -> accountName
        else -> "$detail · $accountName"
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
        actions = actions,
        onSwipeDelete = onSwipeDelete
    )
}
