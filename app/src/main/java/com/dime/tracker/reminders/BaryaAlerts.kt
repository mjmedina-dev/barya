package com.dime.tracker.reminders

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dime.tracker.R
import com.dime.tracker.data.AutoBackup
import com.dime.tracker.data.DimeDatabase
import com.dime.tracker.data.SettingsStore
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LaunchShortcutAction
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** Builds and posts every notification the app shows. */
object BaryaAlerts {

    private val START_DATE = java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.US)
    private const val ID_CHECK_IN = 4101
    private const val ID_BUDGET_ALERT_BASE = 10_000 // Clear of the ids below, however many budgets there have been.
    private const val ID_BILLS = 4401
    private const val ID_DEBTS = 4402
    private const val ID_BACKUP = 4403
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000
    private const val WEEK_MILLIS = 7L * DAY_MILLIS
    private const val BACKUP_EVERY_MILLIS = 30L * DAY_MILLIS

    // ------------------------------------------------------------- budget alerts

    /**
     * Posts a notification when a budget first reaches 50%, 80% or 100% in its current cycle.
     * The highest level already announced is remembered per budget *and* cycle, so editing a
     * transaction back and forth never repeats an alert, and a new cycle starts fresh.
     */
    fun checkBudgetThresholds(
        context: Context,
        settings: AppSettings,
        budgets: List<Budget>,
        transactions: List<Transaction>,
        categoriesById: Map<Long, Category>,
        today: LocalDate = LocalDate.now(),
        debts: List<Debt> = emptyList()
    ) {
        if (!settings.budgetAlerts || budgets.isEmpty() || !BaryaReminderScheduler.hasNotificationPermission(context)) return
        val prefs = SettingsStore.prefs(context)
        budgets.forEach { budget ->
            val status = DimeAnalytics.calculateBudgetStatus(
                budget, transactions, categoriesById, today, settings.startWeekOnMonday, debts,
                settings.incomeAddsToBudget
            )
            val level = DimeAnalytics.budgetAlertLevel(status.progressRatio) ?: return@forEach
            val key = "${SettingsStore.KEY_ALERTED_PREFIX}${budget.id}_${status.cycleStart.toEpochDay()}"
            if (level <= prefs.getInt(key, 0)) return@forEach
            prefs.edit().putInt(key, level).apply()

            val name = status.category?.let { "${it.emoji} ${it.name}" }
                ?: context.getString(R.string.budget_overall)
            val currency = settings.currency
            val title = if (level >= 100) {
                context.getString(R.string.alert_budget_over_title, name)
            } else {
                context.getString(R.string.alert_budget_pct_title, name, level)
            }
            val body = if (status.isOverBudget) {
                context.getString(
                    R.string.alert_budget_over_body,
                    DimeAnalytics.formatCurrency(abs(status.remaining), currency),
                    status.cycleRangeLabel
                )
            } else {
                context.getString(
                    R.string.alert_budget_left_body,
                    DimeAnalytics.formatCurrency(status.remaining, currency),
                    DimeAnalytics.formatCurrency(status.dailySafeAllowance, currency),
                    status.daysRemainingInPeriod
                )
            }
            post(
                context, BaryaReminderScheduler.CHANNEL_ALERTS,
                ID_BUDGET_ALERT_BASE + (budget.id % 1000).toInt(),
                title, body, LaunchShortcutAction.OPEN_BUDGETS, requestCode = 4310,
                privateLockScreen = settings.hasPasscode || settings.hideWidgetAmounts
            )
        }
    }

    /** The same, from what's saved: for bills that were logged by themselves while the app was closed. */
    fun checkBudgetThresholds(context: Context) {
        val settings = SettingsStore.load(context)
        if (!settings.budgetAlerts) return
        val db = DimeDatabase.get(context)
        checkBudgetThresholds(
            context, settings, db.getAllBudgets(), db.getAllTransactions(),
            db.getAllCategories().associateBy { it.id }, debts = db.getAllDebts()
        )
    }

    /** Once a month for manual backups, or once a week when automatic backup has been failing for over a day. */
    fun postBackupReminder(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        if (!SettingsStore.load(context).backupReminder || !BaryaReminderScheduler.hasNotificationPermission(context)) return
        val prefs = SettingsStore.prefs(context)
        val failedSince = AutoBackup.failedSince(context)
        if (failedSince != null) {
            if (nowMillis - failedSince >= DAY_MILLIS &&
                nowMillis - prefs.getLong(AutoBackup.KEY_TOLD_AT, 0L) >= WEEK_MILLIS
            ) {
                prefs.edit().putLong(AutoBackup.KEY_TOLD_AT, nowMillis).apply()
                post(
                    context, BaryaReminderScheduler.CHANNEL_REMINDERS, ID_BACKUP,
                    context.getString(R.string.auto_backup_failed_title),
                    context.getString(R.string.auto_backup_failed_body),
                    LaunchShortcutAction.OPEN_SETTINGS, requestCode = 4430
                )
            }
            return
        }
        if (AutoBackup.state(context).isOn) return
        val last = maxOf(
            prefs.getLong(SettingsStore.KEY_LAST_BACKUP_AT, 0L), prefs.getLong(SettingsStore.KEY_BACKUP_REMINDED_AT, 0L)
        )
        // The month starts counting the first time around.
        if (last != 0L && nowMillis - last < BACKUP_EVERY_MILLIS) return
        prefs.edit().putLong(SettingsStore.KEY_BACKUP_REMINDED_AT, nowMillis).apply()
        if (last == 0L || DimeDatabase.get(context).getAllTransactions().isEmpty()) return
        post(
            context, BaryaReminderScheduler.CHANNEL_REMINDERS, ID_BACKUP,
            context.getString(R.string.backup_reminder_title), context.getString(R.string.backup_reminder_body),
            LaunchShortcutAction.OPEN_SETTINGS, requestCode = 4430
        )
    }

    fun clearAlertState(context: Context) {
        val prefs = SettingsStore.prefs(context)
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(SettingsStore.KEY_ALERTED_PREFIX) }.forEach(editor::remove)
        editor.apply()
    }

    // ------------------------------------------------------------ daily check-in

    @SuppressLint("MissingPermission")
    fun postBudgetCheckIn(context: Context): Boolean {
        val settings = SettingsStore.load(context)
        val db = DimeDatabase.get(context)
        val budgets = db.getAllBudgets()
        val categoriesById = db.getAllCategories().associateBy { it.id }
        val transactions = db.getAllTransactions()
        val debts = db.getAllDebts()
        val currency = settings.currency

        val today = LocalDate.now()
        val todayEpoch = today.toEpochDay()
        val zone = ZoneId.systemDefault()
        val dayStartMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val nextDayStartMillis = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val loggedToday = transactions.count {
            it.templateId == null && it.dateEpochDay == todayEpoch &&
                it.createdAtMillis in dayStartMillis until nextDayStartMillis
        }
        val loggedLine = if (loggedToday == 0) {
            context.getString(R.string.checkin_logged_none)
        } else {
            context.getString(R.string.checkin_logged_count, loggedToday)
        }

        val (title, body, tapAction) = if (budgets.isEmpty()) {
            Triple(
                context.getString(R.string.checkin_no_budget_title),
                context.getString(R.string.checkin_no_budget_body),
                LaunchShortcutAction.NEW_BUDGET
            )
        } else {
            val primary = budgets.firstOrNull { it.id == settings.widgetBudgetId }
                ?: budgets.firstOrNull { it.categoryId == null } ?: budgets.first()
            val status = DimeAnalytics.calculateBudgetStatus(
                primary, transactions, categoriesById, today, settings.startWeekOnMonday, debts,
                settings.incomeAddsToBudget
            )
            val budgetName = status.category?.name ?: context.getString(R.string.budget_overall)
            val rem = DimeAnalytics.formatCurrency(abs(status.remaining), currency)
            val msg = if (status.notStarted) {
                context.getString(R.string.checkin_starts_body, budgetName, status.cycleStart.format(START_DATE))
            } else if (status.isOverBudget) {
                context.getString(R.string.checkin_over_body, budgetName, rem, status.cycleRangeLabel)
            } else if (primary.categoryId == null) {
                val leftToday = DimeAnalytics.roundToCents(status.leftToday)
                val todayText = if (leftToday < 0.0) {
                    context.getString(R.string.checkin_over_today, DimeAnalytics.formatCurrency(abs(leftToday), currency))
                } else {
                    context.getString(R.string.checkin_left_today, DimeAnalytics.formatCurrency(leftToday, currency))
                }
                "$todayText. $loggedLine"
            } else {
                context.getString(
                    R.string.checkin_left_body, rem, budgetName,
                    DimeAnalytics.formatCurrency(status.dailySafeAllowance, currency),
                    status.daysRemainingInPeriod,
                    loggedLine
                )
            }
            Triple(context.getString(R.string.checkin_title), msg, LaunchShortcutAction.OPEN_BUDGETS)
        }

        if (!BaryaReminderScheduler.hasNotificationPermission(context)) return false
        BaryaReminderScheduler.ensureChannels(context)
        val privateLockScreen = settings.hasPasscode || settings.hideWidgetAmounts
        val notification = baseBuilder(context, BaryaReminderScheduler.CHANNEL_REMINDERS, title, body, privateLockScreen)
            .setContentIntent(BaryaReminderScheduler.buildActivityPendingIntent(context, tapAction, 4201))
            .addAction(
                0,
                context.getString(if (budgets.isEmpty()) R.string.action_set_budget else R.string.action_edit_budget),
                BaryaReminderScheduler.buildActivityPendingIntent(
                    context,
                    if (budgets.isEmpty()) LaunchShortcutAction.NEW_BUDGET else LaunchShortcutAction.OPEN_BUDGETS,
                    4202
                )
            )
            .addAction(
                0,
                context.getString(R.string.action_log_expense),
                BaryaReminderScheduler.buildActivityPendingIntent(context, LaunchShortcutAction.ADD_EXPENSE, 4203)
            )
            .build()
        return runCatching { NotificationManagerCompat.from(context).notify(ID_CHECK_IN, notification); true }
            .getOrDefault(false)
    }

    // -------------------------------------------------------- bill / debt digest

    /** Morning digest: recurring/scheduled expenses due tomorrow and debts due soon or overdue. */
    fun postDailyDigest(context: Context, today: LocalDate = LocalDate.now()) {
        val settings = SettingsStore.load(context)
        val db = DimeDatabase.get(context)
        val currency = settings.currency

        if (settings.billReminders) {
            val tomorrow = today.plusDays(1)
            val transactions = db.getAllTransactions()
            val dueTomorrow = DimeAnalytics.buildUpcomingPreviewList(transactions, today)
                .filter { it.dateEpochDay == tomorrow.toEpochDay() && it.type == TransactionType.EXPENSE }
            if (dueTomorrow.isNotEmpty()) {
                val categoriesById = db.getAllCategories().associateBy { it.id }
                val lines = dueTomorrow.map { tx ->
                    val label = tx.note.ifBlank { categoriesById[tx.categoryId]?.name ?: "" }
                    val recurring = if (tx.repeatCycle != RepeatCycle.NONE) " · ${tx.repeatCycle.shortLabel}" else ""
                    "$label — ${DimeAnalytics.formatCurrency(tx.amount, currency)}$recurring"
                }
                post(
                    context, BaryaReminderScheduler.CHANNEL_BILLS, ID_BILLS,
                    context.resources.getQuantityString(R.plurals.bills_due_title, lines.size, lines.size),
                    lines.joinToString("\n"), LaunchShortcutAction.OPEN_LOG, requestCode = 4410,
                    privateLockScreen = settings.hasPasscode || settings.hideWidgetAmounts
                )
            }
        }

        if (settings.debtReminders) {
            val todayEpoch = today.toEpochDay()
            val relevant = db.getAllDebts().filter { d ->
                !d.isSettled && d.dueEpochDay != null && d.dueEpochDay <= todayEpoch + 1
            }
            if (relevant.isNotEmpty()) {
                val lines = relevant.map { d ->
                    val amount = DimeAnalytics.formatCurrency(d.remainingAmount, currency)
                    val due = d.dueEpochDay!!
                    val whenText = when {
                        due < todayEpoch -> context.getString(R.string.debt_overdue_days, (todayEpoch - due).toInt())
                        due == todayEpoch -> context.getString(R.string.debt_due_today)
                        else -> context.getString(R.string.debt_due_tomorrow)
                    }
                    val who = if (d.direction == DebtDirection.OWED_TO_ME) {
                        context.getString(R.string.debt_owes_you, d.personName, amount)
                    } else {
                        context.getString(R.string.debt_you_owe, d.personName, amount)
                    }
                    "$who · $whenText"
                }
                post(
                    context, BaryaReminderScheduler.CHANNEL_BILLS, ID_DEBTS,
                    context.resources.getQuantityString(R.plurals.debts_due_title, lines.size, lines.size),
                    lines.joinToString("\n"), LaunchShortcutAction.OPEN_BUDGETS, requestCode = 4420,
                    privateLockScreen = settings.hasPasscode || settings.hideWidgetAmounts
                )
            }
        }
    }

    // ------------------------------------------------------------------- helpers

    private fun baseBuilder(
        context: Context,
        channel: String,
        title: String,
        body: String,
        privateLockScreen: Boolean = false
    ): NotificationCompat.Builder {
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_barya)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        if (privateLockScreen) {
            val publicVersion = NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_stat_barya)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(context.getString(R.string.notification_private_body))
                .build()
            builder
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
        }
        return builder
    }

    @SuppressLint("MissingPermission")
    private fun post(
        context: Context,
        channel: String,
        id: Int,
        title: String,
        body: String,
        tapAction: LaunchShortcutAction,
        requestCode: Int,
        privateLockScreen: Boolean = false
    ) {
        if (!BaryaReminderScheduler.hasNotificationPermission(context)) return
        BaryaReminderScheduler.ensureChannels(context)
        val n = baseBuilder(context, channel, title, body, privateLockScreen)
            .setContentIntent(BaryaReminderScheduler.buildActivityPendingIntent(context, tapAction, requestCode))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }
}
