package com.dime.tracker.reminders

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dime.tracker.R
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
import kotlin.math.abs

/** Builds and posts every notification the app shows. */
object BaryaAlerts {

    private const val ID_CHECK_IN = 4101
    private const val ID_BUDGET_ALERT_BASE = 4300
    private const val ID_BILLS = 4401
    private const val ID_DEBTS = 4402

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
        if (!settings.budgetAlerts || budgets.isEmpty()) return
        val prefs = SettingsStore.prefs(context)
        budgets.forEach { budget ->
            val status = DimeAnalytics.calculateBudgetStatus(
                budget, transactions, categoriesById, today, settings.startWeekOnMonday, debts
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
                    DimeAnalytics.formatCurrency(abs(status.remaining), currency, settings.showCents),
                    status.cycleRangeLabel
                )
            } else {
                context.getString(
                    R.string.alert_budget_left_body,
                    DimeAnalytics.formatCurrency(status.remaining, currency, settings.showCents),
                    DimeAnalytics.formatCurrency(status.dailySafeAllowance, currency, showCents = false),
                    status.daysRemainingInPeriod
                )
            }
            post(
                context, BaryaReminderScheduler.CHANNEL_ALERTS,
                ID_BUDGET_ALERT_BASE + (budget.id % 1000).toInt(),
                title, body, LaunchShortcutAction.OPEN_BUDGETS, requestCode = 4310
            )
        }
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
                primary, transactions, categoriesById, LocalDate.now(), settings.startWeekOnMonday, debts
            )
            val budgetName = status.category?.name ?: context.getString(R.string.budget_overall)
            val rem = DimeAnalytics.formatCurrency(abs(status.remaining), currency, settings.showCents)
            val msg = if (status.isOverBudget) {
                context.getString(R.string.checkin_over_body, budgetName, rem, status.cycleRangeLabel)
            } else {
                context.getString(
                    R.string.checkin_left_body, rem, budgetName,
                    DimeAnalytics.formatCurrency(status.dailySafeAllowance, currency, showCents = false),
                    status.daysRemainingInPeriod
                )
            }
            Triple(context.getString(R.string.checkin_title), msg, LaunchShortcutAction.OPEN_BUDGETS)
        }

        if (!BaryaReminderScheduler.hasNotificationPermission(context)) return false
        BaryaReminderScheduler.ensureChannels(context)
        val notification = baseBuilder(context, BaryaReminderScheduler.CHANNEL_REMINDERS, title, body)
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
                    "$label — ${DimeAnalytics.formatCurrency(tx.amount, currency, settings.showCents)}$recurring"
                }
                post(
                    context, BaryaReminderScheduler.CHANNEL_BILLS, ID_BILLS,
                    context.resources.getQuantityString(R.plurals.bills_due_title, lines.size, lines.size),
                    lines.joinToString("\n"), LaunchShortcutAction.OPEN_LOG, requestCode = 4410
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
                    val amount = DimeAnalytics.formatCurrency(d.remainingAmount, currency, settings.showCents)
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
                    lines.joinToString("\n"), LaunchShortcutAction.OPEN_BUDGETS, requestCode = 4420
                )
            }
        }
    }

    // ------------------------------------------------------------------- helpers

    private fun baseBuilder(context: Context, channel: String, title: String, body: String) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_barya)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

    @SuppressLint("MissingPermission")
    private fun post(
        context: Context,
        channel: String,
        id: Int,
        title: String,
        body: String,
        tapAction: LaunchShortcutAction,
        requestCode: Int
    ) {
        if (!BaryaReminderScheduler.hasNotificationPermission(context)) return
        BaryaReminderScheduler.ensureChannels(context)
        val n = baseBuilder(context, channel, title, body)
            .setContentIntent(BaryaReminderScheduler.buildActivityPendingIntent(context, tapAction, requestCode))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }
}
