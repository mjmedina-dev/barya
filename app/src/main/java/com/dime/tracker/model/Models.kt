package com.dime.tracker.model

import androidx.compose.runtime.Immutable
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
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

enum class BudgetCycleAnchor(val label: String) {
    STARTS_ON("Starts on"),
    ENDS_ON("Ends on")
}

enum class LaunchShortcutAction {
    OPEN_LOG,
    OPEN_INSIGHTS,
    OPEN_BUDGETS,
    NEW_BUDGET,
    ADD_EXPENSE,
    ADD_INCOME;

    companion object {
        const val EXTRA_KEY = "com.dime.tracker.EXTRA_SHORTCUT_ACTION"

        fun fromNameOrNull(value: String?): LaunchShortcutAction? =
            entries.firstOrNull { it.name == value }
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class WidgetStyle(val label: String) {
    AUTO("Auto (Nothing Lucent)"),
    LUCENT("Lucent Glass"),
    SOLID("Classic Solid")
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
    val isDefault: Boolean = false,
    /** Non-null for built-in categories the app relies on (e.g. [SYSTEM_KEY_DEBT]). */
    val systemKey: String? = null
) {
    companion object {
        const val SYSTEM_KEY_DEBT = "DEBT"
    }
}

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
    val templateId: Long? = null,
    /**
     * Recurring roots only: the last day up to which instances were generated. Generation
     * resumes strictly after this day, so deleted instances are not resurrected.
     */
    val lastGeneratedEpochDay: Long? = null
) {
    val localDate: LocalDate
        get() = LocalDate.ofEpochDay(dateEpochDay)
}

@Immutable
data class Budget(
    val id: Long = 0L,
    val categoryId: Long?,
    val limitAmount: Double,
    val period: BudgetPeriod = BudgetPeriod.MONTHLY,
    val cycleAnchor: BudgetCycleAnchor = BudgetCycleAnchor.STARTS_ON,
    val cycleDay: Int? = null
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
    /** Salted hash produced by [PinHasher.hash]; empty when no PIN is set. Never the raw PIN. */
    val passcode: String = "",
    val biometricUnlock: Boolean = false,
    /** Seconds in background before the PIN is required again (0 = immediately). */
    val autoLockSeconds: Int = 30,
    val hideWidgetAmounts: Boolean = false,
    /** Budget shown on the Insights widget; null = overall budget (or first one). */
    val widgetBudgetId: Long? = null,
    val widgetStyle: WidgetStyle = WidgetStyle.AUTO,
    val budgetAlerts: Boolean = true,
    val billReminders: Boolean = true,
    val debtReminders: Boolean = true,
    val showCents: Boolean = true,
    val showPlusMinusSign: Boolean = true,
    val showCalculator: Boolean = true,
    val incomeTracking: Boolean = true,
    val showUpcomingLogs: Boolean = true,
    val showLogLineGraph: Boolean = false,
    val animatedCharts: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val logSummaryMode: LogSummaryMode = LogSummaryMode.TOTAL_SPENT,
    val reminderEnabled: Boolean = false,
    val reminderRandomTime: Boolean = false,
    val reminderHour: Int = 20,
    val reminderMinute: Int = 0
) {
    val currency: CurrencyOption
        get() = CurrencyOption.fromCode(currencyCode)

    val hasPasscode: Boolean
        get() = passcode.isNotEmpty()
}

/** Salted SHA-256 PIN hashing. Stored format: `v1:<saltHex>:<hashHex>`. */
object PinHasher {
    private const val PREFIX = "v1"

    fun hash(pin: String, salt: ByteArray = randomSalt()): String {
        val digest = digest(pin, salt)
        return "$PREFIX:${salt.toHex()}:${digest.toHex()}"
    }

    fun verify(pin: String, stored: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != 3 || parts[0] != PREFIX) {
            // Legacy plaintext PIN (pre-2.4). Compared once, then migrated by the repository.
            return stored.isNotEmpty() && stored == pin
        }
        val salt = parts[1].fromHex() ?: return false
        val expected = parts[2].fromHex() ?: return false
        return java.security.MessageDigest.isEqual(expected, digest(pin, salt))
    }

    fun isHashed(stored: String): Boolean = stored.startsWith("$PREFIX:")

