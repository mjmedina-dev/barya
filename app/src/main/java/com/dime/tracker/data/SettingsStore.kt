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
        const val BACKUP_REMINDER = "backup_reminder"
        const val INCOME_TO_BUDGET = "income_adds_to_budget"
        const val PLUS_MINUS = "show_plus_minus"
        const val CALCULATOR = "show_calculator"
        const val INCOME = "income_tracking"
        const val UPCOMING = "show_upcoming"
        const val ANIMATED = "animated_charts"
        const val HAPTICS = "haptics_enabled"
        /** Renamed when Left to Spend Today became the default, so it shows for everyone until they pick another. */
        const val SUMMARY = "log_summary_mode_2"
        const val REMINDER_ON = "reminder_enabled"
        const val REMINDER_RANDOM = "reminder_random"
        const val REMINDER_HOUR = "reminder_hour"
        const val REMINDER_MINUTE = "reminder_minute"
        const val REMINDER_FIRED_ON = "reminder_fired_on"
    }

    // Non-settings state kept in the same file
    const val KEY_PIN_FAILED_ATTEMPTS = "pin_failed_attempts"
    const val KEY_PIN_LOCKOUT_UNTIL = "pin_lockout_until"
    const val KEY_BACKGROUNDED_AT = "backgrounded_at_millis"
    const val KEY_PICKER_GRACE_UNTIL = "picker_grace_until_millis"
    /** When the user last saved a backup, and when they were last reminded to (millis). */
    const val KEY_LAST_BACKUP_AT = "last_backup_at"
    const val KEY_BACKUP_REMINDED_AT = "backup_reminded_at"
    const val KEY_ALERTED_PREFIX = "budget_alert_"
    /** Whether the app has asked to show notifications: only once, when something first needs them. */
    const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { keepTheme(context, it) }

    /**
     * New installs start on Light. Before, the theme was System until one was chosen, so an app that has been used
     * and then updated, with none saved, stays on System.
     */
    private fun keepTheme(context: Context, prefs: SharedPreferences) {
        if (prefs.contains(K.THEME)) return
        val used = prefs.all.isNotEmpty() || com.dime.tracker.ui.screens.WelcomeGate.isDone(context)
        val updated = used && runCatching { context.packageManager.getPackageInfo(context.packageName, 0).let { it.lastUpdateTime > it.firstInstallTime } }.getOrDefault(false)
        prefs.edit().putString(K.THEME, (if (updated) ThemeMode.SYSTEM else ThemeMode.LIGHT).name).apply()
    }

    fun load(context: Context): AppSettings = load(prefs(context))

    /**
     * Hashes a legacy plaintext PIN in place, once. Key stretching makes this slow on purpose, so call it off the
     * main thread. Returns the new hash, or null when there was nothing to do.
     */
    fun migrateLegacyPin(prefs: SharedPreferences): String? {
        val stored = prefs.getString(K.PASSCODE, "") ?: ""
        if (stored.isEmpty() || PinHasher.isHashed(stored)) return null
        val hashed = PinHasher.hash(stored)
        prefs.edit().putString(K.PASSCODE, hashed).apply()
        return hashed
    }

    fun load(prefs: SharedPreferences): AppSettings {
        fun <E : Enum<E>> enumPref(key: String, default: E, parse: (String) -> E): E =
            runCatching { parse(prefs.getString(key, default.name) ?: default.name) }.getOrDefault(default)

        // A PIN an old version saved as typed still unlocks: PinHasher.verify compares it once. The repository hashes it
        // in place with [migrateLegacyPin], off the main thread, since hashing is slow on purpose.
        val passcode = prefs.getString(K.PASSCODE, "") ?: ""

        return AppSettings(
            currencyCode = prefs.getString(K.CURRENCY, "PHP") ?: "PHP",
            themeMode = enumPref(K.THEME, ThemeMode.LIGHT, ThemeMode::valueOf),
            appFont = enumPref(K.FONT, AppFontChoice.ROUNDED, AppFontChoice::valueOf),
            numberEntryMode = enumPref(K.ENTRY_MODE, NumberEntryMode.DECIMAL, NumberEntryMode::valueOf),
            startWeekOnMonday = prefs.getBoolean(K.WEEK_MONDAY, false),
            passcode = passcode,
            biometricUnlock = prefs.getBoolean(K.BIOMETRIC, false),
            autoLockSeconds = prefs.getInt(K.AUTO_LOCK, 30).coerceAtLeast(0),
            hideWidgetAmounts = prefs.getBoolean(K.HIDE_WIDGET, false),
            widgetBudgetId = null, // the widget budget picker was removed; always automatic
            widgetStyle = enumPref(K.WIDGET_STYLE, WidgetStyle.AUTO, WidgetStyle::valueOf),
            budgetAlerts = prefs.getBoolean(K.BUDGET_ALERTS, true),
            billReminders = prefs.getBoolean(K.BILL_REMINDERS, true),
            debtReminders = prefs.getBoolean(K.DEBT_REMINDERS, true),
            backupReminder = prefs.getBoolean(K.BACKUP_REMINDER, true),
            incomeAddsToBudget = prefs.getBoolean(K.INCOME_TO_BUDGET, false),
            showPlusMinusSign = prefs.getBoolean(K.PLUS_MINUS, true),
            showCalculator = prefs.getBoolean(K.CALCULATOR, true),
            incomeTracking = prefs.getBoolean(K.INCOME, true),
            showUpcomingLogs = prefs.getBoolean(K.UPCOMING, true),
            animatedCharts = prefs.getBoolean(K.ANIMATED, true),
            hapticsEnabled = prefs.getBoolean(K.HAPTICS, true),
            logSummaryMode = enumPref(K.SUMMARY, LogSummaryMode.NET_TOTAL, LogSummaryMode::valueOf),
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
            .putBoolean(K.BACKUP_REMINDER, s.backupReminder)
            .putBoolean(K.INCOME_TO_BUDGET, s.incomeAddsToBudget)
            .putBoolean(K.PLUS_MINUS, s.showPlusMinusSign)
            .putBoolean(K.CALCULATOR, s.showCalculator)
            .putBoolean(K.INCOME, s.incomeTracking)
            .putBoolean(K.UPCOMING, s.showUpcomingLogs)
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

    /** The day the daily reminder last fired, so a random time later that day doesn't fire it again. */
    fun reminderFiredOn(context: Context): Long = prefs(context).getLong(K.REMINDER_FIRED_ON, Long.MIN_VALUE)

    fun saveReminderFired(context: Context, epochDay: Long) = prefs(context).edit().putLong(K.REMINDER_FIRED_ON, epochDay).apply()
}
