package com.dime.tracker.data

import android.content.Context
import android.content.SharedPreferences
import com.dime.tracker.model.AppFontChoice
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.LogSummaryMode
import com.dime.tracker.model.NumberEntryMode
import com.dime.tracker.model.PinHasher
import com.dime.tracker.model.ThemeMode
import com.dime.tracker.model.WidgetStyle

/**
 * Single source of truth for the `dime_settings` SharedPreferences keys. The repository,
 * widgets, reminders and backup all go through here instead of re-reading raw keys.
 */
object SettingsStore {
    const val PREFS_NAME = "dime_settings"

    private object K {
        const val CURRENCY = "currency_code"
        const val THEME = "theme_mode"
        const val FONT = "app_font"
        const val ENTRY_MODE = "number_entry_mode"
        const val WEEK_MONDAY = "start_week_monday"
        const val PASSCODE = "passcode"
        const val BIOMETRIC = "biometric_unlock"
        const val AUTO_LOCK = "auto_lock_seconds"
        const val HIDE_WIDGET = "hide_widget_amounts"
        const val WIDGET_BUDGET = "widget_budget_id"
        const val WIDGET_STYLE = "widget_style"
        const val BUDGET_ALERTS = "budget_alerts"
        const val BILL_REMINDERS = "bill_reminders"
        const val DEBT_REMINDERS = "debt_reminders"
        const val SHOW_CENTS = "show_cents"
        const val PLUS_MINUS = "show_plus_minus"
        const val CALCULATOR = "show_calculator"
        const val INCOME = "income_tracking"
        const val UPCOMING = "show_upcoming"
        const val LINE_GRAPH = "show_line_graph"
        const val ANIMATED = "animated_charts"
        const val HAPTICS = "haptics_enabled"
        const val SUMMARY = "log_summary_mode"
        const val REMINDER_ON = "reminder_enabled"
        const val REMINDER_RANDOM = "reminder_random"
        const val REMINDER_HOUR = "reminder_hour"
        const val REMINDER_MINUTE = "reminder_minute"
    }

