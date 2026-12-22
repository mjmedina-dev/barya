package com.dime.tracker.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.dime.tracker.R
import com.dime.tracker.data.DimeDatabase
import com.dime.tracker.data.SettingsStore
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Category
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LaunchShortcutAction
import com.dime.tracker.model.ThemeMode
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.model.WidgetStyle
import com.dime.tracker.reminders.BaryaReminderScheduler
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** How much fits: 2x1, 2x2 (and 3x2), or 4x2 and up. */
enum class WidgetSize { TINY, SMALL, WIDE }

fun widgetSizeFor(widthDp: Float, heightDp: Float): WidgetSize = when {
    heightDp < 100f -> WidgetSize.TINY
    widthDp < 230f -> WidgetSize.SMALL
    else -> WidgetSize.WIDE
}

class WidgetPalette(
    @param:DrawableRes val card: Int,
    val text: Int,
    val subtitle: Int,
    val bar: Int,
    val button: Int,
    val onButton: Int
)

/**
 * Renders both home-screen widgets: Today (what was spent today, with Log Expense) and Insights (this week,
 * this month and today, turned by tapping it). [WidgetPainter] draws them, once for each size the launcher may show them at.
 */
object BaryaWidgetUpdater {

    /** Detects Nothing OS 5.0's Lucent frosted-glass theme (`nt_theme_style >= 2`) on Nothing phones. */
    private fun isNothingLucentActive(context: Context): Boolean = runCatching {
        Build.MANUFACTURER.equals("Nothing", ignoreCase = true) &&
            Settings.Secure.getInt(context.contentResolver, "nt_theme_style", 0) >= 2
    }.getOrDefault(false)

