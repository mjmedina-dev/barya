package com.dime.tracker

import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetPeriod
import com.dime.tracker.model.BudgetStatus
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DebtLedger
import com.dime.tracker.model.DebtPart
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** What a budget says is left for today: bills still to come are set aside first. Also budgets from payday to payday. */
class LeftToSpendTest {
    private val today = LocalDate.of(2026, 12, 10)
    private val food = Category(id = 1, name = "Food", emoji = "🍔", colorHex = 0, type = TransactionType.EXPENSE)
    private val bills = Category(id = 2, name = "Bills", emoji = "💡", colorHex = 0, type = TransactionType.EXPENSE)
    private val loans = Category(id = 3, name = "Debts & Loans", emoji = "🤝", colorHex = 0, type = TransactionType.EXPENSE, systemKey = Category.SYSTEM_KEY_DEBT)
    private val categories = listOf(food, bills, loans).associateBy { it.id }

    private fun spent(amount: Double, date: LocalDate = today, category: Long = 1, repeat: RepeatCycle = RepeatCycle.NONE, last: LocalDate? = null, id: Long = 0) = Transaction(
        id = id, amount = amount, note = "", categoryId = category, type = TransactionType.EXPENSE, dateEpochDay = date.toEpochDay(), repeatCycle = repeat, lastGeneratedEpochDay = last?.toEpochDay()
    )

    private fun status(limit: Double, entries: List<Transaction>, on: LocalDate = today, category: Long? = null, debts: List<Debt> = emptyList(), period: BudgetPeriod = BudgetPeriod.MONTHLY): BudgetStatus =
        DimeAnalytics.calculateBudgetStatus(Budget(id = 1, categoryId = category, limitAmount = limit, period = period), entries, categories, on, allDebts = debts)

    @Test
    fun aRepeatingBillStillToComeIsSetAside() {
        val rent = spent(5000.0, LocalDate.of(2026, 11, 28), category = 2, repeat = RepeatCycle.MONTHLY, last = today, id = 1)
        val before = status(10_000.0, listOf(rent, spent(1000.0, today.minusDays(4))))
        assertEquals(9000.0, before.remaining, 0.001)
        assertEquals(5000.0, before.scheduled, 0.001)
        assertEquals(4000.0 / 22, before.dailySafeAllowance, 0.001)
        assertEquals(181.82, before.leftToday, 0.001)
        // Logged on its day, it is spending like any other, and nothing more is to come.
        val charge = spent(5000.0, LocalDate.of(2026, 12, 28), category = 2, id = 2).copy(templateId = 1)
        val after = status(10_000.0, listOf(rent.copy(lastGeneratedEpochDay = charge.dateEpochDay), charge, spent(1000.0)), on = charge.localDate)
        assertEquals(0.0, after.scheduled, 0.0)
        assertEquals(4000.0, after.remaining, 0.001)
        // A budget for another category doesn't know about it.
        assertEquals(0.0, status(3000.0, listOf(rent), category = 1).scheduled, 0.0)
        assertEquals(5000.0, status(6000.0, listOf(rent), category = 2).scheduled, 0.0)
    }

    @Test
    fun oneThatStartsLaterThisMonthCountsEachChargeOnce() {
        val weekly = spent(100.0, LocalDate.of(2026, 12, 18), repeat = RepeatCycle.WEEKLY)
        assertEquals(200.0, status(5000.0, listOf(weekly)).scheduled, 0.001) // the 18th and the 25th
        val daily = spent(10.0, today, repeat = RepeatCycle.DAILY, last = today)
        val status = status(5000.0, listOf(daily))
        assertEquals(10.0, status.spent, 0.001)
        assertEquals(210.0, status.scheduled, 0.001) // the 11th to the 31st
    }

    @Test
    fun billsBiggerThanWhatIsLeftLeaveNothingToSpend() {
        val status = status(4000.0, listOf(spent(3000.0, LocalDate.of(2026, 12, 20)), spent(1500.0, today.minusDays(1))))
        assertEquals(2500.0, status.remaining, 0.001)
        assertEquals(0.0, status.dailySafeAllowance, 0.0)
        assertEquals(0.0, status.leftToday, 0.0)
    }

    @Test
    fun whatWasSpentTodayComesOffTodaysShare() {
        val first = LocalDate.of(2026, 12, 1)
        assertEquals(100.0, status(3100.0, emptyList(), on = first).leftToday, 0.001)
        assertEquals(40.0, status(3100.0, listOf(spent(60.0, first)), on = first).leftToday, 0.001)
        assertEquals(-50.0, status(3100.0, listOf(spent(150.0, first)), on = first).leftToday, 0.001)
        // Yesterday's overspending is spread over the days still to come.
        assertEquals(95.0, status(3100.0, listOf(spent(250.0, first)), on = first.plusDays(1)).leftToday, 0.001)
    }

    private fun lent(id: Long, amount: Double, on: LocalDate = today, series: Boolean = false) = Debt(
        id = id, personName = "Marco", note = "", totalAmount = amount, direction = DebtDirection.OWED_TO_ME, createdEpochDay = on.toEpochDay(), inSeries = series
    )

