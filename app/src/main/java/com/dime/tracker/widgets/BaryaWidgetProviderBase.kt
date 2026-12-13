package com.dime.tracker.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Build
import android.os.Bundle
import com.dime.tracker.reminders.BaryaReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Shared widget lifecycle. Day rollover is driven by the midnight alarm in
 * [BaryaReminderScheduler] (ACTION_DATE_CHANGED is not delivered to manifest receivers on
 * Android 8+), which is (re)armed whenever a widget is placed or updated.
 */
abstract class BaryaWidgetProviderBase : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        runAsync(context) { appContext ->
            BaryaWidgetUpdater.updateAllSync(appContext)
            BaryaReminderScheduler.scheduleMidnight(appContext)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        // Android 12+ swaps responsive RemoteViews layouts natively inside the launcher
        // without needing a DB read + IPC round-trip on every drag/resize frame.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return
        runAsync(context) { appContext ->
            BaryaWidgetUpdater.updateAllSync(appContext, intArrayOf(appWidgetId))
        }
    }

    override fun onEnabled(context: Context) {
        runAsync(context) { appContext -> BaryaReminderScheduler.scheduleMidnight(appContext) }
    }

    /** Keeps the broadcast alive (goAsync) until the background work finishes. */
    private fun runAsync(context: Context, block: (Context) -> Unit) {
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching { block(appContext) }
            } finally {
                pending.finish()
            }
        }
    }
}
