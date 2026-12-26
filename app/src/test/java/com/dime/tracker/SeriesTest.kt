package com.dime.tracker

import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Series
import com.dime.tracker.model.SeriesScope
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Changing or deleting one entry of a repeating series: which others change, and that it goes on right. */
class SeriesTest {
    private val today = LocalDate.of(2026, 12, 26)

    private fun entry(id: Long, date: LocalDate, amount: Double = 1500.0, repeat: RepeatCycle = RepeatCycle.NONE, of: Long? = null, last: LocalDate? = null) = Transaction(
        id = id, amount = amount, note = "Rent", categoryId = 1, type = TransactionType.EXPENSE, dateEpochDay = date.toEpochDay(), createdAtMillis = id,
        repeatCycle = repeat, templateId = of, lastGeneratedEpochDay = last?.toEpochDay(), accountId = 7
    )

    /** Rent on the 5th since September: the first entry repeats, the three after it were logged from it. */
    private val rent = listOf(
        entry(1, LocalDate.of(2026, 9, 5), repeat = RepeatCycle.MONTHLY, last = today),
        entry(2, LocalDate.of(2026, 10, 5), of = 1), entry(3, LocalDate.of(2026, 11, 5), of = 1), entry(4, LocalDate.of(2026, 12, 5), of = 1)
    )

    private fun List<Transaction>.id(id: Long) = first { it.id == id }

    /** The list once [changed] is saved. */
    private fun List<Transaction>.with(changed: List<Transaction>): List<Transaction> {
        assertEquals("each entry is written once", changed.size, changed.map { it.id }.toSet().size)
        return map { old -> changed.firstOrNull { it.id == old.id } ?: old }
    }

    private fun List<Transaction>.due(until: LocalDate) = DimeAnalytics.findDueRecurringInstances(this, until)

    /** Exactly one entry repeats, and every other one points to it. */
    private fun oneSeries(all: List<Transaction>): Transaction {
        val root = all.single { it.repeatCycle != RepeatCycle.NONE }
        assertNull(root.templateId)
        assertTrue(all.filter { it.id != root.id }.all { it.templateId == root.id })
        return root
    }

    private fun save(all: List<Transaction>, edited: Transaction, scope: SeriesScope) = all.with(Series.edit(all, edited, scope, today))

    /** As the sheet saves it: the entry's own rhythm field holds its series'. */
    private fun edited(all: List<Transaction>, id: Long, amount: Double) = all.id(id).copy(amount = amount, repeatCycle = RepeatCycle.MONTHLY)

    @Test
    fun aNewPriceForLaterOnesIsWhatTheNextMonthsAreLoggedAt() {
        val change = edited(rent, 4, 1800.0)
        assertTrue(Series.asksScope(rent.id(4), change, rent))
        val after = save(rent, change, SeriesScope.LATER)
        assertEquals(4L, oneSeries(after).id)
        assertEquals(listOf(1500.0, 1500.0, 1500.0, 1800.0), after.sortedBy { it.id }.map { it.amount })
        assertTrue(after.due(today).isEmpty())
        val next = after.due(LocalDate.of(2027, 2, 28))
        assertEquals(listOf(LocalDate.of(2027, 1, 5), LocalDate.of(2027, 2, 5)), next.map { it.localDate })
        assertTrue(next.all { it.amount == 1800.0 && it.accountId == 7L && it.templateId == 4L })
    }

    @Test
    fun aPriceForThisOneOnlyLeavesTheSeriesAsItWas() {
        val after = save(rent, edited(rent, 4, 1800.0), SeriesScope.THIS)
        assertEquals(1L, oneSeries(after).id)
        assertEquals(1800.0, after.id(4).amount, 0.0)
        assertEquals(1500.0, after.due(LocalDate.of(2027, 1, 5)).single().amount, 0.0)
    }

