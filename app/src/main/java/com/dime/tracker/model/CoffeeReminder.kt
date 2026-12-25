package com.dime.tracker.model

/**
 * When the "Buy Me a Coffee" pop-up may show. It waits until someone has really used Barya, then leaves long gaps:
 * never in the first [FIRST_AFTER_DAYS] days or before [MIN_DAYS_OPENED] days of use, then every [AGAIN_AFTER_DAYS] days,
 * or [AFTER_QR_DAYS] once they have opened the QR code. "Don't Ask Again" stops it for good.
 */
object CoffeeReminder {
    const val FIRST_AFTER_DAYS = 14L
    const val MIN_DAYS_OPENED = 7
    const val AGAIN_AFTER_DAYS = 90L
    const val AFTER_QR_DAYS = 180L

    /** Days are epoch days; null when it hasn't happened. */
    data class State(
        val firstOpened: Long? = null,
        val lastOpened: Long? = null,
        val daysOpened: Int = 0,
        val lastAsked: Long? = null,
        val qrOpened: Long? = null,
        val off: Boolean = false
    )

    /** Counts today once, however many times the app is opened. */
    fun opened(state: State, today: Long): State =
        if (state.lastOpened == today) state
        else state.copy(firstOpened = state.firstOpened ?: today, lastOpened = today, daysOpened = state.daysOpened + 1)

    fun shouldAsk(state: State, today: Long): Boolean {
        val first = state.firstOpened ?: return false
        if (state.off || state.daysOpened < MIN_DAYS_OPENED || today - first < FIRST_AFTER_DAYS) return false
        if (state.lastAsked != null && today - state.lastAsked < AGAIN_AFTER_DAYS) return false
        return state.qrOpened == null || today - state.qrOpened >= AFTER_QR_DAYS
    }
}
