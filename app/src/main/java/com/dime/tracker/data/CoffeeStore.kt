package com.dime.tracker.data

import android.content.Context
import android.content.SharedPreferences
import com.dime.tracker.model.CoffeeReminder

/** Remembers when the "Buy Me a Coffee" pop-up was shown. Kept apart from the settings, and never in a backup. */
object CoffeeStore {
    private const val FIRST = "first_opened"
    private const val LAST = "last_opened"
    private const val DAYS = "days_opened"
    private const val ASKED = "last_asked"
    private const val QR = "qr_opened"
    private const val OFF = "off"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences("barya_coffee", Context.MODE_PRIVATE)

    private fun SharedPreferences.day(key: String): Long? = if (contains(key)) getLong(key, 0L) else null

    /** Counts today as a day of use and returns where things stand. */
    fun recordOpened(context: Context, today: Long): CoffeeReminder.State {
        val p = prefs(context)
        val before = CoffeeReminder.State(p.day(FIRST), p.day(LAST), p.getInt(DAYS, 0), p.day(ASKED), p.day(QR), p.getBoolean(OFF, false))
        val now = CoffeeReminder.opened(before, today)
        if (now != before) p.edit().putLong(FIRST, now.firstOpened ?: today).putLong(LAST, today).putInt(DAYS, now.daysOpened).apply()
        return now
    }

    fun saveAsked(context: Context, today: Long) = prefs(context).edit().putLong(ASKED, today).apply()

    fun saveQrOpened(context: Context, today: Long) = prefs(context).edit().putLong(QR, today).apply()

    fun turnOff(context: Context) = prefs(context).edit().putBoolean(OFF, true).apply()
}