    private fun isSystemDark(context: Context) =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /** Widgets follow the app theme (Light / Dark / System / Pink / Coastal) and Nothing OS 5.0 Lucent glass style. */
    private fun palette(context: Context, settings: AppSettings): WidgetPalette {
        val dark = when (settings.themeMode) {
            ThemeMode.LIGHT, ThemeMode.PINK, ThemeMode.COASTAL -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> isSystemDark(context)
        }
        val lucent = when (settings.widgetStyle) {
            WidgetStyle.LUCENT -> true
            WidgetStyle.SOLID -> false
            WidgetStyle.AUTO -> isNothingLucentActive(context)
        }
        if (settings.themeMode == ThemeMode.PINK) {
            return WidgetPalette(
                card = if (lucent) R.drawable.bg_widget_card_lucent_pink else R.drawable.bg_widget_card_pink,
                text = 0xFF3A1424.toInt(),
                subtitle = if (lucent) 0xC83A1424.toInt() else 0xFF8E4A62.toInt(),
                bar = 0xFFD4497D.toInt(),
                button = 0xFFC83B70.toInt(),
                onButton = 0xFFFFFFFF.toInt()
            )
        }
        if (settings.themeMode == ThemeMode.COASTAL) {
            return WidgetPalette(
                card = if (lucent) R.drawable.bg_widget_card_lucent_coastal else R.drawable.bg_widget_card_coastal,
                text = 0xFF213448.toInt(),
                subtitle = if (lucent) 0xC8213448.toInt() else 0xFF4A5D6E.toInt(),
                bar = 0xFF3E6479.toInt(),
                button = 0xFF213448.toInt(),
                onButton = 0xFFFFFFFF.toInt()
            )
        }
        // The app's theme decides light or dark, so colours are read as if the phone were set to it.
        val themed = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        })
        val text = ContextCompat.getColor(themed, R.color.widget_text_primary)
        return WidgetPalette(
            card = when {
                lucent && dark -> R.drawable.bg_widget_card_lucent_dark
                lucent -> R.drawable.bg_widget_card_lucent_light
                dark -> R.drawable.bg_widget_card_dark
                else -> R.drawable.bg_widget_card_light
            },
            text = text,
            subtitle = when {
                lucent && dark -> 0xB8FFFFFF.toInt()
                lucent -> 0xB8121216.toInt()
                else -> ContextCompat.getColor(themed, R.color.widget_subtitle)
            },
            bar = text,
            button = ContextCompat.getColor(themed, R.color.widget_primary_btn_bg),
            onButton = ContextCompat.getColor(themed, R.color.widget_primary_btn_text)
        )
    }

    /** Data the app already holds in memory, so a redraw after a save skips re-reading the database. */
    class Loaded(
        val transactions: List<Transaction>,
        val categories: List<Category>,
        val settings: AppSettings
    )

    /**
     * Redraws every placed widget, or only [onlyIds]. Without [loaded] (widget updates, alarms, boot) it first
     * generates today's recurring entries and reads everything from the database; the app passes [loaded],
     * which already reflects those entries.
     */
    fun updateAllSync(context: Context, onlyIds: IntArray? = null, loaded: Loaded? = null) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        if (onlyIds == null) {
            runCatching { publishPreviews(appContext, manager, loaded?.settings ?: SettingsStore.load(appContext)) }
        }
        fun placed(provider: Class<*>) = manager.getAppWidgetIds(ComponentName(appContext, provider))
            .filter { onlyIds == null || it in onlyIds }
        val todayIds = placed(QuickLogWidgetProvider::class.java)
        val insightIds = placed(InsightsWidgetProvider::class.java)
        if (todayIds.isEmpty() && insightIds.isEmpty()) return

        val today = LocalDate.now()
        val data = if (loaded != null) {
            WidgetData(loaded.settings, palette(appContext, loaded.settings), loaded.transactions, loaded.categories, today)
        } else {
            val db = DimeDatabase.get(appContext)
            // Recurring bills due today must show up even if the app hasn't been opened.
            db.materializeDueRecurring(today)
            val settings = SettingsStore.load(appContext)
            WidgetData(settings, palette(appContext, settings), db.getAllTransactions(), db.getAllCategories(), today)
        }

        todayIds.forEach { id ->
            val views = forSizes(appContext, manager.getAppWidgetOptions(id)) { w, h, n ->
                buildToday(appContext, data, w, h, detailFor(appContext, w, h, n))
            }
            manager.updateAppWidget(id, views)
        }
        insightIds.forEach { id ->
            val views = forSizes(appContext, manager.getAppWidgetOptions(id)) { w, h, n ->
                buildInsights(appContext, data, insightsPeriod(appContext, id), w, h, detailFor(appContext, w, h, n)).apply {
                    setOnClickPendingIntent(android.R.id.background, turnIntent(appContext, id))
                }
            }
            manager.updateAppWidget(id, views)
        }
    }

    /** On Android 12+ one drawing for each size the launcher reports (portrait, landscape), else for the current one. */
    private fun forSizes(context: Context, options: Bundle, build: (w: Float, h: Float, sizes: Int) -> RemoteViews): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sizes = androidx.core.os.BundleCompat.getParcelableArrayList(
                options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java
            )?.filter { it.width > 0f && it.height > 0f }?.distinct()?.take(6)
            if (!sizes.isNullOrEmpty()) return RemoteViews(sizes.associateWith { build(it.width, it.height, sizes.size) })
        }
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val w = options.getInt(
            if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0
        )
        val h = options.getInt(
            if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0
        )
        return if (w > 0 && h > 0) build(w.toFloat(), h.toFloat(), 1) else build(PREVIEW_WIDTH, PREVIEW_HEIGHT, 1)
    }

    /**
     * How finely to draw [count] pictures of [w] by [h] dp: fully, unless together they'd pass what Android lets one
     * widget hold, 1.5 screens of pixels. Past it, the update would be refused.
     */
    private fun detailFor(context: Context, w: Float, h: Float, count: Int): Float {
        val screen = context.resources.displayMetrics
        val allowed = 1.2f * screen.widthPixels * screen.heightPixels
        val wanted = w * h * screen.density * screen.density * count
        return if (wanted <= allowed) 1f else kotlin.math.sqrt(allowed / wanted)
    }

    // ------------------------------------------------------------------ data

    private class WidgetData(
        val settings: AppSettings,
        val palette: WidgetPalette,
        transactions: List<Transaction>,
        categories: List<Category>,
        val today: LocalDate
    ) {
        val categoriesById = categories.associateBy { it.id }

        /** Expenses up to today, without loans moving out, which aren't spending (as in Insights and the Log). */
        val expenses: List<Transaction> = transactions.filter {
            it.type == TransactionType.EXPENSE && it.dateEpochDay <= today.toEpochDay() &&
                DimeAnalytics.isOwnEntry(it, categoriesById)
        }
    }

    // ----------------------------------------------------------------- today

    private fun buildToday(context: Context, d: WidgetData, w: Float, h: Float, detail: Float = 1f): RemoteViews {
        val bought = d.expenses.filter { it.dateEpochDay == d.today.toEpochDay() }.sortedByDescending { it.createdAtMillis }
        val spent = bought.sumOf { it.amount }
        val v = content(context, d, spoken(d, context.getString(R.string.widget_spent_today), spent))
        v.setImageViewBitmap(
            R.id.w_content, WidgetPainter(context, d.settings, d.palette, w, h, detail).today(spent, bought, d.categoriesById)
        )
        v.setOnClickPendingIntent(
            android.R.id.background,
            BaryaReminderScheduler.buildActivityPendingIntent(context, LaunchShortcutAction.OPEN_LOG, 5101)
        )
        val button = when (widgetSizeFor(w, h)) {
            WidgetSize.TINY -> R.id.w_button_tiny
            WidgetSize.SMALL -> R.id.w_button_small
            WidgetSize.WIDE -> R.id.w_button_wide
        }
        v.setViewVisibility(if (button == R.id.w_button_wide) R.id.w_button_wide_row else button, View.VISIBLE)
        v.setOnClickPendingIntent(
            button, BaryaReminderScheduler.buildActivityPendingIntent(context, LaunchShortcutAction.ADD_EXPENSE, 5102)
        )
        return v
    }

    // -------------------------------------------------------------- insights

    /** The pages, in order. Today comes last: the other widget shows it. */
    private val PERIODS = listOf(TimePeriod.WEEK, TimePeriod.MONTH, TimePeriod.TODAY)
    private val NARROW_DAY = DateTimeFormatter.ofPattern("EEEEE", Locale.US)

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("barya_widgets", Context.MODE_PRIVATE)

    private fun insightsPeriod(context: Context, id: Int): TimePeriod =
        PERIODS.getOrElse(prefs(context).getInt("page_$id", 0)) { TimePeriod.WEEK }

    /** Before Android 12: turns an Insights widget to its next period, and around. */
    fun nextPeriod(context: Context, id: Int) {
        val next = (PERIODS.indexOf(insightsPeriod(context, id)) + 1) % PERIODS.size
        prefs(context).edit().putInt("page_$id", next).apply()
        updateAllSync(context, intArrayOf(id))
    }

    fun forget(context: Context, ids: IntArray) {
        prefs(context).edit().apply { ids.forEach { remove("page_$it") } }.apply()
    }

    private fun turnIntent(context: Context, id: Int): PendingIntent = PendingIntent.getBroadcast(
        context, id,
        Intent(context, InsightsWidgetProvider::class.java)
            .setAction(InsightsWidgetProvider.ACTION_NEXT_PERIOD)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** One period; a tap on the widget turns to the next. */
    private fun buildInsights(context: Context, d: WidgetData, period: TimePeriod, w: Float, h: Float, detail: Float = 1f): RemoteViews {
        val (picture, said) = insightsPage(context, d, period, w, h, detail)
        return content(context, d, said).apply { setImageViewBitmap(R.id.w_content, picture) }
    }

    /** A period drawn, and what a screen reader says for it. */
    private fun insightsPage(
        context: Context, d: WidgetData, period: TimePeriod, w: Float, h: Float, detail: Float
    ): Pair<Bitmap, String> {
        val (start, end) = DimeAnalytics.periodRange(period, d.today, d.settings.startWeekOnMonday)!!
        val spending = d.expenses.filter { it.dateEpochDay in start.toEpochDay()..end.toEpochDay() }
        val spent = spending.sumOf { it.amount }
        val byDay = spending.groupBy { it.dateEpochDay }.mapValues { (_, list) -> list.sumOf { it.amount } }
        val bars = if (period == TimePeriod.TODAY) emptyList() else {
            (0..ChronoUnit.DAYS.between(start, end)).map { i ->
                val day = start.plusDays(i)
                WidgetBar(
                    label = when {
                        period == TimePeriod.WEEK -> day.format(NARROW_DAY)
                        i % 7 == 0L -> day.dayOfMonth.toString()
                        else -> ""
                    },
                    value = byDay[day.toEpochDay()] ?: 0.0,
                    isToday = day == d.today,
                    isFuture = day.isAfter(d.today)
                )
            }
        }
        // As in Insights: a day's average counts from the first expense ever logged.
        val since = maxOf(start.toEpochDay(), d.expenses.minOfOrNull { it.dateEpochDay } ?: start.toEpochDay())
        val average = spent / (d.today.toEpochDay() - since + 1).coerceAtLeast(1)
        val picture = WidgetPainter(context, d.settings, d.palette, w, h, detail).insights(
            period.label, PERIODS.indexOf(period), PERIODS.size, spent, average, bars,
            DimeAnalytics.calculateCategoryBreakdown(spending, d.categoriesById, TransactionType.EXPENSE)
        )
        return picture to spoken(d, period.label, spent)
    }

    private fun spoken(d: WidgetData, title: String, spent: Double): String =
        if (d.settings.hideWidgetAmounts) title
        else "$title ${DimeAnalytics.formatCurrency(spent, d.settings.currency)}"

    /** The card a drawing goes on, and what a screen reader says for it ([said]). */
    private fun content(context: Context, d: WidgetData, said: String) =
        RemoteViews(context.packageName, R.layout.widget_content).apply {
            setInt(android.R.id.background, "setBackgroundResource", d.palette.card)
            setContentDescription(R.id.w_content, said)
        }

    // -------------------------------------------------------------- previews

    private const val PREVIEW_WIDTH = 350f
    private const val PREVIEW_HEIGHT = 170f

    /**
     * From Android 15 the widget picker shows these, drawn like the widgets themselves but with made-up entries.
     * The system limits how often they can be set, so only after an install or a change in how widgets look.
     */
    private fun publishPreviews(context: Context, manager: AppWidgetManager, settings: AppSettings) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val look = with(settings) {
            "$installed $themeMode ${isSystemDark(context)} $widgetStyle ${isNothingLucentActive(context)} $appFont $currencyCode"
        }
        if (prefs(context).getString("previews", null) == look) return

        val friday = LocalDate.of(2026, 1, 9)
        val food = Category(1, "Food", "🍔", 0xFFFE724E, TransactionType.EXPENSE)
        val transport = Category(2, "Transport", "🚌", 0xFF279AF4, TransactionType.EXPENSE)
        val coffee = Category(3, "Coffee", "☕", 0xFFB1638B, TransactionType.EXPENSE)
        fun entry(daysAgo: Long, amount: Double, note: String, category: Category, order: Long = 0) = Transaction(
            amount = amount, note = note, categoryId = category.id, type = TransactionType.EXPENSE,
            dateEpochDay = friday.minusDays(daysAgo).toEpochDay(), createdAtMillis = order
        )
        val sample = settings.copy(hideWidgetAmounts = false, startWeekOnMonday = true)
        val entries = listOf(
            entry(0, 120.0, context.getString(R.string.widget_preview_note_3), food, 3),
            entry(0, 13.0, context.getString(R.string.widget_preview_note_2), transport, 2),
            entry(0, 95.0, context.getString(R.string.widget_preview_note_1), coffee, 1),
            entry(1, 310.0, "", food), entry(2, 180.0, "", food), entry(3, 260.0, "", food), entry(4, 145.0, "", food)
        )
        val data = WidgetData(sample, palette(context, sample), entries, listOf(food, transport, coffee), friday)
        val home = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
        val previewDetail = detailFor(context, PREVIEW_WIDTH, PREVIEW_HEIGHT, 1)
        val todaySet = manager.setWidgetPreview(
            ComponentName(context, QuickLogWidgetProvider::class.java), home,
            buildToday(context, data, PREVIEW_WIDTH, PREVIEW_HEIGHT, previewDetail)
        )
        val insightsSet = manager.setWidgetPreview(
            ComponentName(context, InsightsWidgetProvider::class.java), home,
            buildInsights(context, data, TimePeriod.WEEK, PREVIEW_WIDTH, PREVIEW_HEIGHT, previewDetail)
        )
        if (todaySet && insightsSet) prefs(context).edit().putString("previews", look).apply()
    }
}
