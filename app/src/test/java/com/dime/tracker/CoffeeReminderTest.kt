package com.dime.tracker

import com.dime.tracker.model.CoffeeReminder
import com.dime.tracker.model.CoffeeReminder.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The coffee pop-up waits for real use, then leaves long gaps. */
class CoffeeReminderTest {
    private val used = State(firstOpened = 100, lastOpened = 114, daysOpened = 7)

    @Test
    fun `a day counts once however often the app is opened`() {
        val once = CoffeeReminder.opened(State(), 100)
        assertEquals(once, CoffeeReminder.opened(once, 100))
        assertEquals(State(100, 101, 2), CoffeeReminder.opened(once, 101))
    }

    @Test
    fun `never asks someone new or who rarely opens it`() {
        assertFalse(CoffeeReminder.shouldAsk(State(), 100))
        assertFalse(CoffeeReminder.shouldAsk(used, 113))
        assertFalse(CoffeeReminder.shouldAsk(used.copy(daysOpened = 6), 200))
        assertTrue(CoffeeReminder.shouldAsk(used, 114))
    }

    @Test
    fun `asks again after 90 days, or 180 once the QR code was opened`() {
        val asked = used.copy(lastAsked = 114)
        assertFalse(CoffeeReminder.shouldAsk(asked, 114))
        assertFalse(CoffeeReminder.shouldAsk(asked, 203))
        assertTrue(CoffeeReminder.shouldAsk(asked, 204))
        val opened = asked.copy(qrOpened = 114)
        assertFalse(CoffeeReminder.shouldAsk(opened, 293))
        assertTrue(CoffeeReminder.shouldAsk(opened, 294))
    }

    @Test
    fun `don't ask again is for good`() = assertFalse(CoffeeReminder.shouldAsk(used.copy(off = true), 5_000))
}
