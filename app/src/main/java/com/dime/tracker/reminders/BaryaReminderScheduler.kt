package com.dime.tracker.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dime.tracker.MainActivity
import com.dime.tracker.R
import com.dime.tracker.data.AutoBackup
import com.dime.tracker.data.SettingsStore
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LaunchShortcutAction
import java.time.LocalDate
import java.time.ZoneId

/**
 * Owns every alarm the app sets:
 *  - [ACTION_FIRE_REMINDER]: the daily budget check-in (fixed or random time)
 *  - [ACTION_MIDNIGHT]: day rollover → generate recurring transactions, refresh widgets, automatic backup
 *  - [ACTION_DAILY_DIGEST]: 9:00 bill (recurring) and debt due-date reminders, budget alerts for bills
 *    logged overnight, automatic backup, and the backup reminder
 */
object BaryaReminderScheduler {

    const val ACTION_FIRE_REMINDER = "com.barya.tracker.ACTION_FIRE_BUDGET_REMINDER"
    const val ACTION_MIDNIGHT = "com.barya.tracker.ACTION_MIDNIGHT_ROLLOVER"
    const val ACTION_DAILY_DIGEST = "com.barya.tracker.ACTION_DAILY_DIGEST"

    const val CHANNEL_REMINDERS = "barya_budget_reminders"
    const val CHANNEL_ALERTS = "barya_budget_alerts"
    const val CHANNEL_BILLS = "barya_bill_debt_reminders"

    private const val REQ_REMINDER = 4100
    private const val REQ_MIDNIGHT = 4110
    private const val REQ_DIGEST = 4120
    private const val DIGEST_HOUR = 9

    fun hasNotificationPermission(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED)

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        listOf(
            Triple(CHANNEL_REMINDERS, R.string.channel_reminders_name, R.string.channel_reminders_desc),
            Triple(CHANNEL_ALERTS, R.string.channel_alerts_name, R.string.channel_alerts_desc),
            Triple(CHANNEL_BILLS, R.string.channel_bills_name, R.string.channel_bills_desc)
        ).forEach { (id, name, desc) ->
            if (manager.getNotificationChannel(id) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(id, context.getString(name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = context.getString(desc)
                    }
                )
            }
        }
    }

    /** Re-arms every alarm from stored settings. Call on app start, boot, update and time change. */
    fun ensureAllScheduled(context: Context) {
        val settings = SettingsStore.load(context)
        syncSchedule(context, settings)
        scheduleMidnight(context)
        syncDailyDigest(context, settings)
    }

    /** Daily check-in reminder. [forceTomorrow] is used right after a reminder fired. */
    fun syncSchedule(context: Context, settings: AppSettings, forceTomorrow: Boolean = false) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = broadcast(appContext, ACTION_FIRE_REMINDER, REQ_REMINDER)
        if (!settings.reminderEnabled) {
            alarmManager.cancel(pendingIntent)
            return
        }
        ensureChannels(appContext)

        var hour = settings.reminderHour
        var minute = settings.reminderMinute
        if (forceTomorrow && settings.reminderRandomTime) {
            val (h, m) = DimeAnalytics.generateRandomDaytimeHourMinute()
            hour = h
            minute = m
            SettingsStore.saveReminderTime(appContext, h, m)
        }
        val triggerMillis = DimeAnalytics.computeNextReminderTriggerMillis(
            nowMillis = System.currentTimeMillis(),
            zoneId = ZoneId.systemDefault(),
            hour = hour,
            minute = minute,
            // The random time saved after today's reminder is tomorrow's.
            forceTomorrow = forceTomorrow ||
                (settings.reminderRandomTime && SettingsStore.reminderFiredOn(appContext) == LocalDate.now().toEpochDay())
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
    }

    /**
     * Fires shortly after local midnight. Non-wakeup: if the device is asleep it is delivered
     * on the next wake, which is exactly when the widget becomes visible again.
     */
    fun scheduleMidnight(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val trigger = DimeAnalytics.nextLocalMidnightMillis(System.currentTimeMillis(), ZoneId.systemDefault()) + 30_000L
        alarmManager.set(AlarmManager.RTC, trigger, broadcast(appContext, ACTION_MIDNIGHT, REQ_MIDNIGHT))
    }

    fun syncDailyDigest(context: Context, settings: AppSettings, forceTomorrow: Boolean = false) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = broadcast(appContext, ACTION_DAILY_DIGEST, REQ_DIGEST)
        if (!settings.billReminders && !settings.debtReminders && !settings.budgetAlerts &&
            !settings.backupReminder && !AutoBackup.state(appContext).isOn
        ) {
            alarmManager.cancel(pi)
            return
        }
        ensureChannels(appContext)
        val trigger = DimeAnalytics.computeNextReminderTriggerMillis(
            nowMillis = System.currentTimeMillis(),
            zoneId = ZoneId.systemDefault(),
            hour = DIGEST_HOUR,
            minute = 0,
            forceTomorrow = forceTomorrow
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
    }

    private fun broadcast(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, BaryaReminderReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildActivityPendingIntent(
        context: Context,
        action: LaunchShortcutAction,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(LaunchShortcutAction.EXTRA_KEY, action.name)
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
