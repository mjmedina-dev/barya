package com.dime.tracker.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.LayoutRes
import androidx.core.content.ContextCompat
import com.dime.tracker.R
import com.dime.tracker.data.DimeDatabase
import com.dime.tracker.data.SettingsStore
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetStatus
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LaunchShortcutAction
import com.dime.tracker.model.ThemeMode
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.model.WidgetStyle
import com.dime.tracker.reminders.BaryaReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Renders both home-screen widgets.
 *
 * Size classes (dp): TINY h<100 · SMALL w<230 · FULL w≥230,h<190 · LARGE w≥230,h≥190.
 * On Android 12+ all four are handed to the launcher as a responsive [RemoteViews] map, so it
 * swaps layouts itself while the user resizes. On Android 8–11 the size is read from the
 * widget options bundle (both dimensions, for the current orientation).
 */
object BaryaWidgetUpdater {

    enum class SizeClass(val minWidthDp: Float, val minHeightDp: Float) {
        TINY(110f, 40f),
        SMALL(110f, 100f),
        FULL(230f, 100f),
        LARGE(230f, 190f)
    }

    /** Pure size → class mapping for pre-Android 12 launchers. */
    fun sizeClassFor(widthDp: Int, heightDp: Int): SizeClass = when {
        heightDp in 1 until 100 -> SizeClass.TINY
        widthDp in 1 until 230 -> SizeClass.SMALL
        heightDp >= 190 -> SizeClass.LARGE
        else -> SizeClass.FULL
    }

    private data class Palette(
        @param:DrawableRes val card: Int,
        @param:DrawableRes val primaryPill: Int,
        @param:DrawableRes val secondaryPill: Int,
        val textPrimary: Int,
        val subtitle: Int,
        val onPrimary: Int,
        val secondaryText: Int,
        val income: Int,
        val ahead: Int,
        val over: Int
    )

    /** Detects Nothing OS 5.0's Lucent frosted-glass theme (`nt_theme_style >= 2`). */
    private fun isNothingLucentActive(context: Context): Boolean = runCatching {
        Settings.Secure.getInt(context.contentResolver, "nt_theme_style", 0) >= 2
    }.getOrDefault(false)

