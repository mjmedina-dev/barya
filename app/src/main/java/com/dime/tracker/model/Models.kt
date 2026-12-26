package com.dime.tracker.model

import androidx.compose.runtime.Immutable
import com.dime.tracker.data.Account
import com.dime.tracker.data.Transfer
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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
    /** Two days of the month, 15 days apart: the 15th and 30th. */
    TWICE_MONTHLY("Repeats Twice a Month", "Twice a Month"),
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
    /** From the overall budget; without one, the Log shows the net total. */
    LEFT_TODAY("Left to spend today", "Left to Spend Today"),
    TOTAL_SPENT("Spent", "Total Spent"),
    TOTAL_INCOME("Earned", "Total Income"),
    NET_TOTAL("Net total", "Net Total")
}

enum class NumberEntryMode(val label: String, val shortLabel: String) {
    DECIMAL("Type 1 (Decimal Point)", "Type 1"),
    CENTS_SHIFT("Type 2 (Shift Cents)", "Type 2")
}

enum class BudgetPeriod(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    /** From one payday to the next, for people paid on two days a month. */
    TWICE_MONTHLY("Twice a Month"),
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
    /** User-picked date range; repeats back-to-back with the same length once it ends. */
    CUSTOM("Date Range")
}

enum class BudgetCycleAnchor(val label: String) {
    STARTS_ON("Starts on"),
    ENDS_ON("Ends on")
}

enum class LaunchShortcutAction {
    OPEN_LOG,
    OPEN_INSIGHTS,
    OPEN_BUDGETS,
    OPEN_SETTINGS,
    NEW_BUDGET,
    ADD_EXPENSE,
    ADD_INCOME;

    companion object {
        const val EXTRA_KEY = "com.barya.tracker.EXTRA_SHORTCUT_ACTION"

        fun fromNameOrNull(value: String?): LaunchShortcutAction? =
            entries.firstOrNull { it.name == value }
    }
}

enum class ThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    PINK("Pink"),
    COASTAL("Coastal"),
    SYSTEM("System")
}

enum class WidgetStyle(val label: String) {
    AUTO("Auto (Nothing Lucent)"),
    LUCENT("Lucent Glass"),
    SOLID("Classic Solid")
}

enum class AppFontChoice(val label: String, val shortLabel: String) {
    ROUNDED("Rounded (Allo)", "Rounded"),
    ATKINSON("Atkinson Hyperlegible", "Atkinson"),
    SYSTEM("System Sans", "System")
}

@Immutable
class CurrencyOption private constructor(val code: String) {
    /** Its sign, or its code before the amount when it has none of its own. */
    val symbol: String = SYMBOLS[code] ?: "$code "

    private val currency = runCatching { java.util.Currency.getInstance(code) }.getOrNull()
    val displayName: String by lazy { currency?.getDisplayName(Locale.US) ?: code }

    /** Amounts are kept in whole cents, so never more than two. */
    val defaultDecimals: Int = currency?.defaultFractionDigits?.takeIf { it >= 0 }?.coerceAtMost(2) ?: 2