    // Non-settings state kept in the same file
    const val KEY_PIN_FAILED_ATTEMPTS = "pin_failed_attempts"
    const val KEY_PIN_LOCKOUT_UNTIL = "pin_lockout_until"
    const val KEY_BACKGROUNDED_AT = "backgrounded_at_millis"
    const val KEY_ALERTED_PREFIX = "budget_alert_"

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): AppSettings = load(prefs(context))

    fun load(prefs: SharedPreferences): AppSettings {
        fun <E : Enum<E>> enumPref(key: String, default: E, parse: (String) -> E): E =
            runCatching { parse(prefs.getString(key, default.name) ?: default.name) }.getOrDefault(default)

        // One-time migration: hash a legacy plaintext 4-digit PIN in place.
        var passcode = prefs.getString(K.PASSCODE, "") ?: ""
        if (passcode.isNotEmpty() && !PinHasher.isHashed(passcode)) {
            passcode = PinHasher.hash(passcode)
            prefs.edit().putString(K.PASSCODE, passcode).apply()
        }

        return AppSettings(
            currencyCode = prefs.getString(K.CURRENCY, "PHP") ?: "PHP",
            themeMode = enumPref(K.THEME, ThemeMode.SYSTEM, ThemeMode::valueOf),
            appFont = enumPref(K.FONT, AppFontChoice.ROUNDED, AppFontChoice::valueOf),
            numberEntryMode = enumPref(K.ENTRY_MODE, NumberEntryMode.DECIMAL, NumberEntryMode::valueOf),
            startWeekOnMonday = prefs.getBoolean(K.WEEK_MONDAY, true),
            passcode = passcode,
            biometricUnlock = prefs.getBoolean(K.BIOMETRIC, false),
            autoLockSeconds = prefs.getInt(K.AUTO_LOCK, 30).coerceAtLeast(0),
            hideWidgetAmounts = prefs.getBoolean(K.HIDE_WIDGET, false),
            widgetBudgetId = prefs.getLong(K.WIDGET_BUDGET, -1L).takeIf { it > 0 },
            widgetStyle = enumPref(K.WIDGET_STYLE, WidgetStyle.AUTO, WidgetStyle::valueOf),
            budgetAlerts = prefs.getBoolean(K.BUDGET_ALERTS, true),
            billReminders = prefs.getBoolean(K.BILL_REMINDERS, true),
            debtReminders = prefs.getBoolean(K.DEBT_REMINDERS, true),
            showCents = prefs.getBoolean(K.SHOW_CENTS, true),
            showPlusMinusSign = prefs.getBoolean(K.PLUS_MINUS, true),
            showCalculator = prefs.getBoolean(K.CALCULATOR, true),
            incomeTracking = prefs.getBoolean(K.INCOME, true),
            showUpcomingLogs = prefs.getBoolean(K.UPCOMING, true),
            showLogLineGraph = prefs.getBoolean(K.LINE_GRAPH, false),
            animatedCharts = prefs.getBoolean(K.ANIMATED, true),
            hapticsEnabled = prefs.getBoolean(K.HAPTICS, true),
            logSummaryMode = enumPref(K.SUMMARY, LogSummaryMode.TOTAL_SPENT, LogSummaryMode::valueOf),
            reminderEnabled = prefs.getBoolean(K.REMINDER_ON, false),
            reminderRandomTime = prefs.getBoolean(K.REMINDER_RANDOM, false),
            reminderHour = prefs.getInt(K.REMINDER_HOUR, 20).coerceIn(0, 23),
            reminderMinute = prefs.getInt(K.REMINDER_MINUTE, 0).coerceIn(0, 59)
        )
    }

    fun save(context: Context, s: AppSettings) = save(prefs(context), s)

    fun save(prefs: SharedPreferences, s: AppSettings) {
        prefs.edit()
            .putString(K.CURRENCY, s.currencyCode)
            .putString(K.THEME, s.themeMode.name)
            .putString(K.FONT, s.appFont.name)
            .putString(K.ENTRY_MODE, s.numberEntryMode.name)
            .putBoolean(K.WEEK_MONDAY, s.startWeekOnMonday)
            .putString(K.PASSCODE, s.passcode)
            .putBoolean(K.BIOMETRIC, s.biometricUnlock)
            .putInt(K.AUTO_LOCK, s.autoLockSeconds)
            .putBoolean(K.HIDE_WIDGET, s.hideWidgetAmounts)
            .putLong(K.WIDGET_BUDGET, s.widgetBudgetId ?: -1L)
            .putString(K.WIDGET_STYLE, s.widgetStyle.name)
            .putBoolean(K.BUDGET_ALERTS, s.budgetAlerts)
            .putBoolean(K.BILL_REMINDERS, s.billReminders)
            .putBoolean(K.DEBT_REMINDERS, s.debtReminders)
            .putBoolean(K.SHOW_CENTS, s.showCents)
            .putBoolean(K.PLUS_MINUS, s.showPlusMinusSign)
            .putBoolean(K.CALCULATOR, s.showCalculator)
            .putBoolean(K.INCOME, s.incomeTracking)
            .putBoolean(K.UPCOMING, s.showUpcomingLogs)
            .putBoolean(K.LINE_GRAPH, s.showLogLineGraph)
            .putBoolean(K.ANIMATED, s.animatedCharts)
            .putBoolean(K.HAPTICS, s.hapticsEnabled)
            .putString(K.SUMMARY, s.logSummaryMode.name)
            .putBoolean(K.REMINDER_ON, s.reminderEnabled)
            .putBoolean(K.REMINDER_RANDOM, s.reminderRandomTime)
            .putInt(K.REMINDER_HOUR, s.reminderHour)
            .putInt(K.REMINDER_MINUTE, s.reminderMinute)
            .apply()
    }

    /** Persists only the reminder time (used when random mode rolls tomorrow's time). */
    fun saveReminderTime(context: Context, hour: Int, minute: Int) {
        prefs(context).edit().putInt(K.REMINDER_HOUR, hour).putInt(K.REMINDER_MINUTE, minute).apply()
    }
}