    private fun digest(pin: String, salt: ByteArray): ByteArray {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        var out = salt + pin.toByteArray(Charsets.UTF_8)
        // Key stretching keeps a stolen hash of a 4-digit PIN from being trivially looked up.
        repeat(10_000) { out = md.digest(out + salt) }
        return out
    }

    private fun randomSalt(): ByteArray = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.fromHex(): ByteArray? {
        if (length % 2 != 0) return null
        return runCatching { chunked(2).map { it.toInt(16).toByte() }.toByteArray() }.getOrNull()
    }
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
    val isOverBudget: Boolean,
    val cycleStart: LocalDate,
    val cycleEnd: LocalDate,
    val cycleRangeLabel: String,
    /** Expenses dated after the reference date but inside this cycle (not counted as spent). */
    val scheduled: Double = 0.0,
    /** Unsettled money currently lent out (OWED_TO_ME) deducted from an overall budget. */
    val lentOut: Double = 0.0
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
        // Food & Drinks
        "🍔", "🍕", "🍜", "🍚", "🍗", "🍣", "🥗", "🥐", "🍰", "🍦", "☕", "🧋", "🍺", "🥤",
        // Shopping & Style
        "🛒", "🛍️", "👕", "👟", "💄", "🧴", "🕶️", "⌚",
        // Transport & Travel
        "🚌", "🚕", "🚗", "🏍️", "🚲", "⛽", "🅿️", "🚆", "✈️", "🏨", "🏖️",
        // Home, Bills & Tech
        "🏠", "🛋️", "⚡", "💧", "🌐", "📱", "💻", "🎧", "📷", "🔧", "🧹", "🧺",
        // Health, Fitness & Care
        "💊", "🏥", "🦷", "🏋️", "🏃", "🧘", "✂️", "💅",
        // Fun, Media & Social
        "🎬", "🎮", "🎵", "📚", "🎨", "🎟️", "🎉", "🍻", "🎤",
        // Work, Money & Finance
        "💼", "💰", "💵", "💳", "🏦", "📈", "🧾", "🪙", "💎", "🤝",
        // Life, Family, Pets & Misc
        "🎓", "👶", "❤️", "🐾", "🐶", "🐱", "🌱", "🎁", "⛪", "📦", "📌", "⭐"
    )

    /**
     * Extracts the newly entered emoji/grapheme when [next] replaces [previous], regardless of
     * whether the keyboard inserted before or after [previous]. Uses Android ICU BreakIterator
     * on device so all modern Unicode/ZWJ/skin-tone/flag emojis stay intact.
     */
    fun extractNewEmoji(previous: String, next: String): String? {
        val cleaned = next.trim()
        if (cleaned.isEmpty()) return null
        val diff = when {
            previous.isNotEmpty() && cleaned.startsWith(previous) && cleaned.length > previous.length ->
                cleaned.removePrefix(previous).trim()
            previous.isNotEmpty() && cleaned.endsWith(previous) && cleaned.length > previous.length ->
                cleaned.removeSuffix(previous).trim()
            else -> cleaned
        }
        return extractLastGrapheme(diff.ifEmpty { cleaned })
    }

    /** Extracts the last user-perceived character (handles multi-codepoint ZWJ/skin-tone/flag emojis). */
    fun extractLastGrapheme(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val bi = android.icu.text.BreakIterator.getCharacterInstance()
            bi.setText(trimmed)
            val end = bi.last()
            val start = bi.previous()
            if (start != android.icu.text.BreakIterator.DONE && end > start) trimmed.substring(start, end)
            else trimmed
        } catch (_: Throwable) {
            val bi = java.text.BreakIterator.getCharacterInstance()
            bi.setText(trimmed)
            val end = bi.last()
            val start = bi.previous()
            if (start != java.text.BreakIterator.DONE && end > start) trimmed.substring(start, end)
            else trimmed
        }
    }

    val debtEmojis: List<String> = listOf(
        "🤝", "👤", "💳", "🏦", "🍽️", "✈️", "🎟️", "🏠",
        "🚗", "📱", "🎓", "🛍️", "⚡", "💸", "🧾", "🎁"
    )
}

object DimeAnalytics {