    @Test
    fun aPriceChangedInTheMiddleReachesTheOnesAfterItThatStillHadTheOldOne() {
        val all = rent.map { if (it.id == 4L) it.copy(amount = 1650.0) else it }
        val after = save(all, edited(all, 2, 1600.0), SeriesScope.LATER)
        assertEquals(2L, oneSeries(after).id)
        assertEquals(listOf(1500.0, 1600.0, 1600.0, 1650.0), after.sortedBy { it.id }.map { it.amount })
        assertTrue("nothing is logged twice", after.due(today).isEmpty())
        assertEquals(1600.0, after.due(LocalDate.of(2027, 1, 5)).single().amount, 0.0)
    }

    @Test
    fun changingOnlyTheFirstEntryPassesTheSeriesOn() {
        val change = edited(rent, 1, 900.0)
        assertTrue(Series.asksScope(rent.id(1), change, rent))
        val after = save(rent, change, SeriesScope.THIS)
        assertEquals(4L, oneSeries(after).id)
        assertEquals(900.0, after.id(1).amount, 0.0)
        val next = after.due(LocalDate.of(2027, 1, 31)).single()
        assertEquals(1500.0, next.amount, 0.0)
        assertEquals(LocalDate.of(2027, 1, 5), next.localDate)
    }

    @Test
    fun theFirstEntryAndLaterOnes() {
        val after = save(rent, edited(rent, 1, 1700.0), SeriesScope.LATER)
        assertEquals(1L, oneSeries(after).id)
        assertTrue(after.all { it.amount == 1700.0 })
        assertEquals(1700.0, after.due(LocalDate.of(2027, 1, 5)).single().amount, 0.0)
    }

    @Test
    fun oneThatHasNotRepeatedYetIsNotAskedAbout() {
        val alone = listOf(entry(1, today, repeat = RepeatCycle.MONTHLY))
        val change = alone[0].copy(amount = 1600.0)
        assertFalse(Series.asksScope(alone[0], change, alone))
        assertEquals(1600.0, save(alone, change, SeriesScope.THIS).due(LocalDate.of(2027, 1, 26)).single().amount, 0.0)
        // Nor is a change of only the day, or of the rhythm.
        assertFalse(Series.asksScope(rent.id(4), rent.id(4).copy(dateEpochDay = today.toEpochDay(), repeatCycle = RepeatCycle.MONTHLY), rent))
        assertFalse(Series.asksScope(rent.id(4), edited(rent, 4, 1800.0).copy(repeatCycle = RepeatCycle.WEEKLY), rent))
        // And an entry that repeats nothing never is.
        val once = listOf(entry(9, today))
        assertFalse(Series.asksScope(once[0], once[0].copy(amount = 1.0), once))
    }

    @Test
    fun payingADayLateDoesNotMoveTheNextOnes() {
        // The first entry of a series that already logged others, and one of those.
        for (id in listOf(1L, 4L)) {
            val late = rent.id(id).let { it.copy(dateEpochDay = it.dateEpochDay + 2, repeatCycle = RepeatCycle.MONTHLY) }
            val after = save(rent, late, SeriesScope.THIS)
            assertTrue(after.due(today).isEmpty())
            assertEquals(listOf(LocalDate.of(2027, 1, 5)), after.due(LocalDate.of(2027, 1, 31)).map { it.localDate })
        }
        // Paid late and at another price, for the later ones too: they keep the 5th.
        val after = save(rent, edited(rent, 4, 1800.0).copy(dateEpochDay = LocalDate.of(2026, 12, 8).toEpochDay()), SeriesScope.LATER)
        assertEquals(listOf(LocalDate.of(2027, 1, 5)), after.due(LocalDate.of(2027, 1, 31)).map { it.localDate })
    }