    /** Widgets follow the app theme (Light / Dark / System) and Nothing OS 5.0 Lucent glass style. */
    private fun palette(context: Context, settings: AppSettings): Palette {
        val systemDark = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val dark = when (settings.themeMode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> systemDark
        }
        val lucent = when (settings.widgetStyle) {
            WidgetStyle.LUCENT -> true
            WidgetStyle.SOLID -> false
            WidgetStyle.AUTO -> isNothingLucentActive(context)
        }
        val cfg = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        }
        val c = context.createConfigurationContext(cfg)
        fun color(id: Int) = ContextCompat.getColor(c, id)
        return Palette(
            card = when {
                lucent && dark -> R.drawable.bg_widget_card_lucent_dark
                lucent -> R.drawable.bg_widget_card_lucent_light
                dark -> R.drawable.bg_widget_card_dark
                else -> R.drawable.bg_widget_card_light
            },
            primaryPill = when {
                lucent && dark -> R.drawable.bg_widget_pill_lucent_primary_dark
                lucent -> R.drawable.bg_widget_pill_lucent_primary_light
                dark -> R.drawable.bg_widget_pill_primary_dark
                else -> R.drawable.bg_widget_pill_primary_light
            },
            secondaryPill = when {
                lucent && dark -> R.drawable.bg_widget_pill_lucent_secondary_dark
                lucent -> R.drawable.bg_widget_pill_lucent_secondary_light
                dark -> R.drawable.bg_widget_pill_income_dark
                else -> R.drawable.bg_widget_pill_income_light
            },
            textPrimary = color(R.color.widget_text_primary),
            subtitle = when {
                lucent && dark -> 0xD0FFFFFF.toInt()
                lucent -> 0xB8121216.toInt()
                else -> color(R.color.widget_subtitle)
            },
            onPrimary = color(R.color.widget_primary_btn_text),
            secondaryText = if (lucent) color(R.color.widget_text_primary) else color(R.color.widget_secondary_btn_text),
            income = color(R.color.widget_income_accent),
            ahead = color(R.color.widget_pace_ahead),
            over = color(R.color.widget_pace_over)
        )
    }

    fun updateAllAsync(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch { runCatching { updateAllSync(appContext) } }
    }

    /** Re-renders every placed widget. [onlyIds] limits the work to specific widgets (resize). */
    fun updateAllSync(context: Context, onlyIds: IntArray? = null) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val quickIds = manager.getAppWidgetIds(ComponentName(appContext, QuickLogWidgetProvider::class.java))
            .filter { onlyIds == null || it in onlyIds }
        val insightIds = manager.getAppWidgetIds(ComponentName(appContext, InsightsWidgetProvider::class.java))
            .filter { onlyIds == null || it in onlyIds }
        if (quickIds.isEmpty() && insightIds.isEmpty()) return

        val db = DimeDatabase.get(appContext)
        val today = LocalDate.now()
        // Recurring bills due today must show up even if the app hasn't been opened.
        db.materializeDueRecurring(today)

        val settings = SettingsStore.load(appContext)
        val data = WidgetData(
            settings = settings,
            palette = palette(appContext, settings),
            transactions = db.getAllTransactions(),
            categoriesById = db.getAllCategories().associateBy { it.id },
            budgets = db.getAllBudgets(),
            debts = db.getAllDebts(),
            today = today
        )

        quickIds.forEach { id ->
            manager.updateAppWidget(id, responsive(appContext, manager, id) { size -> buildQuickLog(appContext, data, size) })
        }
        insightIds.forEach { id ->
            manager.updateAppWidget(id, responsive(appContext, manager, id) { size -> buildInsights(appContext, data, size) })
        }
    }

    private fun responsive(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        build: (SizeClass) -> RemoteViews
    ): RemoteViews {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RemoteViews(SizeClass.entries.associate { SizeF(it.minWidthDp, it.minHeightDp) to build(it) })
        } else {
            build(legacySizeClass(context, manager.getAppWidgetOptions(appWidgetId)))
        }
    }

    private fun legacySizeClass(context: Context, options: Bundle): SizeClass {
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val w = options.getInt(
            if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0
        )
        val h = options.getInt(
            if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0
        )
        if (w == 0 && h == 0) return SizeClass.FULL
        return sizeClassFor(w, h)
    }

    // ------------------------------------------------------------------ data

    private class WidgetData(
        val settings: AppSettings,
        val palette: Palette,
        val transactions: List<Transaction>,
        val categoriesById: Map<Long, Category>,
        val budgets: List<Budget>,
        val debts: List<Debt>,
        val today: LocalDate
    ) {
        val currency = settings.currency
        val hidden = settings.hideWidgetAmounts
        val pastTx: List<Transaction> by lazy { transactions.filter { it.dateEpochDay <= today.toEpochDay() } }

        val selectedBudget: Budget? by lazy {
            budgets.firstOrNull { it.id == settings.widgetBudgetId }
                ?: budgets.firstOrNull { it.categoryId == null }
                ?: budgets.firstOrNull()
        }
        val budgetStatus: BudgetStatus? by lazy {
            selectedBudget?.let {
                DimeAnalytics.calculateBudgetStatus(
                    it, transactions, categoriesById, today, settings.startWeekOnMonday, debts
                )
            }
        }
        val monthTx: List<Transaction> by lazy {
            DimeAnalytics.filterByPeriod(pastTx, TimePeriod.MONTH, today, settings.startWeekOnMonday)
        }
        val monthExpenseBreakdown by lazy {
            DimeAnalytics.calculateCategoryBreakdown(monthTx, categoriesById, TransactionType.EXPENSE)
        }

        fun money(amount: Double, showCents: Boolean = settings.showCents, signed: Boolean = false): String =
            DimeAnalytics.formatCurrency(amount, currency, showCents, signed)
    }

    // ------------------------------------------------------------- quick log

    @LayoutRes
    private fun quickLayout(size: SizeClass) = when (size) {
        SizeClass.TINY -> R.layout.widget_quick_log_tiny
        SizeClass.SMALL -> R.layout.widget_quick_log_small
        SizeClass.FULL -> R.layout.widget_quick_log
        SizeClass.LARGE -> R.layout.widget_quick_log_large
    }

    private fun buildQuickLog(context: Context, d: WidgetData, size: SizeClass): RemoteViews {
        val p = d.palette
        val v = RemoteViews(context.packageName, quickLayout(size))
        v.setInt(android.R.id.background, "setBackgroundResource", p.card)
        v.tint(p.subtitle, R.id.ql_label)
        v.tint(p.textPrimary, R.id.ql_amount)

        val todayEpoch = d.today.toEpochDay()
        val todaySpent = d.pastTx
            .filter { it.dateEpochDay == todayEpoch && it.type == TransactionType.EXPENSE }
            .sumOf { it.amount }
        v.setTextViewText(R.id.ql_amount, if (d.hidden) context.getString(R.string.widget_hidden_amount) else d.money(todaySpent))

        v.click(context, android.R.id.background, LaunchShortcutAction.OPEN_LOG, 5101)
        if (size == SizeClass.TINY) {
            v.setInt(R.id.ql_btn_add, "setBackgroundResource", p.primaryPill)
            v.setInt(R.id.ql_btn_add, "setColorFilter", p.onPrimary)
            v.click(context, R.id.ql_btn_add, LaunchShortcutAction.ADD_EXPENSE, 5104)
            return v
        }

        v.setInt(R.id.ql_btn_expense, "setBackgroundResource", p.primaryPill)
        v.setInt(R.id.ql_btn_income, "setBackgroundResource", p.secondaryPill)
        v.tint(p.onPrimary, R.id.ql_btn_expense)
        v.tint(p.secondaryText, R.id.ql_btn_income)
        v.setViewVisibility(R.id.ql_btn_income, if (d.settings.incomeTracking) View.VISIBLE else View.GONE)
        v.click(context, R.id.ql_btn_expense, LaunchShortcutAction.ADD_EXPENSE, 5102)
        v.click(context, R.id.ql_btn_income, LaunchShortcutAction.ADD_INCOME, 5103)

        val rowCount = when (size) {
            SizeClass.FULL -> 3
            SizeClass.LARGE -> 5
            else -> 0
        }
        if (rowCount == 0) return v

        v.tint(p.subtitle, R.id.ql_recent_title, R.id.ql_recent_empty)
        val recent = if (d.hidden) emptyList() else d.pastTx.take(rowCount)
        for (i in 0 until rowCount) {
            val ids = QL_ROWS[i]
            val tx = recent.getOrNull(i)
            v.setViewVisibility(ids.container, if (tx != null) View.VISIBLE else View.GONE)
            if (tx == null) continue
            val cat = d.categoriesById[tx.categoryId]
            val label = tx.note.ifBlank { cat?.name ?: "—" }
            v.setTextViewText(ids.emoji, cat?.emoji ?: "•")
            v.setTextViewText(ids.name, labelWithDate(context, label, tx.localDate, d.today, p.subtitle))
            v.setTextColor(ids.name, p.textPrimary)
            val isIncome = tx.type == TransactionType.INCOME
            v.setTextViewText(ids.amount, d.money(tx.amount, signed = isIncome))
            v.setTextColor(ids.amount, if (isIncome) p.income else p.textPrimary)
        }
        v.setViewVisibility(
            R.id.ql_recent_empty,
            if (recent.isEmpty() && !d.hidden) View.VISIBLE else View.GONE
        )
        return v
    }

    // -------------------------------------------------------------- insights

    @LayoutRes
    private fun insightsLayout(size: SizeClass) = when (size) {
        SizeClass.TINY -> R.layout.widget_insights_tiny
        SizeClass.SMALL -> R.layout.widget_insights_small
        SizeClass.FULL -> R.layout.widget_insights
        SizeClass.LARGE -> R.layout.widget_insights_large
    }

    private fun buildInsights(context: Context, d: WidgetData, size: SizeClass): RemoteViews {
        val p = d.palette
        val v = RemoteViews(context.packageName, insightsLayout(size))
        v.setInt(android.R.id.background, "setBackgroundResource", p.card)
        v.setInt(R.id.in_btn_add, "setBackgroundResource", p.primaryPill)
        v.setInt(R.id.in_btn_add_round, "setBackgroundResource", p.primaryPill)
        v.setInt(R.id.in_btn_add_round, "setColorFilter", p.onPrimary)
        v.tint(p.subtitle, R.id.in_heading, R.id.in_subline, R.id.in_extra, R.id.in_cat_title)
        v.tint(p.textPrimary, R.id.in_hero)
        v.tint(p.onPrimary, R.id.in_btn_add)

        val monthName = d.today.month.getDisplayName(TextStyle.FULL, Locale.getDefault()).uppercase(Locale.getDefault())
        v.setTextViewText(
            R.id.in_heading,
            if (size == SizeClass.FULL || size == SizeClass.LARGE) context.getString(R.string.widget_month_insights, monthName)
            else monthName
        )

        val monthSpent = d.monthTx.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        val monthIncome = d.monthTx.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val status = d.budgetStatus
        val hiddenText = context.getString(R.string.widget_hidden_amount)

        // Hero + progress
        if (d.hidden) {
            v.setTextViewText(R.id.in_hero, hiddenText)
            showProgress(v, null, 0)
            v.setViewVisibility(R.id.in_subline, View.GONE)
            v.setViewVisibility(R.id.in_extra, View.GONE)
        } else if (status != null) {
            val rem = d.money(abs(status.remaining))
            v.setTextViewText(
                R.id.in_hero,
                context.getString(if (status.isOverBudget) R.string.widget_over_suffix else R.string.widget_left_suffix, rem)
            )
            val pace = DimeAnalytics.budgetPace(status)
            v.setTextColor(R.id.in_hero, if (pace == DimeAnalytics.BudgetPace.OVER) p.over else p.textPrimary)
            showProgress(v, pace, (status.progressRatio * 100f).roundToInt().coerceIn(0, 100))

            val title = status.category?.name ?: context.getString(R.string.budget_overall)
            val sub = if (status.isOverBudget) {
                context.getString(
                    R.string.widget_budget_over_line, title,
                    d.money(status.spent, showCents = false), d.money(status.limit, showCents = false),
                    status.daysRemainingInPeriod
                )
            } else {
                context.getString(
                    R.string.widget_budget_safe_line, title,
                    d.money(status.dailySafeAllowance, showCents = false), status.daysRemainingInPeriod
                )
            }
            v.setTextViewText(R.id.in_subline, sub)
            v.setViewVisibility(R.id.in_subline, View.VISIBLE)
        } else {
            v.setTextViewText(R.id.in_hero, context.getString(R.string.widget_spent_suffix, d.money(monthSpent)))
            showProgress(v, null, 0)
            v.setTextViewText(R.id.in_subline, context.getString(R.string.widget_set_budget_hint))
            v.setViewVisibility(R.id.in_subline, View.VISIBLE)
        }

        // Earned / net line (large only; also used as the FULL subline when there's no budget)
        if (!d.hidden && d.settings.incomeTracking && monthIncome > 0.0) {
            val net = monthIncome - monthSpent
            val line = context.getString(
                R.string.widget_earned_net_line,
                d.money(monthIncome, showCents = false, signed = true),
                d.money(net, showCents = false, signed = net >= 0.0)
            )
            v.setTextViewText(R.id.in_extra, line)
            v.setViewVisibility(R.id.in_extra, View.VISIBLE)
            if (status == null) v.setTextViewText(R.id.in_subline, line)
        } else {
            v.setViewVisibility(R.id.in_extra, View.GONE)
        }

        // Top categories
        val catCount = when (size) {
            SizeClass.FULL -> 3
            SizeClass.LARGE -> 5
            else -> 0
        }
        if (catCount > 0) {
            val breakdown = d.monthExpenseBreakdown.take(catCount)
            for (i in 0 until catCount) {
                val ids = IN_CATS[i]
                val item = breakdown.getOrNull(i)
                val showEmptyRow = i == 0 && breakdown.isEmpty()
                v.setViewVisibility(ids.container, if (item != null || showEmptyRow) View.VISIBLE else View.GONE)
                if (showEmptyRow) {
                    v.setTextViewText(ids.emoji, "")
                    v.setTextViewText(ids.name, context.getString(R.string.widget_no_expenses))
                    v.setTextColor(ids.name, p.subtitle)
                    v.setTextViewText(ids.amount, "")
                    continue
                }
                if (item == null) continue
                v.setTextViewText(ids.emoji, item.category.emoji)
                v.setTextViewText(ids.name, item.category.name)
                v.setTextColor(ids.name, p.textPrimary)
                v.setTextViewText(
                    ids.amount,
                    if (d.hidden) "${item.percentage.roundToInt()}%"
                    else DimeAnalytics.formatCurrency(item.totalAmount, d.currency, showCents = false)
                )
                v.setTextColor(ids.amount, p.textPrimary)
            }
        }

        v.click(context, android.R.id.background, LaunchShortcutAction.OPEN_INSIGHTS, 5201)
        v.click(context, R.id.in_btn_add, LaunchShortcutAction.ADD_EXPENSE, 5202)
        v.click(context, R.id.in_btn_add_round, LaunchShortcutAction.ADD_EXPENSE, 5203)
        return v
    }

    private fun showProgress(v: RemoteViews, pace: DimeAnalytics.BudgetPace?, pct: Int) {
        val bars = mapOf(
            DimeAnalytics.BudgetPace.ON_TRACK to R.id.in_progress,
            DimeAnalytics.BudgetPace.AHEAD to R.id.in_progress_ahead,
            DimeAnalytics.BudgetPace.OVER to R.id.in_progress_over
        )
        bars.forEach { (barPace, id) ->
            val visible = barPace == pace
            v.setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)
            if (visible) v.setProgressBar(id, 100, if (pace == DimeAnalytics.BudgetPace.OVER) 100 else pct, false)
        }
    }

    // ---------------------------------------------------------------- helpers

    private data class RowIds(val container: Int, val emoji: Int, val name: Int, val amount: Int)

    private val QL_ROWS = listOf(
        RowIds(R.id.ql_row_1, R.id.ql_row_1_emoji, R.id.ql_row_1_name, R.id.ql_row_1_amount),
        RowIds(R.id.ql_row_2, R.id.ql_row_2_emoji, R.id.ql_row_2_name, R.id.ql_row_2_amount),
        RowIds(R.id.ql_row_3, R.id.ql_row_3_emoji, R.id.ql_row_3_name, R.id.ql_row_3_amount),
        RowIds(R.id.ql_row_4, R.id.ql_row_4_emoji, R.id.ql_row_4_name, R.id.ql_row_4_amount),
        RowIds(R.id.ql_row_5, R.id.ql_row_5_emoji, R.id.ql_row_5_name, R.id.ql_row_5_amount)
    )

    private val IN_CATS = listOf(
        RowIds(R.id.in_cat_1, R.id.in_cat_1_emoji, R.id.in_cat_1_name, R.id.in_cat_1_amount),
        RowIds(R.id.in_cat_2, R.id.in_cat_2_emoji, R.id.in_cat_2_name, R.id.in_cat_2_amount),
        RowIds(R.id.in_cat_3, R.id.in_cat_3_emoji, R.id.in_cat_3_name, R.id.in_cat_3_amount),
        RowIds(R.id.in_cat_4, R.id.in_cat_4_emoji, R.id.in_cat_4_name, R.id.in_cat_4_amount),
        RowIds(R.id.in_cat_5, R.id.in_cat_5_emoji, R.id.in_cat_5_name, R.id.in_cat_5_amount)
    )

    private val SHORT_DATE = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

    /** "Coffee · Today" with the date part dimmed and slightly smaller. */
    private fun labelWithDate(context: Context, label: String, date: LocalDate, today: LocalDate, dimColor: Int): CharSequence {
        val dateText = when (date) {
            today -> context.getString(R.string.widget_today)
            today.minusDays(1) -> context.getString(R.string.widget_yesterday)
            else -> date.format(SHORT_DATE)
        }
        return SpannableStringBuilder(label).apply {
            val start = length
            append("  ·  ").append(dateText)
            setSpan(ForegroundColorSpan(dimColor), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(RelativeSizeSpan(0.85f), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun RemoteViews.tint(color: Int, vararg ids: Int) {
        ids.forEach { setTextColor(it, color) }
    }

    private fun RemoteViews.click(context: Context, viewId: Int, action: LaunchShortcutAction, requestCode: Int) {
        setOnClickPendingIntent(viewId, BaryaReminderScheduler.buildActivityPendingIntent(context, action, requestCode))
    }
}