    private val STEPPER_DAY_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
    private val STEPPER_SHORT_DAY_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.US)
    private val STEPPER_MONTH_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    private val CSV_AMOUNT_CLEAN_REGEX = Regex("[^0-9.\\-]")

    private val INT_NUMBER_FMT = ThreadLocal.withInitial {
        NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 0
            roundingMode = RoundingMode.HALF_UP
        }
    }
    private val DEC2_NUMBER_FMT = ThreadLocal.withInitial {
        NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
            roundingMode = RoundingMode.HALF_UP
        }
    }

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
        val formatter = when (decimals) {
            0 -> INT_NUMBER_FMT.get()!!
            2 -> DEC2_NUMBER_FMT.get()!!
            else -> NumberFormat.getNumberInstance(Locale.US).apply {
                minimumFractionDigits = decimals
                maximumFractionDigits = decimals
                roundingMode = RoundingMode.HALF_UP
            }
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
            .groupBy { categoriesById[it.categoryId]?.id ?: fallback.id }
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

    fun formatOrdinalDay(day: Int): String {
        val mod100 = day % 100
        val suffix = if (mod100 in 11..13) {
            "th"
        } else {
            when (day % 10) {
                1 -> "st"
                2 -> "nd"
                3 -> "rd"
                else -> "th"
            }
        }
        return "$day$suffix"
    }

    private fun clampedDayOfMonth(ym: YearMonth, desiredDay: Int): LocalDate =
        ym.atDay(desiredDay.coerceIn(1, ym.lengthOfMonth()))

    fun formatCycleRange(start: LocalDate, end: LocalDate): String {
        return if (start.year == end.year && start.month == end.month) {
            "${start.dayOfMonth} – ${end.format(STEPPER_SHORT_DAY_FMT)}"
        } else {
            "${start.format(STEPPER_SHORT_DAY_FMT)} – ${end.format(STEPPER_SHORT_DAY_FMT)}"
        }
    }

    fun budgetCycleRange(
        period: BudgetPeriod,
        cycleAnchor: BudgetCycleAnchor = BudgetCycleAnchor.STARTS_ON,
        cycleDay: Int? = null,
        referenceDate: LocalDate = LocalDate.now(),
        startWeekOnMonday: Boolean = true
    ): Pair<LocalDate, LocalDate> {
        return when (period) {
            BudgetPeriod.WEEKLY -> {
                val defaultIsoDay = when {
                    cycleAnchor == BudgetCycleAnchor.STARTS_ON ->
                        if (startWeekOnMonday) DayOfWeek.MONDAY.value else DayOfWeek.SUNDAY.value
                    else ->
                        if (startWeekOnMonday) DayOfWeek.SUNDAY.value else DayOfWeek.SATURDAY.value
                }
                val dow = DayOfWeek.of((cycleDay ?: defaultIsoDay).coerceIn(1, 7))
                if (cycleAnchor == BudgetCycleAnchor.STARTS_ON) {
                    val start = referenceDate.with(TemporalAdjusters.previousOrSame(dow))
                    start to start.plusDays(6)
                } else {
                    val end = referenceDate.with(TemporalAdjusters.nextOrSame(dow))
                    end.minusDays(6) to end
                }
            }

            BudgetPeriod.MONTHLY -> {
                val defaultMonthDay = if (cycleAnchor == BudgetCycleAnchor.STARTS_ON) 1 else 31
                val desiredDay = (cycleDay ?: defaultMonthDay).coerceIn(1, 31)
                val currentYm = YearMonth.from(referenceDate)

                if (cycleAnchor == BudgetCycleAnchor.STARTS_ON) {
                    val thisMonthStart = clampedDayOfMonth(currentYm, desiredDay)
                    if (!referenceDate.isBefore(thisMonthStart)) {
                        val nextStart = clampedDayOfMonth(currentYm.plusMonths(1), desiredDay)
                        thisMonthStart to nextStart.minusDays(1)
                    } else {
                        val prevStart = clampedDayOfMonth(currentYm.minusMonths(1), desiredDay)
                        prevStart to thisMonthStart.minusDays(1)
                    }
                } else {
                    val thisMonthEnd = clampedDayOfMonth(currentYm, desiredDay)
                    if (!referenceDate.isAfter(thisMonthEnd)) {
                        val prevEnd = clampedDayOfMonth(currentYm.minusMonths(1), desiredDay)
                        prevEnd.plusDays(1) to thisMonthEnd
                    } else {
                        val nextEnd = clampedDayOfMonth(currentYm.plusMonths(1), desiredDay)
                        thisMonthEnd.plusDays(1) to nextEnd
                    }
                }
            }
        }
    }

    fun calculateBudgetStatus(
        budget: Budget,
        allTransactions: List<Transaction>,
        categoriesById: Map<Long, Category>,
        referenceDate: LocalDate = LocalDate.now(),
        startWeekOnMonday: Boolean = true,
        allDebts: List<Debt> = emptyList()
    ): BudgetStatus {
        val (start, end) = budgetCycleRange(
            period = budget.period,
            cycleAnchor = budget.cycleAnchor,
            cycleDay = budget.cycleDay,
            referenceDate = referenceDate,
            startWeekOnMonday = startWeekOnMonday
        )

        val startEpoch = start.toEpochDay()
        val endEpoch = end.toEpochDay()
        val refEpoch = referenceDate.toEpochDay()

        val inCycle = allTransactions
            .asSequence()
            .filter { it.type == TransactionType.EXPENSE }
            .filter { it.dateEpochDay in startEpoch..endEpoch }
            .filter { tx ->
                if (budget.categoryId != null) {
                    tx.categoryId == budget.categoryId
                } else {
                    // Loan transactions are accounted for via unsettled OWED_TO_ME debts below
                    // so lending deducts from budget left and settling adds it back cleanly.
                    categoriesById[tx.categoryId]?.systemKey != Category.SYSTEM_KEY_DEBT
                }
            }
            .toList()
        // Future-dated (scheduled) expenses are reported separately, not as already spent.
        val txSpent = inCycle.filter { it.dateEpochDay <= refEpoch }.sumOf { it.amount }
        val scheduled = inCycle.filter { it.dateEpochDay > refEpoch }.sumOf { it.amount }
        // Unsettled money owed to the user reduces available overall budget until repaid/settled.
        val lentOut = if (budget.categoryId == null) {
            allDebts
                .filter { it.direction == DebtDirection.OWED_TO_ME && !it.isSettled && it.remainingAmount > 0.005 }
                .sumOf { it.remainingAmount }
        } else 0.0
        val spent = txSpent + lentOut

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
            isOverBudget = spent > budget.limitAmount + 0.001,
            cycleStart = start,
            cycleEnd = end,
            cycleRangeLabel = formatCycleRange(start, end),
            scheduled = scheduled,
            lentOut = lentOut
        )
    }

    /** Highest alert level (100, 80 or 50 percent) reached by a budget usage ratio, or null. */
    fun budgetAlertLevel(progressRatio: Float): Int? =
        listOf(100, 80, 50).firstOrNull { progressRatio >= it / 100f - 0.00001f }

    /** Pace of spending vs. elapsed time: drives widget/progress colors. */
    enum class BudgetPace { ON_TRACK, AHEAD, OVER }

    fun budgetPace(status: BudgetStatus): BudgetPace = when {
        status.isOverBudget -> BudgetPace.OVER
        status.progressRatio > status.elapsedPeriodRatio + 0.10f -> BudgetPace.AHEAD
        else -> BudgetPace.ON_TRACK
    }

    fun nextLocalMidnightMillis(nowMillis: Long, zoneId: ZoneId): Long {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        return today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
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

    /**
     * The n-th occurrence (n >= 0) of a series starting at [start]. Always derived from the
     * start date, so monthly series keep their day-of-month (Jan 31 → Feb 28 → Mar 31).
     */
    fun nthOccurrence(start: LocalDate, cycle: RepeatCycle, n: Long): LocalDate? = when (cycle) {
        RepeatCycle.NONE -> if (n == 0L) start else null
        RepeatCycle.DAILY -> start.plusDays(n)
        RepeatCycle.WEEKLY -> start.plusWeeks(n)
        RepeatCycle.MONTHLY -> start.plusMonths(n)
        RepeatCycle.YEARLY -> start.plusYears(n)
    }

    /** Smallest n >= 1 whose occurrence is strictly after [after]. O(1), no iteration from the start. */
    fun firstOccurrenceIndexAfter(start: LocalDate, cycle: RepeatCycle, after: LocalDate): Long? {
        if (cycle == RepeatCycle.NONE) return null
        if (after.isBefore(start)) return 1L
        var n = when (cycle) {
            RepeatCycle.DAILY -> ChronoUnit.DAYS.between(start, after)
            RepeatCycle.WEEKLY -> ChronoUnit.WEEKS.between(start, after)
            RepeatCycle.MONTHLY -> ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(after))
            RepeatCycle.YEARLY -> (after.year - start.year).toLong()
            RepeatCycle.NONE -> 0L
        }.coerceAtLeast(1L)
        // Step back while the previous index is still after `after`, then forward until strictly after.
        while (n > 1 && nthOccurrence(start, cycle, n - 1)!!.isAfter(after)) n--
        while (!nthOccurrence(start, cycle, n)!!.isAfter(after)) n++
        return n
    }

    /** Occurrence dates of [root] in (afterExclusive, untilInclusive]. */
    fun recurringDatesBetween(
        root: Transaction,
        afterExclusive: LocalDate,
        untilInclusive: LocalDate,
        maxCount: Int = 5_000
    ): List<LocalDate> {
        var n = firstOccurrenceIndexAfter(root.localDate, root.repeatCycle, afterExclusive) ?: return emptyList()
        val out = mutableListOf<LocalDate>()
        while (out.size < maxCount) {
            val date = nthOccurrence(root.localDate, root.repeatCycle, n) ?: break
            if (date.isAfter(untilInclusive)) break
            out.add(date)
            n++
        }
        return out
    }

    /**
     * Instances due up to [today] for every recurring root. Generation resumes after the root's
     * [Transaction.lastGeneratedEpochDay] (or, for legacy data, after the latest existing
     * instance), so instances the user deleted are never recreated.
     */
    fun findDueRecurringInstances(
        existingTransactions: List<Transaction>,
        today: LocalDate = LocalDate.now()
    ): List<Transaction> {
        val roots = existingTransactions.filter {
            it.repeatCycle != RepeatCycle.NONE && it.templateId == null
        }
        if (roots.isEmpty()) return emptyList()

        val latestInstanceByRoot = existingTransactions
            .filter { it.templateId != null }
            .groupBy { it.templateId!! }
            .mapValues { (_, list) -> list.maxOf { it.dateEpochDay } }
        val existingKeys = existingTransactions
            .map { (it.templateId ?: it.id) to it.dateEpochDay }
            .toMutableSet()

        val generated = mutableListOf<Transaction>()
        for (root in roots) {
            val resumeAfter = maxOf(
                root.dateEpochDay,
                root.lastGeneratedEpochDay ?: Long.MIN_VALUE,
                latestInstanceByRoot[root.id] ?: Long.MIN_VALUE
            )
            recurringDatesBetween(root, LocalDate.ofEpochDay(resumeAfter), today).forEach { date ->
                val epoch = date.toEpochDay()
                if (existingKeys.add(root.id to epoch)) {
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
                }
            }
        }
        return generated
    }

    /** Next occurrence of [root] strictly after [after], or null for non-recurring rows. */
    fun nextRecurringDate(root: Transaction, after: LocalDate): LocalDate? {
        val n = firstOccurrenceIndexAfter(root.localDate, root.repeatCycle, after) ?: return null
        return nthOccurrence(root.localDate, root.repeatCycle, n)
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
            nextRecurringDate(root, today)?.let { nextDate ->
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
        sb.appendLine(CSV_HEADER)
        transactions
            .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAtMillis })
            .forEach { tx ->
                val catName = categoriesById[tx.categoryId]?.name ?: "Other"
                val repeatText = if (tx.templateId != null) "Auto-Generated" else tx.repeatCycle.shortLabel
                sb.appendLine(
                    "${tx.localDate},${tx.type.label},${csvCell(catName)},${"%.2f".format(Locale.US, tx.amount)},$currencyCode,${csvCell(tx.note)},$repeatText"
                )
            }
        return sb.toString()
    }

    const val CSV_HEADER = "Date,Type,Category,Amount,Currency,Note,Recurring"

    /**
     * Quotes a CSV cell and neutralizes spreadsheet formula injection: cells starting with
     * = + - @ (or tab/CR) get a leading apostrophe so Excel/Sheets treat them as text.
     */
    fun csvCell(value: String): String {
        val safe = if (value.isNotEmpty() && value[0] in "=+-@\t\r") "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }

    /** One parsed row from an imported CSV; category is matched or created by name. */
    data class CsvImportRow(
        val date: LocalDate,
        val type: TransactionType,
        val categoryName: String,
        val amount: Double,
        val note: String
    )

    data class CsvImportResult(val rows: List<CsvImportRow>, val skippedLines: Int)

    /** RFC-4180 style line splitter (handles quoted cells, escaped quotes, embedded commas). */
    fun splitCsvLine(line: String): List<String> {
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                inQuotes && ch == '"' && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> { cells.add(cur.toString()); cur.clear() }
                else -> cur.append(ch)
            }
            i++
        }
        cells.add(cur.toString())
        return cells.map { it.trim() }
    }

    private val IMPORT_DATE_FORMATS = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("M/d/yyyy", Locale.US),
        DateTimeFormatter.ofPattern("d/M/yyyy", Locale.US),
        DateTimeFormatter.ofPattern("yyyy/M/d", Locale.US),
        DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US),
        DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    )

    fun parseImportDate(raw: String): LocalDate? {
        val s = raw.trim().removePrefix("'")
        for (fmt in IMPORT_DATE_FORMATS) {
            runCatching { return LocalDate.parse(s, fmt) }
        }
        return null
    }

    /**
     * Parses a CSV with a header row. Recognized headers (case-insensitive): Date, Type,
     * Category, Amount, Note/Description/Memo. Barya's own export round-trips exactly.
     * Without a Type column, negative amounts are expenses and positive ones income.
     */
    fun parseCsvImport(text: String): CsvImportResult {
        val lines = text.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) return CsvImportResult(emptyList(), 0)
        val header = splitCsvLine(lines.first()).map { it.lowercase(Locale.US).removePrefix("\uFEFF") }
        fun col(vararg names: String) = header.indexOfFirst { it in names }
        val dateCol = col("date")
        val typeCol = col("type")
        val catCol = col("category")
        val amountCol = col("amount")
        val noteCol = col("note", "description", "memo", "notes")
        if (dateCol < 0 || amountCol < 0) return CsvImportResult(emptyList(), lines.size - 1)

        var skipped = 0
        val rows = lines.drop(1).mapNotNull { line ->
            val cells = splitCsvLine(line)
            val date = cells.getOrNull(dateCol)?.let(::parseImportDate)
            val rawAmount = cells.getOrNull(amountCol)
                ?.replace(CSV_AMOUNT_CLEAN_REGEX, "")
                ?.toDoubleOrNull()
            if (date == null || rawAmount == null || rawAmount == 0.0) {
                skipped++
                return@mapNotNull null
            }
            val typeText = cells.getOrNull(typeCol)?.lowercase(Locale.US).orEmpty()
            val type = when {
                typeText.startsWith("inc") -> TransactionType.INCOME
                typeText.startsWith("exp") -> TransactionType.EXPENSE
                rawAmount > 0 && typeCol < 0 -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }
            CsvImportRow(
                date = date,
                type = type,
                categoryName = cells.getOrNull(catCol)?.removePrefix("'")?.ifBlank { null } ?: "Imported",
                amount = abs(rawAmount),
                note = cells.getOrNull(noteCol)?.removePrefix("'").orEmpty()
            )
        }
        return CsvImportResult(rows, skipped)
    }

    fun formatTime12Hour(hour: Int, minute: Int): String {
        val safeH = hour.coerceIn(0, 23)
        val safeM = minute.coerceIn(0, 59)
        val period = if (safeH < 12) "AM" else "PM"
        val displayHour = when {
            safeH == 0 -> 12
            safeH > 12 -> safeH - 12
            else -> safeH
        }
        return "%d:%02d %s".format(Locale.US, displayHour, safeM, period)
    }

    /**
     * Generates a pleasant daytime reminder time between 9:00 AM (09:00) and 8:59 PM (20:59).
     */
    fun generateRandomDaytimeHourMinute(
        random: kotlin.random.Random = kotlin.random.Random.Default
    ): Pair<Int, Int> {
        val hour = random.nextInt(from = 9, until = 21)
        val minute = random.nextInt(from = 0, until = 60)
        return hour to minute
    }

    fun computeNextReminderTriggerMillis(
        nowMillis: Long,
        zoneId: ZoneId,
        hour: Int,
        minute: Int,
        forceTomorrow: Boolean = false
    ): Long {
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val baseDate = if (forceTomorrow) nowZdt.toLocalDate().plusDays(1) else nowZdt.toLocalDate()
        var candidate = baseDate
            .atTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59), 0)
            .atZone(zoneId)

        if (!forceTomorrow && candidate.toInstant().toEpochMilli() <= nowMillis + 5_000L) {
            candidate = candidate.plusDays(1)
        }
        return candidate.toInstant().toEpochMilli()
    }
}
