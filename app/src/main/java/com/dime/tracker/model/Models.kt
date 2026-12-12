package com.dime.tracker.model

import androidx.compose.runtime.Immutable
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

enum class TransactionType(val label: String) {
    EXPENSE("Expense"),
    INCOME("Income")
}

enum class DebtDirection(val label: String, val badgeLabel: String) {
    OWED_TO_ME("They Owe Me", "Owed to you"),
    I_OWE("I Owe", "You owe")
}

enum class RepeatCycle(val label: String, val shortLabel: String) {
    NONE("Does not repeat", "None"),
    DAILY("Repeats Daily", "Daily"),
    WEEKLY("Repeats Weekly", "Weekly"),
    MONTHLY("Repeats Monthly", "Monthly"),
    YEARLY("Repeats Yearly", "Yearly")
}

enum class TimePeriod(val label: String, val dimeSubtitle: String) {
    TODAY("Today", "today"),
    WEEK("This Week", "this week"),
    MONTH("This Month", "this month"),
    YEAR("This Year", "this year"),
    ALL("All Time", "all time")
}

enum class LogSummaryMode(val heading: String, val menuLabel: String) {
    TOTAL_SPENT("Spent", "Total Spent"),
    TOTAL_INCOME("Earned", "Total Income"),
    NET_TOTAL("Net total", "Net Total")
}

enum class NumberEntryMode(val label: String, val shortLabel: String) {
    DECIMAL("Type 2 (Decimal Point)", "Type 2"),
    CENTS_SHIFT("Type 1 (Shift Cents)", "Type 1")
}

