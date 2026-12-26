package com.dime.tracker.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dime.tracker.data.AutoBackup
import com.dime.tracker.data.DimeDatabase
import com.dime.tracker.data.SettingsStore
import com.dime.tracker.widgets.BaryaWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

class BaryaReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    BaryaReminderScheduler.ACTION_FIRE_REMINDER -> {
                        // Recurring bills due today must count before we summarize the budget.
                        DimeDatabase.get(appContext).materializeDueRecurring(LocalDate.now())
                        BaryaAlerts.postBudgetCheckIn(appContext)
                        SettingsStore.saveReminderFired(appContext, LocalDate.now().toEpochDay())
                        BaryaReminderScheduler.syncSchedule(
                            appContext, SettingsStore.load(appContext), forceTomorrow = true
                        )
                    }

                    BaryaReminderScheduler.ACTION_MIDNIGHT -> {
                        DimeDatabase.get(appContext).materializeDueRecurring(LocalDate.now())
                        BaryaWidgetUpdater.updateAllSync(appContext)
                        BaryaReminderScheduler.scheduleMidnight(appContext)
                        AutoBackup.runIfDue(appContext)
                    }

                    BaryaReminderScheduler.ACTION_DAILY_DIGEST -> {
                        DimeDatabase.get(appContext).materializeDueRecurring(LocalDate.now())
                        AutoBackup.runIfDue(appContext)
                        BaryaAlerts.checkBudgetThresholds(appContext)
                        BaryaAlerts.postDailyDigest(appContext)
                        BaryaAlerts.postBackupReminder(appContext)
                        BaryaReminderScheduler.syncDailyDigest(
                            appContext, SettingsStore.load(appContext), forceTomorrow = true
                        )
                    }

                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> {
                        BaryaReminderScheduler.ensureAllScheduled(appContext)
                        BaryaWidgetUpdater.updateAllSync(appContext)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Never crash a broadcast (including OOM during bitmap rendering); next app start re-arms everything.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