    @Test
    fun moneyLentTodayIsPartOfToday() {
        val first = LocalDate.of(2026, 12, 1)
        val status = status(3100.0, emptyList(), on = first, debts = listOf(lent(1, 60.0, first)))
        assertEquals(60.0, status.lentOut, 0.001)
        assertEquals(40.0, status.leftToday, 0.001)
    }

    @Test
    fun aRepeatingDebtLowersTheBudgetOnlyWhenItsMoneyWasLoggedLeaving() {
        // Rent a housemate owes every month: nothing left the user's pocket.
        val due = DebtLedger.withRepeat(lent(1, 800.0, LocalDate.of(2026, 12, 5)), RepeatCycle.WEEKLY, null, LocalDate.of(2026, 12, 5))
        assertEquals(0.0, status(5000.0, emptyList(), debts = listOf(due)).run { lentOut + scheduled }, 0.0)
        // The same with the loan logged each time: what is lent, and what will be on the 12th, 19th and 26th.
        val loan = spent(800.0, LocalDate.of(2026, 12, 5), category = 3).copy(debtId = 1, debtPart = DebtPart.ORIGIN)
        val status = status(5000.0, listOf(loan), debts = listOf(due))
        assertEquals(800.0, status.lentOut, 0.001)
        assertEquals(2400.0, status.scheduled, 0.001)
        // One lent once, logged or not, still counts as before.
        assertEquals(800.0, status(5000.0, emptyList(), debts = listOf(lent(1, 800.0))).lentOut, 0.001)
    }

    private fun cycle(date: LocalDate, day: Int?) = DimeAnalytics.budgetCycleRange(BudgetPeriod.TWICE_MONTHLY, cycleDay = day, referenceDate = date).let { it.first to it.second }

    private fun range(from: String, to: String) = LocalDate.parse(from) to LocalDate.parse(to)

    @Test
    fun fromPaydayToPayday() {
        assertEquals("15th & 30th", DimeAnalytics.twiceMonthlyLabel(15))
        assertEquals("1st & 16th", DimeAnalytics.twiceMonthlyLabel(1))
        assertEquals(range("2026-11-30", "2026-12-14"), cycle(LocalDate.of(2026, 12, 14), 15))
        assertEquals(range("2026-12-15", "2026-12-29"), cycle(LocalDate.of(2026, 12, 15), 15))
        assertEquals(range("2026-12-30", "2027-01-14"), cycle(LocalDate.of(2026, 12, 31), null))
        assertEquals(range("2027-02-15", "2027-02-27"), cycle(LocalDate.of(2027, 2, 20), 15))
        assertEquals(range("2027-02-28", "2027-03-14"), cycle(LocalDate.of(2027, 2, 28), 15))
        assertEquals(range("2026-12-01", "2026-12-15"), cycle(LocalDate.of(2026, 12, 1), 1))
        assertEquals(range("2026-12-16", "2026-12-31"), cycle(LocalDate.of(2026, 12, 31), 1))
        // Every day of two years is in exactly the cycle that starts and ends around it, with no gap to the next.
        for (day in 1..15) {
            var date = LocalDate.of(2027, 1, 1)
            while (date.year < 2029) {
                val (start, end) = cycle(date, day)
                assertEquals("$day, $date", true, date in start..end)
                assertEquals("$day, $date", end.plusDays(1), cycle(end.plusDays(1), day).first)
                date = date.plusDays(1)
            }
        }
        val status = status(1500.0, listOf(spent(300.0, LocalDate.of(2026, 12, 14)), spent(100.0, LocalDate.of(2026, 12, 15))), on = LocalDate.of(2026, 12, 15), period = BudgetPeriod.TWICE_MONTHLY)
        assertEquals(1400.0, status.remaining, 0.001)
        assertEquals(15, status.daysRemainingInPeriod)
        assertEquals(0.0, status.leftToday, 0.001)
    }

    private fun charges(from: LocalDate, until: LocalDate) =
        DimeAnalytics.recurringDatesBetween(spent(1.0, from, repeat = RepeatCycle.TWICE_MONTHLY), from, until).map { it.toString().drop(5) }

    @Test
    fun aRhythmOfTwoDaysAMonth() {
        val until = LocalDate.of(2027, 3, 31)
        assertEquals(listOf("01-30", "02-15", "02-28", "03-15", "03-30"), charges(LocalDate.of(2027, 1, 15), until))
        assertEquals(listOf("02-15", "02-28", "03-15", "03-30"), charges(LocalDate.of(2027, 1, 30), until))
        assertEquals(listOf("02-15", "02-28", "03-15", "03-30"), charges(LocalDate.of(2027, 1, 31), until))
        assertEquals(listOf("01-20", "02-05", "02-20", "03-05", "03-20"), charges(LocalDate.of(2027, 1, 5), until))
        val root = spent(1.0, LocalDate.of(2027, 1, 30), repeat = RepeatCycle.TWICE_MONTHLY)
        assertEquals(LocalDate.of(2027, 2, 28), DimeAnalytics.nextRecurringDate(root, LocalDate.of(2027, 2, 15)))
    }
}
