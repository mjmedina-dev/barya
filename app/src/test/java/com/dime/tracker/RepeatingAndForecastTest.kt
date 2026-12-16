package com.dime.tracker

import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RepeatingAndForecastTest {

    private val today = LocalDate.of(2026, 12, 16)

    private fun tx(
        amount: Double, date: LocalDate, id: Long = 0, repeat: RepeatCycle = RepeatCycle.NONE, template: Long? = null, last: LocalDate? = null
    ) = Transaction(
        id = id, amount = amount, note = "", categoryId = 1, type = TransactionType.EXPENSE, dateEpochDay = date.toEpochDay(),
        repeatCycle = repeat, templateId = template, lastGeneratedEpochDay = last?.toEpochDay()
    )

    private val rent = tx(500.0, LocalDate.of(2026, 10, 5), id = 1, repeat = RepeatCycle.MONTHLY, last = today)

    @Test
    fun aLoggedChargeNeverStartsASecondSeries() {
        val charge = tx(500.0, LocalDate.of(2026, 12, 5), id = 9, template = 1)
        // Saved with the series' rhythm: nothing about the series changes.
        val (same, untouched) = DimeAnalytics.repeatEdit(charge.copy(amount = 550.0, repeatCycle = RepeatCycle.MONTHLY), rent, today)
        assertEquals(RepeatCycle.NONE, same.repeatCycle)
        assertEquals(1L, same.templateId)
        assertNull(untouched)
        // Another rhythm changes the series itself, from today on.
        val (entry, root) = DimeAnalytics.repeatEdit(charge.copy(repeatCycle = RepeatCycle.WEEKLY), rent, today)
        assertEquals(RepeatCycle.NONE, entry.repeatCycle)
        assertEquals(RepeatCycle.WEEKLY, root!!.repeatCycle)
        assertTrue(DimeAnalytics.findDueRecurringInstances(listOf(root, entry), today).isEmpty())
        // None stops it.
        val (_, stopped) = DimeAnalytics.repeatEdit(charge, rent, today)
        assertEquals(RepeatCycle.NONE, stopped!!.repeatCycle)
        assertTrue(DimeAnalytics.findDueRecurringInstances(listOf(stopped, charge), today.plusYears(1)).isEmpty())
    }

    @Test
    fun undoingADeletedChargeLeavesItsSeriesRunning() {
        val (entry, root) = DimeAnalytics.repeatEdit(tx(500.0, LocalDate.of(2026, 12, 5), id = 0, template = 1), rent, today)
        assertEquals(1L, entry.templateId)
        assertNull(root)
    }

    @Test
    fun aChargeWhoseSeriesIsGoneStartsANewOneFromToday() {
        val charge = tx(500.0, LocalDate.of(2026, 9, 5), id = 9, template = 1)
        val (entry, root) = DimeAnalytics.repeatEdit(charge.copy(repeatCycle = RepeatCycle.MONTHLY), null, today)
        assertNull(root)
        assertNull(entry.templateId)
        assertTrue(DimeAnalytics.findDueRecurringInstances(listOf(entry), today).isEmpty())
        assertEquals(1, DimeAnalytics.findDueRecurringInstances(listOf(entry), LocalDate.of(2027, 1, 5)).size)
    }

    @Test
    fun theNextChargeKeepsTheDayItStartedOn() {
        val sub = tx(100.0, LocalDate.of(2026, 1, 31), id = 1, repeat = RepeatCycle.MONTHLY, last = LocalDate.of(2026, 2, 28))
        assertEquals(LocalDate.of(2026, 3, 31), DimeAnalytics.nextCharge(sub, LocalDate.of(2026, 3, 1)))
        assertEquals(LocalDate.of(2026, 12, 31), DimeAnalytics.nextCharge(sub.copy(lastGeneratedEpochDay = today.toEpochDay()), today))
        assertEquals(1, DimeAnalytics.chargesBetween(sub, today, LocalDate.of(2026, 12, 31)))
        // One that hasn't started yet is next charged on its first day, and that charge counts.
        val later = tx(100.0, LocalDate.of(2026, 12, 20), id = 2, repeat = RepeatCycle.WEEKLY)
        assertEquals(LocalDate.of(2026, 12, 20), DimeAnalytics.nextCharge(later, today))
        assertEquals(2, DimeAnalytics.chargesBetween(later, today, LocalDate.of(2026, 12, 31)))
    }

    @Test
    fun theForecastAddsThePaceAndWhatIsAlreadyKnown() {
        val start = LocalDate.of(2026, 12, 1)
        val end = LocalDate.of(2026, 12, 31)
        val spent = listOf(tx(600.0, start), tx(600.0, start.plusDays(3)), tx(400.0, today))
        // 1600 in 16 days is 100 a day; 15 days are left.
        assertEquals(3100.0, DimeAnalytics.forecastSpending(spent, spent, start, today, end)!!, 0.001)
        val known = spent + tx(250.0, LocalDate.of(2026, 12, 25)) +
            tx(500.0, LocalDate.of(2026, 11, 20), id = 5, repeat = RepeatCycle.MONTHLY, last = today) + tx(999.0, LocalDate.of(2027, 1, 2))
        assertEquals(3850.0, DimeAnalytics.forecastSpending(spent, known, start, today, end)!!, 0.001)
        // Too little to go on.
        assertNull(DimeAnalytics.forecastSpending(spent.take(2), spent, start, today, end))
        assertNull(DimeAnalytics.forecastSpending(spent, spent, today.minusDays(1), today, end))
    }
}