enum class BudgetPeriod(val label: String) {
    WEEKLY("Weekly"),
    MONTHLY("Monthly")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class AppFontChoice(val label: String, val shortLabel: String) {
    ROUNDED("Rounded (Dime)", "Rounded"),
    ATKINSON("Atkinson Hyperlegible", "Atkinson"),
    SYSTEM("System Sans", "System")
}

enum class CurrencyOption(
    val code: String,
    val symbol: String,
    val displayName: String,
    val defaultDecimals: Int = 2
) {
    PHP("PHP", "₱", "Philippine Peso"),
    USD("USD", "$", "US Dollar"),
    EUR("EUR", "€", "Euro"),
    GBP("GBP", "£", "British Pound"),
    JPY("JPY", "¥", "Japanese Yen", defaultDecimals = 0),
    SGD("SGD", "S$", "Singapore Dollar"),
    AUD("AUD", "A$", "Australian Dollar"),
    KRW("KRW", "₩", "South Korean Won", defaultDecimals = 0);

    companion object {
        fun fromCode(code: String): CurrencyOption =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: PHP
    }
}

@Immutable
data class Category(
    val id: Long = 0L,
    val name: String,
    val emoji: String,
    val colorHex: Long,
    val type: TransactionType,
    val isDefault: Boolean = false
)

@Immutable
data class Transaction(
    val id: Long = 0L,
    val amount: Double,
    val note: String,
    val categoryId: Long,
    val type: TransactionType,
    val dateEpochDay: Long,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val repeatCycle: RepeatCycle = RepeatCycle.NONE,
    val templateId: Long? = null
) {
    val localDate: LocalDate
        get() = LocalDate.ofEpochDay(dateEpochDay)
}

@Immutable
data class Budget(
    val id: Long = 0L,
    val categoryId: Long?,
    val limitAmount: Double,
    val period: BudgetPeriod = BudgetPeriod.MONTHLY
)

@Immutable
data class Debt(
    val id: Long = 0L,
    val personName: String,
    val note: String,
    val emoji: String = "🤝",
    val colorHex: Long = 0xFF279AF4L,
    val totalAmount: Double,
    val paidAmount: Double = 0.0,
    val direction: DebtDirection = DebtDirection.OWED_TO_ME,
    val createdEpochDay: Long = LocalDate.now().toEpochDay(),
    val dueEpochDay: Long? = null,
    val isSettled: Boolean = false
) {
    val remainingAmount: Double
        get() = if (isSettled) 0.0 else (totalAmount - paidAmount).coerceAtLeast(0.0)

    val progressRatio: Float
        get() = when {
            isSettled -> 1f
            totalAmount <= 0.0 -> 0f
            else -> (paidAmount / totalAmount).toFloat().coerceIn(0f, 1f)
        }

    fun isOverdue(todayEpochDay: Long): Boolean =
        !isSettled && dueEpochDay != null && dueEpochDay < todayEpochDay
}

@Immutable
data class DebtSummary(
    val totalOwedToMe: Double = 0.0,
    val totalIOwe: Double = 0.0,
    val netPosition: Double = 0.0,
    val activeCount: Int = 0,
    val settledCount: Int = 0
)

@Immutable
data class AppSettings(
    val currencyCode: String = "PHP",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val appFont: AppFontChoice = AppFontChoice.ROUNDED,
    val numberEntryMode: NumberEntryMode = NumberEntryMode.DECIMAL,
    val startWeekOnMonday: Boolean = true,
    val passcode: String = "",
    val showCents: Boolean = true,
    val showPlusMinusSign: Boolean = true,
    val showCalculator: Boolean = true,
    val incomeTracking: Boolean = true,
    val showUpcomingLogs: Boolean = true,
    val showLogLineGraph: Boolean = false,
    val animatedCharts: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val logSummaryMode: LogSummaryMode = LogSummaryMode.TOTAL_SPENT
) {
    val currency: CurrencyOption
        get() = CurrencyOption.fromCode(currencyCode)
}

@Immutable
data class CurrencyParts(
    val prefix: String,
    val digits: String
)

@Immutable
data class CategoryBreakdownItem(
    val category: Category,
    val totalAmount: Double,
    val percentage: Float,
    val transactionCount: Int
)

@Immutable
data class TrendBar(
    val label: String,
    val compactValue: String,
    val expense: Double,
    val income: Double,
    val isCurrent: Boolean = false
)

@Immutable
data class BudgetStatus(
    val budget: Budget,
    val category: Category?,
    val spent: Double,
    val limit: Double,
    val remaining: Double,
    val progressRatio: Float,
    val elapsedPeriodRatio: Float,
    val daysRemainingInPeriod: Int,
    val dailySafeAllowance: Double,
    val isOverBudget: Boolean
)

/**
 * Exact 24 category colors extracted directly from Dime's Assets.xcassets/CategoryColors.
 */
object DimeColorPalette {
    val categoryColors: List<Long> = listOf(
        0xFF279AF4L, // 1  Dime Sky Blue
        0xFFFE724EL, // 2  Coral Orange
        0xFFB1638BL, // 3  Mauve Berry
        0xFFD364FEL, // 4  Orchid Purple
        0xFF6A7CF9L, // 5  Periwinkle Indigo
        0xFFFDBC3BL, // 6  Marigold
        0xFFFF78A3L, // 7  Flamingo Pink
        0xFFFDD011L, // 8  Sunshine Yellow
        0xFFF73C60L, // 9  Crimson Rose
        0xFF23CAFFL, // 10 Cyan
        0xFF7B01FEL, // 11 Electric Violet
        0xFFFE6663L, // 12 Salmon Red
        0xFF77B6F1L, // 13 Soft Blue
        0xFF158AB1L, // 14 Ocean Teal
        0xFFB0D7FEL, // 15 Powder Blue
        0xFF9DADFFL, // 17 Lavender
        0xFF6BB2AAL, // 18 Seafoam
        0xFFFDD27DL, // 19 Warm Sand
        0xFF859977L, // 20 Sage Olive
        0xFFFEAB84L, // 21 Peach
        0xFF244C7FL, // 22 Navy
        0xFF3BB19FL, // 23 Emerald Mint
        0xFFE3667EL, // 24 Berry Rose
        0xFF9EC983L  // 25 Pistachio Green
    )

    val quickEmojis: List<String> = listOf(
        "🍔", "☕", "🛒", "🚌", "⛽", "🛍️", "⚡", "🏠",
        "🎬", "🎮", "💊", "📱", "✈️", "🎓", "🐾", "🎁",
        "💼", "💻", "📈", "💰", "🏦", "🧾", "🏋️", "✂️"
    )

    val debtEmojis: List<String> = listOf(
        "🤝", "👤", "💳", "🏦", "🍽️", "✈️", "🎟️", "🏠",
        "🚗", "📱", "🎓", "🛍️", "⚡", "💸", "🧾", "🎁"
    )
}

object DimeAnalytics {

    private val STEPPER_DAY_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
    private val STEPPER_SHORT_DAY_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.US)
    private val STEPPER_MONTH_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