    @Test
    fun theLastDayOfTheMonthSurvivesPassingTheSeriesOn() {
        val all = listOf(entry(1, LocalDate.of(2026, 1, 31), repeat = RepeatCycle.MONTHLY, last = LocalDate.of(2026, 2, 28)), entry(2, LocalDate.of(2026, 2, 28), of = 1))
        val after = all.with(Series.edit(all, edited(all, 2, 1800.0), SeriesScope.LATER, LocalDate.of(2026, 3, 1)))
        assertEquals(listOf(31, 30, 31), after.due(LocalDate.of(2026, 5, 31)).map { it.localDate.dayOfMonth })
    }

    @Test
    fun aNewRhythmTogetherWithANewPriceIsForTheOnesToCome() {
        val after = save(rent, edited(rent, 4, 400.0).copy(repeatCycle = RepeatCycle.WEEKLY), SeriesScope.THIS)
        assertEquals(RepeatCycle.WEEKLY, oneSeries(after).repeatCycle)
        assertTrue("the days gone by are not filled in", after.due(today).isEmpty())
        val next = after.due(today.plusDays(7)).single()
        assertEquals(400.0, next.amount, 0.0)
        assertEquals(1500.0, after.id(3).amount, 0.0)
        // On the first entry too.
        val first = save(rent, rent.id(1).copy(repeatCycle = RepeatCycle.WEEKLY), SeriesScope.THIS)
        assertTrue(first.due(today).isEmpty())
        assertEquals(1, first.due(today.plusDays(7)).size)
    }

    @Test
    fun stoppingFromAnyEntryStopsItAndStartingAgainGoesOnFromToday() {
        for (id in listOf(1L, 4L)) {
            val stopped = save(rent, rent.id(id).copy(repeatCycle = RepeatCycle.NONE), SeriesScope.THIS)
            assertTrue(stopped.none { it.repeatCycle != RepeatCycle.NONE })
            assertTrue(stopped.due(today.plusYears(1)).isEmpty())
        }
        val stopped = save(rent, rent.id(1).copy(repeatCycle = RepeatCycle.NONE, lastGeneratedEpochDay = LocalDate.of(2026, 10, 5).toEpochDay()), SeriesScope.THIS)
        val again = save(stopped, stopped.id(1).copy(repeatCycle = RepeatCycle.MONTHLY), SeriesScope.THIS)
        assertTrue(again.due(today).isEmpty())
        assertEquals(1, again.due(LocalDate.of(2027, 1, 5)).size)
    }

    @Test
    fun deletingTheFirstEntryLeavesTheSeriesRunning() {
        assertFalse(Series.endsWith(rent.id(1), rent))
        val after = rent.with(Series.without(rent, rent.id(1))).filter { it.id != 1L }
        assertEquals(4L, oneSeries(after).id)
        assertTrue(after.due(today).isEmpty())
        assertEquals(LocalDate.of(2027, 1, 5), after.due(LocalDate.of(2027, 1, 31)).single().localDate)
        // Deleting a charge changes nothing else.
        assertTrue(Series.without(rent, rent.id(4)).isEmpty())
        assertFalse(Series.endsWith(rent.id(4), rent))
    }

    @Test
    fun deletingTheOnlyEntryEndsIt() {
        val alone = listOf(entry(1, today, repeat = RepeatCycle.MONTHLY))
        assertTrue(Series.endsWith(alone[0], alone))
        assertTrue(Series.without(alone, alone[0]).isEmpty())
        // As when no other entry has its values: none could carry them on.
        val changed = rent.map { if (it.id == 1L) it.copy(amount = 2000.0) else it }
        assertTrue(Series.endsWith(changed.id(1), changed))
    }

    @Test
    fun savingWithoutAChangeWritesOnlyTheEntry() {
        val same = Series.edit(rent, rent.id(4).copy(repeatCycle = RepeatCycle.MONTHLY), SeriesScope.THIS, today)
        assertEquals(listOf(rent.id(4)), same)
        assertEquals(listOf(rent.id(1)), Series.edit(rent, rent.id(1), SeriesScope.THIS, today))
        val new = entry(0, today)
        assertEquals(listOf(new), Series.edit(rent, new, SeriesScope.THIS, today))
    }
}
