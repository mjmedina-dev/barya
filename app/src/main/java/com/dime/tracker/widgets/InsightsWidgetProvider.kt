package com.dime.tracker.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent

/** This week's, this month's and today's spending; a tap turns to the next. */
class InsightsWidgetProvider : BaryaWidgetProviderBase() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_NEXT_PERIOD) return super.onReceive(context, intent)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) runAsync(context) { BaryaWidgetUpdater.nextPeriod(it, id) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) = BaryaWidgetUpdater.forget(context, appWidgetIds)

    companion object {
        const val ACTION_NEXT_PERIOD = "com.barya.tracker.widgets.NEXT_PERIOD"
    }
}