    fun splitCurrency(
        amount: Double,
        currency: CurrencyOption,
        showCents: Boolean = true,
        signed: Boolean = false,
        smartOmitZeroCents: Boolean = false
    ): CurrencyParts {
        val hasNonZeroCents = kotlin.math.round(abs(amount) * 100.0).toLong() % 100L != 0L
        val decimals = when {
            currency.defaultDecimals == 0 || !showCents -> 0
            smartOmitZeroCents && !hasNonZeroCents -> 0
            else -> currency.defaultDecimals
        }
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
            roundingMode = RoundingMode.HALF_UP
        }
        val signPrefix = when {
            amount < -0.0001 -> "-"
            signed && amount > 0.0001 -> "+"
            else -> ""
        }
        return CurrencyParts(
            prefix = "$signPrefix${currency.symbol}",
            digits = formatter.format(abs(amount))
        )
    }

    fun formatCurrency(
        amount: Double,
        currency: CurrencyOption,
        showCents: Boolean = true,
        signed: Boolean = false
    ): String {
        val parts = splitCurrency(amount, currency, showCents, signed)
        return parts.prefix + parts.digits
    }

    fun formatCompactBarValue(amount: Double): String {
        val mag = kotlin.math.round(abs(amount))
        if (mag <= 0) return ""
        return when {
            mag >= 1_000_000 -> "%.1fM".format(Locale.US, mag / 1_000_000.0).replace(".0M", "M")
            mag >= 10_000 -> "%.0fK".format(Locale.US, mag / 1_000.0)
            mag >= 1_000 -> "%.1fK".format(Locale.US, mag / 1_000.0).replace(".0K", "K")
            else -> mag.toLong().toString()
        }
    }

    fun periodRange(
        period: TimePeriod,
        referenceDate: LocalDate = LocalDate.now(),
        startWeekOnMonday: Boolean = true,
        periodOffset: Int = 0
    ): Pair<LocalDate, LocalDate>? {
        return when (period) {
            TimePeriod.TODAY -> {
                val d = referenceDate.plusDays(periodOffset.toLong())
                d to d
            }
            TimePeriod.WEEK -> {
                val firstDay = if (startWeekOnMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
                val baseStart = referenceDate.with(TemporalAdjusters.previousOrSame(firstDay))
                val start = baseStart.plusWeeks(periodOffset.toLong())
                start to start.plusDays(6)
            }
            TimePeriod.MONTH -> {
                val ym = YearMonth.from(referenceDate).plusMonths(periodOffset.toLong())
                ym.atDay(1) to ym.atEndOfMonth()
            }
            TimePeriod.YEAR -> {
                val y = referenceDate.year + periodOffset
                LocalDate.of(y, 1, 1) to LocalDate.of(y, 12, 31)
            }
            TimePeriod.ALL -> null
        }
    }

    fun formatPeriodStepperTitle(
        period: TimePeriod,
        referenceDate: LocalDate = LocalDate.now(),
        startWeekOnMonday: Boolean = true,
        periodOffset: Int = 0
    ): String {
        val range = periodRange(period, referenceDate, startWeekOnMonday, periodOffset)
            ?: return "All Time"
        return when (period) {
            TimePeriod.TODAY -> range.first.format(STEPPER_DAY_FMT)
            TimePeriod.WEEK -> {
                val s = range.first
                val e = range.second
                if (s.month == e.month) {
                    "${s.dayOfMonth} – ${e.format(STEPPER_SHORT_DAY_FMT)}"
                } else {
                    "${s.format(STEPPER_SHORT_DAY_FMT)} – ${e.format(STEPPER_SHORT_DAY_FMT)}"
                }
            }
            TimePeriod.MONTH -> range.first.format(STEPPER_MONTH_FMT)
            TimePeriod.YEAR -> range.first.year.toString()
            TimePeriod.ALL -> "All Time"
        }
    }

    fun filterByPeriod(
        transactions: List<Transaction>,
        period: TimePeriod,
        referenceDate: LocalDate = LocalDate.now(),
        startWeekOnMonday: Boolean = true,
        periodOffset: Int = 0
    ): List<Transaction> {
        val range = periodRange(period, referenceDate, startWeekOnMonday, periodOffset)
            ?: return transactions
        val startEpoch = range.first.toEpochDay()
        val endEpoch = range.second.toEpochDay()
        return transactions.filter { it.dateEpochDay in startEpoch..endEpoch }
    }

    fun calculateCategoryBreakdown(
        transactions: List<Transaction>,
        categoriesById: Map<Long, Category>,
        type: TransactionType = TransactionType.EXPENSE
    ): List<CategoryBreakdownItem> {
        val filtered = transactions.filter { it.type == type }
        val total = filtered.sumOf { it.amount }
        if (total <= 0.0) return emptyList()

        val fallback = Category(
            id = -1L,
            name = "Other",
            emoji = "📌",
            colorHex = DimeColorPalette.categoryColors.first(),
            type = type
        )

        return filtered
            .groupBy { it.categoryId }
            .map { (catId, list) ->
                val cat = categoriesById[catId] ?: fallback
                val sum = list.sumOf { it.amount }
                CategoryBreakdownItem(
                    category = cat,
                    totalAmount = sum,
                    percentage = ((sum / total) * 100.0).toFloat(),
                    transactionCount = list.size
                )
            }
            .sortedByDescending { it.totalAmount }
    }

    fun calculateTrendBars(
        allTransactions: List<Transaction>,
        period: TimePeriod,
        referenceDate: LocalDate = LocalDate.now(),
        startWeekOnMonday: Boolean = true,
        periodOffset: Int = 0
    ): List<TrendBar> {
        return when (period) {
            TimePeriod.TODAY, TimePeriod.WEEK -> {
                val range = periodRange(TimePeriod.WEEK, referenceDate, startWeekOnMonday, periodOffset)!!
                (0L..6L).map { offset ->
                    val day = range.first.plusDays(offset)
                    val epoch = day.toEpochDay()
                    val dayTx = allTransactions.filter { it.dateEpochDay == epoch }
                    val exp = dayTx.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
                    val inc = dayTx.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
                    TrendBar(
                        label = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US).take(3),
                        compactValue = formatCompactBarValue(exp),
                        expense = exp,
                        income = inc,
                        isCurrent = day == referenceDate
                    )
                }
            }
            TimePeriod.MONTH -> {
                val ym = YearMonth.from(referenceDate).plusMonths(periodOffset.toLong())
                val buckets = listOf(
                    1 to 7,
                    8 to 14,
                    15 to 21,
                    22 to 28,
                    29 to ym.lengthOfMonth()
                ).filter { it.first <= it.second }

                buckets.map { (startDay, endDay) ->
                    val startEpoch = ym.atDay(startDay).toEpochDay()
                    val endEpoch = ym.atDay(endDay).toEpochDay()
                    val slice = allTransactions.filter { it.dateEpochDay in startEpoch..endEpoch }
                    val exp = slice.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
                    val inc = slice.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
                    val label = if (startDay == endDay) "$startDay" else "$startDay–$endDay"
                    TrendBar(
                        label = label,
                        compactValue = formatCompactBarValue(exp),
                        expense = exp,
                        income = inc,
                        isCurrent = ym == YearMonth.from(referenceDate) && referenceDate.dayOfMonth in startDay..endDay
                    )
                }
            }
            TimePeriod.YEAR, TimePeriod.ALL -> {
                val year = referenceDate.year + periodOffset
                Month.entries.map { month ->
                    val ym = YearMonth.of(year, month)
                    val startEpoch = ym.atDay(1).toEpochDay()
                    val endEpoch = ym.atEndOfMonth().toEpochDay()
                    val slice = allTransactions.filter { it.dateEpochDay in startEpoch..endEpoch }
                    val exp = slice.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
                    val inc = slice.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
                    TrendBar(
                        label = month.getDisplayName(TextStyle.NARROW, Locale.US),
                        compactValue = formatCompactBarValue(exp),
                        expense = exp,
                        income = inc,
                        isCurrent = year == referenceDate.year && month == referenceDate.month
                    )
                }
            }
        }
    }

    fun calculateSparklinePoints(
        periodTransactions: List<Transaction>,
        mode: LogSummaryMode
    ): List<Double> {
        if (periodTransactions.isEmpty()) return emptyList()
        val byDay = periodTransactions.groupBy { it.dateEpochDay }.toSortedMap()
        return when (mode) {
            LogSummaryMode.TOTAL_SPENT -> byDay.values.map { list ->
                list.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
            }.filter { it > 0.0 }
            LogSummaryMode.TOTAL_INCOME -> byDay.values.map { list ->
                list.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
            }.filter { it > 0.0 }
            LogSummaryMode.NET_TOTAL -> {
                var running = 0.0
                byDay.values.map { list ->
                    val delta = list.sumOf { if (it.type == TransactionType.INCOME) it.amount else -it.amount }
                    running += delta
                    running
                }
            }
        }
    }

    fun calculateBudgetStatus(
        budget: Budget,
        allTransactions: List<Transaction>,
        categoriesById: Map<Long, Category>,
        referenceDate: LocalDate = LocalDate.now(),
        startWeekOnMonday: Boolean = true
    ): BudgetStatus {
        val (start, end) = when (budget.period) {
            BudgetPeriod.WEEKLY -> {
                val firstDay = if (startWeekOnMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
                val s = referenceDate.with(TemporalAdjusters.previousOrSame(firstDay))
                s to s.plusDays(6)
            }
            BudgetPeriod.MONTHLY -> {
                val ym = YearMonth.from(referenceDate)
                ym.atDay(1) to ym.atEndOfMonth()
            }
        }

        val startEpoch = start.toEpochDay()
        val endEpoch = end.toEpochDay()

        val spent = allTransactions
            .asSequence()
            .filter { it.type == TransactionType.EXPENSE }
            .filter { it.dateEpochDay in startEpoch..endEpoch }
            .filter { budget.categoryId == null || it.categoryId == budget.categoryId }
            .sumOf { it.amount }

        val remaining = budget.limitAmount - spent
        val totalDaysInPeriod = max(1, (endEpoch - startEpoch + 1).toInt())
        val elapsedDays = (referenceDate.toEpochDay() - startEpoch + 1).toInt().coerceIn(1, totalDaysInPeriod)
        val elapsedRatio = (elapsedDays.toFloat() / totalDaysInPeriod.toFloat()).coerceIn(0f, 1f)
        val daysLeft = max(1, ChronoUnit.DAYS.between(referenceDate, end).toInt() + 1)
        val dailySafe = if (remaining > 0) remaining / daysLeft else 0.0
        val ratio = if (budget.limitAmount > 0) (spent / budget.limitAmount).toFloat() else 0f

        return BudgetStatus(
            budget = budget,
            category = budget.categoryId?.let { categoriesById[it] },
            spent = spent,
            limit = budget.limitAmount,
            remaining = remaining,
            progressRatio = ratio,
            elapsedPeriodRatio = elapsedRatio,
            daysRemainingInPeriod = daysLeft,
            dailySafeAllowance = dailySafe,
            isOverBudget = spent > budget.limitAmount + 0.001
        )
    }

    fun calculateDebtSummary(debts: List<Debt>): DebtSummary {
        var owedToMe = 0.0
        var iOwe = 0.0
        var active = 0
        var settled = 0
        for (debt in debts) {
            if (debt.isSettled || debt.remainingAmount <= 0.005) {
                settled++
            } else {
                active++
                if (debt.direction == DebtDirection.OWED_TO_ME) {
                    owedToMe += debt.remainingAmount
                } else {
                    iOwe += debt.remainingAmount
                }
            }
        }
        return DebtSummary(
            totalOwedToMe = owedToMe,
            totalIOwe = iOwe,
            netPosition = owedToMe - iOwe,
            activeCount = active,
            settledCount = settled
        )
    }

    fun applyDebtPayment(debt: Debt, paymentAmount: Double): Debt {
        if (paymentAmount <= 0.0) return debt
        val nextPaid = (debt.paidAmount + paymentAmount).coerceAtMost(debt.totalAmount)
        val nowSettled = (debt.totalAmount - nextPaid) <= 0.005
        return debt.copy(
            paidAmount = if (nowSettled) debt.totalAmount else nextPaid,
            isSettled = nowSettled
        )
    }

    fun nextOccurrence(date: LocalDate, cycle: RepeatCycle): LocalDate? {
        return when (cycle) {
            RepeatCycle.NONE -> null
            RepeatCycle.DAILY -> date.plusDays(1)
            RepeatCycle.WEEKLY -> date.plusWeeks(1)
            RepeatCycle.MONTHLY -> date.plusMonths(1)
            RepeatCycle.YEARLY -> date.plusYears(1)
        }
    }

    fun findDueRecurringInstances(
        existingTransactions: List<Transaction>,
        today: LocalDate = LocalDate.now()
    ): List<Transaction> {
        val roots = existingTransactions.filter {
            it.repeatCycle != RepeatCycle.NONE && it.templateId == null
        }
        if (roots.isEmpty()) return emptyList()

        val existingKeys = existingTransactions
            .map { (it.templateId ?: it.id) to it.dateEpochDay }
            .toMutableSet()

        val generated = mutableListOf<Transaction>()
        val todayEpoch = today.toEpochDay()

        for (root in roots) {
            var cursor = nextOccurrence(root.localDate, root.repeatCycle)
            var safetyCount = 0
            while (cursor != null && cursor.toEpochDay() <= todayEpoch && safetyCount < 366) {
                val epoch = cursor.toEpochDay()
                val key = root.id to epoch
                if (key !in existingKeys) {
                    generated.add(
                        Transaction(
                            id = 0L,
                            amount = root.amount,
                            note = root.note,
                            categoryId = root.categoryId,
                            type = root.type,
                            dateEpochDay = epoch,
                            createdAtMillis = System.currentTimeMillis(),
                            repeatCycle = RepeatCycle.NONE,
                            templateId = root.id
                        )
                    )
                    existingKeys.add(key)
                }
                cursor = nextOccurrence(cursor, root.repeatCycle)
                safetyCount++
            }
        }
        return generated
    }

    fun buildUpcomingPreviewList(
        allTransactions: List<Transaction>,
        today: LocalDate = LocalDate.now()
    ): List<Transaction> {
        val todayEpoch = today.toEpochDay()
        val explicitFuture = allTransactions.filter { it.dateEpochDay > todayEpoch }

        val roots = allTransactions.filter {
            it.repeatCycle != RepeatCycle.NONE && it.templateId == null && it.dateEpochDay <= todayEpoch
        }
        val nextRecurringPreviews = roots.mapNotNull { root ->
            var cursor = nextOccurrence(root.localDate, root.repeatCycle)
            var guardCount = 0
            while (cursor != null && cursor.toEpochDay() <= todayEpoch && guardCount < 400) {
                cursor = nextOccurrence(cursor, root.repeatCycle)
                guardCount++
            }
            cursor?.let { nextDate ->
                root.copy(dateEpochDay = nextDate.toEpochDay())
            }
        }

        return (explicitFuture + nextRecurringPreviews)
            .distinctBy { (it.templateId ?: it.id) to it.dateEpochDay }
            .sortedBy { it.dateEpochDay }
    }

    fun evaluateCalculatorExpression(expr: String): Double? {
        val cleaned = expr
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(" ", "")
            .trimEnd('+', '-', '*', '/')
        if (cleaned.isEmpty()) return null

        val tokens = mutableListOf<String>()
        val numBuf = StringBuilder()
        for (i in cleaned.indices) {
            val ch = cleaned[i]
            if (ch.isDigit() || ch == '.' || (ch == '-' && i == 0)) {
                numBuf.append(ch)
            } else if (ch in charArrayOf('+', '-', '*', '/')) {
                if (numBuf.isEmpty()) return null
                tokens.add(numBuf.toString())
                numBuf.clear()
                tokens.add(ch.toString())
            } else {
                return null
            }
        }
        if (numBuf.isNotEmpty()) tokens.add(numBuf.toString())
        if (tokens.isEmpty()) return null

        val pass1 = mutableListOf<String>()
        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]
            if ((tok == "*" || tok == "/") && pass1.isNotEmpty() && i + 1 < tokens.size) {
                val lhs = pass1.removeAt(pass1.lastIndex).toDoubleOrNull() ?: return null
                val rhs = tokens[i + 1].toDoubleOrNull() ?: return null
                val res = if (tok == "*") lhs * rhs else {
                    if (abs(rhs) < 1e-9) return null else lhs / rhs
                }
                pass1.add(res.toString())
                i += 2
            } else {
                pass1.add(tok)
                i++
            }
        }

        var acc = pass1.firstOrNull()?.toDoubleOrNull() ?: return null
        var j = 1
        while (j + 1 < pass1.size) {
            val op = pass1[j]
            val rhs = pass1[j + 1].toDoubleOrNull() ?: return null
            acc = if (op == "+") acc + rhs else acc - rhs
            j += 2
        }
        return if (acc.isFinite() && acc >= 0.0) acc else null
    }

    fun exportToCsv(
        transactions: List<Transaction>,
        categoriesById: Map<Long, Category>,
        currencyCode: String
    ): String {
        val sb = StringBuilder()
        sb.appendLine("Date,Type,Category,Amount,Currency,Note,Recurring")
        transactions
            .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAtMillis })
            .forEach { tx ->
                val catName = categoriesById[tx.categoryId]?.name ?: "Other"
                val escapedNote = "\"" + tx.note.replace("\"", "\"\"") + "\""
                val escapedCat = "\"" + catName.replace("\"", "\"\"") + "\""
                val repeatText = if (tx.templateId != null) "Auto-Generated" else tx.repeatCycle.shortLabel
                sb.appendLine(
                    "${tx.localDate},${tx.type.label},$escapedCat,${"%.2f".format(Locale.US, tx.amount)},$currencyCode,$escapedNote,$repeatText"
                )
            }
        return sb.toString()
    }
}