    companion object {
        private val SYMBOLS = mapOf(
            "PHP" to "₱", "USD" to "\$", "EUR" to "€", "GBP" to "£", "JPY" to "¥", "KRW" to "₩", "SGD" to "S\$",
            "AUD" to "A\$", "CAD" to "C\$", "NZD" to "NZ\$", "HKD" to "HK\$", "TWD" to "NT\$", "BRL" to "R\$",
            "MXN" to "MX\$", "CNY" to "CN¥", "INR" to "₹", "IDR" to "Rp", "MYR" to "RM", "THB" to "฿", "VND" to "₫",
            "ILS" to "₪", "NGN" to "₦", "UAH" to "₴", "TRY" to "₺", "RUB" to "₽", "KZT" to "₸", "GEL" to "₾",
            "AZN" to "₼", "BDT" to "৳", "PLN" to "zł", "CZK" to "Kč", "HUF" to "Ft", "ZAR" to "R", "CRC" to "₡",
            "PYG" to "₲", "GHS" to "GH₵", "MNT" to "₮", "LAK" to "₭", "KHR" to "៛", "PEN" to "S/"
        )

        /** Dime's currencies (`Currency.currencyCodes`), in its order. */
        val entries: List<CurrencyOption> = (
            "AED AFN ALL AMD ANG AOA ARS AUD AWG AZN BAM BBD BDT BGN BHD BIF BMD BND BOB BOV BRL BSD BTN BWP BYN BZD CAD " +
            "CDF CHE CHF CHW CLF CLP CNY COP COU CRC CUC CUP CVE CZK DJF DKK DOP DZD EGP ERN ETB EUR FJD FKP GBP GEL GHS " +
            "GIP GMD GNF GTQ GYD HKD HNL HRK HTG HUF IDR ILS INR IQD IRR ISK JMD JOD JPY KES KGS KHR KMF KPW KRW KWD KYD " +
            "KZT LAK LBP LKR LRD LSL LTL LVL LYD MAD MDL MGA MKD MMK MNT MOP MUR MVR MWK MXN MXV MYR MZN NAD NGN NIO NOK " +
            "NPR NZD OMR PAB PEN PGK PHP PKR PLN PYG QAR RON RSD RUB RWF SAR SBD SCR SDG SEK SGD SHP SLL SOS SRD SSP STD " +
            "SYP SZL THB TJS TMT TND TOP TRY TTD TWD TZS UAH UGX USD UYU UZS VND VUV WST XAF XAG XAU XBA XBB XCD XDR XFU " +
            "XOF XPD XPF XPT YER ZAR ZMW"
            ).split(" ").map(::CurrencyOption)

        private val byCode = entries.associateBy { it.code }

        val PHP: CurrencyOption = byCode.getValue("PHP")
        val JPY: CurrencyOption = byCode.getValue("JPY")

        fun fromCode(code: String): CurrencyOption = byCode[code.uppercase(Locale.US)] ?: PHP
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
        /** Money kept for someone else (a group fund, collections, a client's money): never the user's spending or income. */
        const val SYSTEM_KEY_HELD = "HELD"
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
    val lastGeneratedEpochDay: Long? = null,
    /** The account the money came out of or went into (from Accounts); null when none was picked. */
    val accountId: Long? = null,
    /** The debt this entry belongs to, and what it is to it; null for any other entry. See [DebtLedger]. */
    val debtId: Long? = null,
    val debtPart: DebtPart? = null,
    /** Shared by a payment and its other side on the managed account it repays. */
    val debtPair: Long? = null,
    /** Recurring roots only: the day the rhythm counts from, when it isn't the entry's own. See [Series]. */
    val repeatFromEpochDay: Long? = null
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
    /** For [BudgetPeriod.WEEKLY]/[BudgetPeriod.MONTHLY]: anchor day. For TWICE_MONTHLY: its first day, 1..15. For CUSTOM: length in days. */
    val cycleDay: Int? = null,
    /** First day of the custom range; for WEEKLY/MONTHLY, the first cycle's start when it was set to begin later. */
    val customStartEpochDay: Long? = null,
    /** Where the budget's money comes from. */
    val source: MoneySource = MoneySource.CASH,
    /** The account (from Accounts) the money comes from, when one is picked. */
    val sourceAccountId: Long? = null
) {
    /** Stored in the source column: "ACCOUNT:<id>", or the kind of money for older budgets. */
    val sourceKey: String get() = sourceAccountId?.let { "ACCOUNT:$it" } ?: source.name

    companion object {
        fun sourceAccountOf(key: String?): Long? = key?.takeIf { it.startsWith("ACCOUNT:") }?.removePrefix("ACCOUNT:")?.toLongOrNull()
        fun sourceOf(key: String?): MoneySource = runCatching { MoneySource.valueOf(key ?: "") }.getOrDefault(MoneySource.CASH)
    }
}

/** Where a budget's money comes from. */
enum class MoneySource(val label: String, val emoji: String) {
    CASH("Cash", "💵"),
    DEBIT_CARD("Debit card", "💳"),
    CREDIT_CARD("Credit card", "💳"),
    E_WALLET("E-wallet", "📱"),
    BANK("Bank", "🏦"),
    SAVINGS("Savings", "🐷")
}

/**
 * How a debt comes back. The newest debt of a series carries it and hands it on to the next one, so changing or deleting
 * an earlier one leaves the series as it is. See [DebtLedger.withRepeat].
 */
@Immutable
data class DebtRepeat(
    val cycle: RepeatCycle,
    /** What each new debt is for, whatever was changed on one of them or added to it. */
    val amount: Double,
    /** The day the rhythm counts from, and the due date that went with it. */
    val fromEpochDay: Long,
    val dueFromEpochDay: Long? = null,
    /** How many steps from there the series has come. */
    val count: Int = 0,
    /** How many more are still to be added; null: no end. */
    val left: Int? = null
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
    val isSettled: Boolean = false,
    /** When settled: what had been paid before the payment that settled it, so reopening goes back to it. */
    val paidBeforeSettle: Double? = null,
    /** The managed account this money was taken from: repayments go back into it. Null for any other debt. */
    val managedAccountId: Long? = null,
    val repeat: DebtRepeat? = null,
    /** One of a repeating series. Often what is due (rent, a share of a bill) rather than money lent out. */
    val inSeries: Boolean = false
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
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val appFont: AppFontChoice = AppFontChoice.ROUNDED,
    val numberEntryMode: NumberEntryMode = NumberEntryMode.DECIMAL,
    val startWeekOnMonday: Boolean = false,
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
    /** A notification when the last backup is a month old. */
    val backupReminder: Boolean = true,
    /** Whether income received in a cycle raises the overall budget's limit. */
    val incomeAddsToBudget: Boolean = false,
    val showPlusMinusSign: Boolean = true,
    val showCalculator: Boolean = true,
    val incomeTracking: Boolean = true,
    val showUpcomingLogs: Boolean = true,
    val animatedCharts: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val logSummaryMode: LogSummaryMode = LogSummaryMode.NET_TOTAL,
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
    /** What is still to come this cycle: entries dated ahead, repeating charges and loans. Not counted as spent. */
    val scheduled: Double = 0.0,
    /** Money lent out (OWED_TO_ME) during this cycle and not yet paid back, deducted from an overall budget. */
    val lentOut: Double = 0.0,
    /** Income received this cycle (excluding loan transfers), when it raises the budget; already included in [limit]. */
    val addedIncome: Double = 0.0,
    /** Its first cycle begins after the reference date, so nothing counts yet. */
    val notStarted: Boolean = false,
    /** What today's share still holds after what was spent today. Below zero when today went over it. */
    val leftToday: Double = 0.0
)

/** Something the user logs again and again, offered for one tap. [amount] is null when it differs every time. */
@Immutable
data class UsualEntry(val note: String, val amount: Double?, val categoryId: Long, val accountId: Long?)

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
        signed: Boolean = false
    ): CurrencyParts {
        // Cents are never rounded away; they're only left out when there are none.
        val hasCents = kotlin.math.round(abs(amount) * 100.0).toLong() % 100L != 0L
        val decimals = if (hasCents) max(2, currency.defaultDecimals) else 0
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

    /** An amount as shown everywhere in the app: cents only when there are some ("₱120", "₱95.50"). */
    fun formatCurrency(
        amount: Double,
        currency: CurrencyOption,
        signed: Boolean = false
    ): String {
        val parts = splitCurrency(amount, currency, signed)
        return parts.prefix + parts.digits
    }

    /**
     * An amount as text for an input field: at most two decimals, no trailing zeros, and never
     * "1.0E7" or "99.89999999999999" (which the fields' own checks would then refuse to edit).
     */
    fun amountInputText(amount: Double): String {
        if (!amount.isFinite()) return ""
        val plain = java.math.BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP).toPlainString()
        return if ('.' in plain) plain.trimEnd('0').trimEnd('.') else plain
    }

    private val WHOLE_PART = Regex("(?<![.,\\d])\\d{4,}")

    /** A typed amount or sum with its thousands marked: "12500.5" as "12,500.5". */
    fun groupThousands(text: String): String =
        text.replace(WHOLE_PART) { it.value.reversed().chunked(3).joinToString(",").reversed() }

    private val AMOUNT_INPUT = Regex("^\\d*[.,]?\\d{0,2}$")
    private val SIGNED_AMOUNT_INPUT = Regex("^-?\\d*[.,]?\\d{0,2}$")

    /** Whether [text] may stand in an amount field: digits, one decimal mark ("." or ","), two decimals at most. */
    fun isAmountInput(text: String, allowNegative: Boolean = false): Boolean =
        text.isEmpty() || text.matches(if (allowNegative) SIGNED_AMOUNT_INPUT else AMOUNT_INPUT)

    /** An amount field's value, with "," read as the decimal mark; null when it isn't a number yet. */
    fun parseAmountInput(text: String): Double? = text.replace(',', '.').toDoubleOrNull()

    /**
     * Whole cents, so stored amounts and balances don't pick up binary noise (0.1 + 0.2 = 0.30000000000000004).
     * Halves round away from zero, as in [amountInputText], so a field and what it saves always agree.
     */
    fun roundToCents(amount: Double): Double =
        if (!amount.isFinite()) amount
        else java.math.BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP).toDouble()

    /**
     * How far each account's balance has moved from its starting balance: income into it minus spending out of it,
     * plus transfers into it minus transfers out of it, counting what is dated [today] or earlier. One pass over
     * each list, for every account at once.
     */
    fun accountNetFlows(
        transactions: List<Transaction>,
        today: LocalDate,
        transfers: List<Transfer> = emptyList()
    ): Map<Long, Double> {
        val todayEpoch = today.toEpochDay()
        val flows = HashMap<Long, Double>()
        for (t in transactions) {
            val id = t.accountId ?: continue
            if (t.dateEpochDay > todayEpoch) continue
            flows[id] = (flows[id] ?: 0.0) + if (t.type == TransactionType.INCOME) t.amount else -t.amount
        }
        for (t in transfers) {
            if (t.dateEpochDay > todayEpoch) continue
            flows[t.fromAccountId] = (flows[t.fromAccountId] ?: 0.0) - t.amount
            flows[t.toAccountId] = (flows[t.toAccountId] ?: 0.0) + t.amount
        }
        return flows
    }

    /**
     * What moves when [requested] is put into a goal holding [saved] (positive) or taken out of it (negative):
     * never more out than it holds. In whole cents.
     */
    fun goalMoneyMove(saved: Double, requested: Double): Double =
        roundToCents(if (requested < 0.0) -minOf(-requested, saved.coerceAtLeast(0.0)) else requested)

    /** Whether an entry is a loan moving in or out ("Debts & Loans"): money changing hands, not spending or income. */
    fun isLoanEntry(tx: Transaction, categoriesById: Map<Long, Category>): Boolean =
        categoriesById[tx.categoryId]?.systemKey == Category.SYSTEM_KEY_DEBT

    /** Accounts left out of totals, budgets and insights (the eye switched off; held money by default). */
    @Volatile
    var hiddenAccountIds: Set<Long> = emptySet()

    /**
     * Whether an entry is the user's own spending or income: not a loan moving, not on a hidden account, and not
     * logged under the held-money category.
     */
    fun isOwnEntry(tx: Transaction, categoriesById: Map<Long, Category>): Boolean {
        if (isBorrowedSpending(tx, categoriesById)) return true
        if (tx.accountId != null && tx.accountId in hiddenAccountIds) return false
        val key = categoriesById[tx.categoryId]?.systemKey
        return key != Category.SYSTEM_KEY_DEBT && key != Category.SYSTEM_KEY_HELD
    }

    /**
     * The user's own spending that a managed account paid for, recorded as a debt to it: it counts in budgets and
     * insights even though that account doesn't. Paying it back is a loan entry, so it counts once.
     */
    fun isBorrowedSpending(tx: Transaction, categoriesById: Map<Long, Category>): Boolean =
        tx.debtPart == DebtPart.ORIGIN && tx.type == TransactionType.EXPENSE && categoriesById[tx.categoryId]?.systemKey == null

    /** The note on a repayment as it arrives in the managed account it's owed to. */
    fun managedRepaymentNote(debt: Debt): String = "Repayment received (${debt.personName})"

    /**
     * The other side of [payment] on a debt to a managed account: what leaves the paying account goes into the managed
     * one, and a payment taken back leaves it again. Null when the debt isn't owed to a managed account, the payment
     * isn't on an account (unless [unlogged] ones count too), or it's on the managed account itself. [categoryId] is
     * for the opposite type.
     */
    fun managedCounterpart(payment: Transaction, debt: Debt, categoryId: Long, unlogged: Boolean = false): Transaction? {
        val managed = debt.managedAccountId ?: return null
        if (debt.direction != DebtDirection.I_OWE || (payment.accountId == null && !unlogged) || payment.accountId == managed) return null
        val repaying = payment.type == TransactionType.EXPENSE
        return payment.copy(
            id = 0L,
            note = if (repaying) managedRepaymentNote(debt) else payment.note,
            categoryId = categoryId,
            type = if (repaying) TransactionType.INCOME else TransactionType.EXPENSE,
            accountId = managed
        )
    }

    /** Whether an account holds money that can run out: credit cards hold debt instead. */
    fun canHoldMoney(account: Account): Boolean = account.type.source != MoneySource.CREDIT_CARD

    /** The starting balance to store so that, with [netFlow] on top, an account shows [shownBalance]. */
    fun startingBalance(shownBalance: Double, netFlow: Double): Double = roundToCents(shownBalance - netFlow)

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
            LogSummaryMode.NET_TOTAL, LogSummaryMode.LEFT_TODAY -> {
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

    /** The first of the two days of a twice-monthly rhythm that [dayOfMonth] is one of. */
    private fun firstOfTwo(dayOfMonth: Int): Int = (if (dayOfMonth > 15) dayOfMonth - 15 else dayOfMonth).coerceIn(1, 15)

    /** The two days of a twice-monthly rhythm by its first one: 15 as "15th & 30th". */
    fun twiceMonthlyLabel(day: Int): String =
        day.coerceIn(1, 15).let { "${formatOrdinalDay(it)} & ${formatOrdinalDay(it + 15)}" }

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
        startWeekOnMonday: Boolean = true,
        customStartEpochDay: Long? = null
    ): Pair<LocalDate, LocalDate> {
        // Before a budget's first day, its cycle is the first one, still to come.
        val firstDay = customStartEpochDay?.let(LocalDate::ofEpochDay)
        if (firstDay != null && referenceDate.isBefore(firstDay)) {
            return budgetCycleRange(period, cycleAnchor, cycleDay, firstDay, startWeekOnMonday, customStartEpochDay)
        }
        return when (period) {
            BudgetPeriod.DAILY -> referenceDate to referenceDate
            BudgetPeriod.YEARLY -> LocalDate.of(referenceDate.year, 1, 1) to LocalDate.of(referenceDate.year, 12, 31)
            BudgetPeriod.CUSTOM -> {
                val length = (cycleDay ?: 30).coerceAtLeast(1).toLong()
                val anchorEpoch = customStartEpochDay ?: referenceDate.toEpochDay()
                val cycles = Math.floorDiv(referenceDate.toEpochDay() - anchorEpoch, length)
                val start = LocalDate.ofEpochDay(anchorEpoch + cycles * length)
                start to start.plusDays(length - 1)
            }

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

            BudgetPeriod.TWICE_MONTHLY -> {
                val day = (cycleDay ?: 15).coerceIn(1, 15)
                val month = YearMonth.from(referenceDate)
                val first = month.atDay(day)
                val second = clampedDayOfMonth(month, day + 15)
                when {
                    referenceDate.isBefore(first) -> clampedDayOfMonth(month.minusMonths(1), day + 15) to first.minusDays(1)
                    referenceDate.isBefore(second) -> first to second.minusDays(1)
                    else -> second to month.plusMonths(1).atDay(day).minusDays(1)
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
        allDebts: List<Debt> = emptyList(),
        incomeAddsToBudget: Boolean = false
    ): BudgetStatus {
        val (start, end) = budgetCycleRange(
            period = budget.period,
            cycleAnchor = budget.cycleAnchor,
            cycleDay = budget.cycleDay,
            referenceDate = referenceDate,
            startWeekOnMonday = startWeekOnMonday,
            customStartEpochDay = budget.customStartEpochDay
        )

        val startEpoch = start.toEpochDay()
        val endEpoch = end.toEpochDay()
        val refEpoch = referenceDate.toEpochDay()

        fun counts(tx: Transaction): Boolean {
            if (tx.type != TransactionType.EXPENSE) return false
            if (budget.sourceAccountId != null && tx.accountId != budget.sourceAccountId) return false
            // Held money and hidden accounts are never the user's spending.
            val key = categoriesById[tx.categoryId]?.systemKey
            if (key == Category.SYSTEM_KEY_HELD) return false
            if (tx.accountId != null && tx.accountId in hiddenAccountIds && !isBorrowedSpending(tx, categoriesById)) return false
            // Loan transactions are accounted for via unsettled OWED_TO_ME debts below
            // so lending deducts from budget left and settling adds it back cleanly.
            return if (budget.categoryId != null) tx.categoryId == budget.categoryId else key != Category.SYSTEM_KEY_DEBT
        }
        var txSpent = 0.0
        var spentToday = 0.0
        // Still to come: entries dated ahead, and the charges repeating ones will log by themselves.
        var coming = 0.0
        for (tx in allTransactions) {
            val inCycle = tx.dateEpochDay in startEpoch..endEpoch
            val repeats = tx.repeatCycle != RepeatCycle.NONE && tx.templateId == null && tx.dateEpochDay <= endEpoch
            if ((!inCycle && !repeats) || !counts(tx)) continue
            if (inCycle) {
                if (tx.dateEpochDay <= refEpoch) txSpent += tx.amount else coming += tx.amount
                if (tx.dateEpochDay == refEpoch) spentToday += tx.amount
            }
            if (repeats) {
                val after = maxOf(refEpoch, startEpoch - 1, tx.lastGeneratedEpochDay ?: Long.MIN_VALUE)
                coming += recurringDatesBetween(tx, LocalDate.ofEpochDay(after), end).size * tx.amount
            }
        }
        // Money lent out during this cycle (up to today, like spending) counts as spent from the overall budget
        // until it's paid back. A loan from an earlier cycle counted in that cycle, so it doesn't lower every
        // cycle after it.
        val lentOut = if (budget.categoryId == null) {
            // A budget on one account counts only what was lent from it.
            val lentFromIt = budget.sourceAccountId?.let { id ->
                allTransactions.mapNotNullTo(HashSet()) { tx -> tx.debtId.takeIf { tx.debtPart == DebtPart.ORIGIN && tx.accountId == id } }
            }
            // One of a repeating series may be what is due rather than money lent: it counts when it was logged leaving.
            val logged by lazy { allTransactions.mapNotNullTo(HashSet()) { tx -> tx.debtId.takeIf { tx.debtPart == DebtPart.ORIGIN } } }
            val lent = allDebts
                .filter { it.direction == DebtDirection.OWED_TO_ME && (lentFromIt == null || it.id in lentFromIt) && (!it.inSeries || it.id in logged) }
            lent.forEach { debt ->
                coming += DebtLedger.repeatDays(debt, after = maxOf(refEpoch, startEpoch - 1), until = endEpoch).size * (debt.repeat?.amount ?: 0.0)
            }
            val unpaid = lent.filter {
                !it.isSettled && it.remainingAmount > 0.005 && it.createdEpochDay in startEpoch..minOf(endEpoch, refEpoch)
            }
            spentToday += unpaid.filter { it.createdEpochDay == refEpoch }.sumOf { it.remainingAmount }
            unpaid.sumOf { it.remainingAmount }
        } else 0.0
        val scheduled = roundToCents(coming)
        val spent = txSpent + lentOut

        // When the user wants it to, income received this cycle tops up the overall budget. Loan transfers are
        // excluded: repayments are already handled by the shrinking lentOut amount above.
        val addedIncome = if (incomeAddsToBudget && budget.categoryId == null) {
            allTransactions
                .asSequence()
                .filter { it.type == TransactionType.INCOME }
                .filter { it.dateEpochDay in startEpoch..min(endEpoch, refEpoch) }
                .filter { budget.sourceAccountId == null || it.accountId == budget.sourceAccountId }
                .filter { isOwnEntry(it, categoriesById) }
                .sumOf { it.amount }
        } else 0.0
        val effectiveLimit = budget.limitAmount + addedIncome

        val remaining = effectiveLimit - spent
        val totalDaysInPeriod = max(1, (endEpoch - startEpoch + 1).toInt())
        val notStarted = referenceDate.isBefore(start)
        val elapsedDays = if (notStarted) 0 else (referenceDate.toEpochDay() - startEpoch + 1).toInt().coerceIn(1, totalDaysInPeriod)
        val elapsedRatio = (elapsedDays.toFloat() / totalDaysInPeriod.toFloat()).coerceIn(0f, 1f)
        val daysLeft = max(1, ChronoUnit.DAYS.between(if (notStarted) start else referenceDate, end).toInt() + 1)
        // What's still to come is set aside first, so a day's share is never money a bill will need.
        val dailySafe = (remaining - scheduled).coerceAtLeast(0.0) / daysLeft
        // Today's share as it stood this morning, less what today took.
        val leftToday = roundToCents((remaining - scheduled + spentToday).coerceAtLeast(0.0) / daysLeft - spentToday)
        val ratio = if (effectiveLimit > 0) (spent / effectiveLimit).toFloat() else 0f

        return BudgetStatus(
            budget = budget,
            category = budget.categoryId?.let { categoriesById[it] },
            spent = spent,
            limit = effectiveLimit,
            remaining = remaining,
            progressRatio = ratio,
            elapsedPeriodRatio = elapsedRatio,
            daysRemainingInPeriod = daysLeft,
            dailySafeAllowance = dailySafe,
            isOverBudget = spent > effectiveLimit + 0.001,
            cycleStart = start,
            cycleEnd = end,
            cycleRangeLabel = formatCycleRange(start, end),
            scheduled = scheduled,
            lentOut = lentOut,
            addedIncome = addedIncome,
            notStarted = notStarted,
            leftToday = leftToday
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
            isSettled = nowSettled,
            // Reopening goes back to what had been paid before this payment settled it.
            paidBeforeSettle = when {
                !nowSettled -> null
                debt.isSettled -> debt.paidBeforeSettle
                else -> debt.paidAmount
            }
        )
    }

    /**
     * What a settled debt counts as paid once reopened: what had been paid before the payment that settled it.
     * A debt settled before that was kept falls back to taking off its settling payment, when that was logged
     * ([loggedSettlingPayment]); with neither, nothing is known, so it starts again from nothing paid. So does one
     * whose earlier payments already covered it (its total was lowered to them), or it would reopen owing nothing.
     */
    fun reopenedPaidAmount(debt: Debt, loggedSettlingPayment: Double?): Double {
        val before = debt.paidBeforeSettle
        return when {
            before != null && before < debt.totalAmount - 0.005 -> before.coerceAtLeast(0.0)
            loggedSettlingPayment != null -> (debt.paidAmount - loggedSettlingPayment).coerceAtLeast(0.0)
            else -> 0.0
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
        RepeatCycle.TWICE_MONTHLY -> if (n == 0L) start else {
            val first = firstOfTwo(start.dayOfMonth)
            val half = n + if (start.dayOfMonth > 15) 1 else 0
            clampedDayOfMonth(YearMonth.from(start).plusMonths(Math.floorDiv(half, 2L)), if (Math.floorMod(half, 2L) == 1L) first + 15 else first)
        }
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
            RepeatCycle.TWICE_MONTHLY -> ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(after)) * 2
            RepeatCycle.MONTHLY -> ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(after))
            RepeatCycle.YEARLY -> (after.year - start.year).toLong()
            RepeatCycle.NONE -> 0L
        }.coerceAtLeast(1L)
        // Step back while the previous index is still after `after`, then forward until strictly after.
        while (n > 1 && nthOccurrence(start, cycle, n - 1)!!.isAfter(after)) n--
        while (!nthOccurrence(start, cycle, n)!!.isAfter(after)) n++
        return n
    }

    /** The day a repeating entry's rhythm counts from. */
    private fun rhythmStart(root: Transaction): LocalDate = LocalDate.ofEpochDay(root.repeatFromEpochDay ?: root.dateEpochDay)

    /** Occurrence dates of [root] in (afterExclusive, untilInclusive], after its own day, which is its first charge. */
    fun recurringDatesBetween(
        root: Transaction,
        afterExclusive: LocalDate,
        untilInclusive: LocalDate,
        maxCount: Int = 5_000
    ): List<LocalDate> {
        val start = rhythmStart(root)
        var n = firstOccurrenceIndexAfter(start, root.repeatCycle, maxOf(afterExclusive, root.localDate)) ?: return emptyList()
        val out = mutableListOf<LocalDate>()
        while (out.size < maxCount) {
            val date = nthOccurrence(start, root.repeatCycle, n) ?: break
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
                            templateId = root.id,
                            accountId = root.accountId
                        )
                    )
                }
            }
        }
        return generated
    }

    /**
     * What saving [tx] writes: the entry itself and, when its series changes, [root], the entry the series repeats
     * from. A generated entry never repeats by itself while its series runs (every charge would come twice): picking
     * another rhythm, or none, changes the series from [today] on. With the series gone or stopped, it starts a new
     * one, also from [today] on, so charges already logged aren't logged again. An entry without an id is one being
     * brought back (Undo), which changes nothing about its series.
     */
    fun repeatEdit(tx: Transaction, root: Transaction?, today: LocalDate): Pair<Transaction, Transaction?> {
        if (tx.templateId == null || tx.id == 0L) return tx to null
        val todayEpoch = today.toEpochDay()
        if (root != null && root.repeatCycle != RepeatCycle.NONE) {
            val entry = tx.copy(repeatCycle = RepeatCycle.NONE, lastGeneratedEpochDay = null)
            if (tx.repeatCycle == root.repeatCycle) return entry to null
            return entry to root.copy(
                repeatCycle = tx.repeatCycle,
                lastGeneratedEpochDay = maxOf(root.lastGeneratedEpochDay ?: root.dateEpochDay, todayEpoch)
            )
        }
        if (tx.repeatCycle == RepeatCycle.NONE) return tx to null
        return tx.copy(templateId = null, lastGeneratedEpochDay = maxOf(tx.dateEpochDay, todayEpoch)) to null
    }

    /** A repeating entry's next charge: its first one after the last that was logged, or [today] onwards. */
    fun nextCharge(root: Transaction, today: LocalDate): LocalDate {
        // One that hasn't started yet is first charged on its own day.
        if (root.dateEpochDay > today.toEpochDay()) return root.localDate
        val after = maxOf(root.lastGeneratedEpochDay ?: root.dateEpochDay, today.toEpochDay() - 1)
        return nextRecurringDate(root, LocalDate.ofEpochDay(after)) ?: root.localDate
    }

    /** How many of a repeating entry's charges fall in [from]..[to]. */
    fun chargesBetween(root: Transaction, from: LocalDate, to: LocalDate): Int {
        val first = if (root.dateEpochDay in from.toEpochDay()..to.toEpochDay()) 1 else 0
        return first + recurringDatesBetween(root, from.minusDays(1), to).size
    }

    /**
     * The likely total by [end]: what's [spent] so far, the day-to-day pace since [trackedFrom] over the days left,
     * and what is already known to be coming (repeating charges and entries dated ahead). Null when there is too
     * little to go on: fewer than three expenses, or no more than two days.
     *
     * @param expenses the period's expenses up to [today]; [all] every entry, without loans.
     */
    fun forecastSpending(
        expenses: List<Transaction>, all: List<Transaction>, trackedFrom: LocalDate, today: LocalDate, end: LocalDate
    ): Double? {
        val elapsed = ChronoUnit.DAYS.between(trackedFrom, today) + 1
        if (expenses.size < 3 || elapsed <= 2) return null
        val daysLeft = max(0L, ChronoUnit.DAYS.between(today, end))
        val dayToDay = expenses.filter { it.templateId == null && it.repeatCycle == RepeatCycle.NONE }.sumOf { it.amount }
        val ahead = today.toEpochDay() + 1..end.toEpochDay()
        val coming = all.filter { it.type == TransactionType.EXPENSE }.sumOf {
            when {
                it.repeatCycle != RepeatCycle.NONE && it.templateId == null ->
                    chargesBetween(it, today.plusDays(1), end) * it.amount
                it.dateEpochDay in ahead -> it.amount
                else -> 0.0
            }
        }
        return expenses.sumOf { it.amount } + dayToDay / elapsed * daysLeft + coming
    }

    /** Next occurrence of [root] strictly after [after], or null for non-recurring rows. */
    fun nextRecurringDate(root: Transaction, after: LocalDate): LocalDate? {
        val start = rhythmStart(root)
        val n = firstOccurrenceIndexAfter(start, root.repeatCycle, maxOf(after, root.localDate)) ?: return null
        return nthOccurrence(start, root.repeatCycle, n)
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

    /** How much an entry says about what the user will log next: less with every fortnight that passes. */
    private fun recency(tx: Transaction, today: Long): Double = 1.0 / (1.0 + (today - tx.dateEpochDay).coerceAtLeast(0L) / 14.0)

    /** Typed in by the user as an everyday entry: not repeated by the app, part of a debt, or on a managed or hidden account. */
    private fun isTyped(tx: Transaction): Boolean = tx.templateId == null && tx.repeatCycle == RepeatCycle.NONE &&
        tx.debtId == null && tx.debtPart == null && (tx.accountId == null || tx.accountId !in hiddenAccountIds)

    /**
     * What the user logs again and again (jeep fare, lunch), likeliest first: what was logged at least twice in three
     * months, the more often, the more lately and the nearer this hour the better.
     */
    fun usualEntries(
        transactions: List<Transaction>, categoriesById: Map<Long, Category>, type: TransactionType,
        nowMillis: Long = System.currentTimeMillis(), limit: Int = 4
    ): List<UsualEntry> {
        val zone = ZoneId.systemDefault()
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val today = now.toLocalDate().toEpochDay()
        val groups = LinkedHashMap<Pair<String, Long>, MutableList<Transaction>>()
        for (tx in transactions) {
            if (tx.type != type || tx.dateEpochDay !in today - 90..today || !isTyped(tx)) continue
            if (categoriesById[tx.categoryId]?.let { it.systemKey == null } != true) continue
            groups.getOrPut(tx.note.trim().lowercase(Locale.ROOT) to tx.categoryId) { mutableListOf() }.add(tx)
        }
        val newestFirst = compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAtMillis }
        return groups.values.filter { it.size >= 2 }.mapNotNull { group ->
            val list = group.sortedWith(newestFirst)
            // The amount goes in too when it's nearly always the same.
            val recent = list.take(6)
            val common = recent.groupingBy { roundToCents(it.amount) }.eachCount().maxByOrNull { it.value }
            val amount = common?.takeIf { it.value >= 2 && it.value * 2 >= recent.size }?.key
            val note = list.first().note.trim()
            // Only a category to pick: no quicker than picking it.
            if (note.isEmpty() && amount == null) return@mapNotNull null
            val score = list.sumOf { tx ->
                val hour = Instant.ofEpochMilli(tx.createdAtMillis).atZone(zone).hour
                val apart = abs(hour - now.hour).let { min(it, 24 - it) }
                recency(tx, today) * (1.0 + (6 - min(apart, 6)) / 4.0)
            }
            score to UsualEntry(note, amount, list.first().categoryId, list.first().accountId)
        }.sortedByDescending { it.first }.take(limit).map { it.second }
    }

    /** The category used most lately for [type], to start a new entry on; null when nothing was logged in two months. */
    fun usualCategoryId(transactions: List<Transaction>, categories: List<Category>, type: TransactionType, today: LocalDate): Long? {
        val day = today.toEpochDay()
        val own = categories.filter { it.type == type && it.systemKey == null }.mapTo(HashSet()) { it.id }
        val scores = HashMap<Long, Double>()
        for (tx in transactions) {
            if (tx.categoryId !in own || tx.dateEpochDay !in day - 60..day || !isTyped(tx)) continue
            scores[tx.categoryId] = (scores[tx.categoryId] ?: 0.0) + recency(tx, day)
        }
        return scores.maxByOrNull { it.value }?.key
    }

    /** The category of the latest entry with exactly this note. */
    fun categoryForNote(note: String, transactions: List<Transaction>, type: TransactionType): Long? {
        val wanted = note.trim()
        if (wanted.isEmpty()) return null
        return transactions.filter { it.type == type && it.debtPart == null && it.note.trim().equals(wanted, ignoreCase = true) }
            .maxWithOrNull(compareBy({ it.dateEpochDay }, { it.createdAtMillis }))?.categoryId
    }

    /** Whether an entry can be logged again as it is. Loans, payments and managed money each have their own place for that. */
    fun canLogAgain(tx: Transaction, categoriesById: Map<Long, Category>): Boolean =
        tx.debtId == null && tx.debtPart == null && categoriesById[tx.categoryId]?.let { it.systemKey == null } == true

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

    /** With [accounts], a last column names each entry's account. */
    fun exportToCsv(
        transactions: List<Transaction>,
        categoriesById: Map<Long, Category>,
        currencyCode: String,
        accounts: List<Account> = emptyList()
    ): String {
        val accountsById = accounts.associateBy { it.id }
        val sb = StringBuilder()
        sb.appendLine(if (accounts.isEmpty()) CSV_HEADER else "$CSV_HEADER,Account")
        transactions
            .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAtMillis })
            .forEach { tx ->
                val catName = categoriesById[tx.categoryId]?.name ?: "Other"
                val repeatText = if (tx.templateId != null) "Auto-Generated" else tx.repeatCycle.shortLabel
                sb.appendLine(
                    "${tx.localDate},${tx.type.label},${csvCell(catName)},${"%.2f".format(Locale.US, tx.amount)},$currencyCode,${csvCell(tx.note)},$repeatText" +
                        if (accounts.isEmpty()) "" else ",${csvCell(accountsById[tx.accountId]?.name.orEmpty())}"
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

    /**
     * Splits CSV text into rows of cells (RFC 4180): a quoted cell may hold commas, doubled quotes and line breaks,
     * so a note written over two lines stays one cell of one row. Rows with nothing but blank cells are dropped.
     */
    fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        fun endRow() {
            row.add(cell.toString())
            cell.clear()
            if (row.any { it.isNotBlank() }) rows.add(row.map { it.replace("\r\n", "\n").trim() })
            row.clear()
        }
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                inQuotes && ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> { row.add(cell.toString()); cell.clear() }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    endRow()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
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
        val rows = parseCsvRows(text)
        if (rows.isEmpty()) return CsvImportResult(emptyList(), 0)
        val header = rows.first().map { it.lowercase(Locale.US).removePrefix("\uFEFF") }
        fun col(vararg names: String) = header.indexOfFirst { it in names }
        val dateCol = col("date")
        val typeCol = col("type")
        val catCol = col("category")
        val amountCol = col("amount")
        val noteCol = col("note", "description", "memo", "notes")
        if (dateCol < 0 || amountCol < 0) return CsvImportResult(emptyList(), rows.size - 1)

        var skipped = 0
        val parsed = rows.drop(1).mapNotNull { cells ->
            val date = cells.getOrNull(dateCol)?.let(::parseImportDate)
            val rawAmount = cells.getOrNull(amountCol)
                ?.replace(CSV_AMOUNT_CLEAN_REGEX, "")
                ?.toDoubleOrNull()
            if (date == null || rawAmount == null || !rawAmount.isFinite() || rawAmount == 0.0) {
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
                amount = roundToCents(abs(rawAmount)),
                note = cells.getOrNull(noteCol)?.removePrefix("'").orEmpty()
            )
        }
        return CsvImportResult(parsed, skipped)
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
