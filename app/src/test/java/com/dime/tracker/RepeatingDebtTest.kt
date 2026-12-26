package com.dime.tracker

import com.dime.tracker.data.Account
import com.dime.tracker.data.Transfer
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DebtLedger
import com.dime.tracker.model.DebtPart
import com.dime.tracker.model.Ledger
import com.dime.tracker.model.LedgerChange
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.SeriesScope
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Debts that come back by themselves, and repeating expenses a managed account pays for. */
class RepeatingDebtTest {
    private val start = LocalDate.of(2026, 1, 15)
    private val food = Category(id = 1, name = "Food", emoji = "🍔", colorHex = 0, type = TransactionType.EXPENSE)
    private val loanOut = Category(id = 2, name = "Debts & Loans", emoji = "🤝", colorHex = 0, type = TransactionType.EXPENSE, systemKey = Category.SYSTEM_KEY_DEBT)
    private val loanIn = Category(id = 3, name = "Debts & Loans", emoji = "🤝", colorHex = 0, type = TransactionType.INCOME, systemKey = Category.SYSTEM_KEY_DEBT)
    private val wallet = 1L
    private val dorm = 2L

    private var ledger = Ledger(
        emptyList(), emptyList(), emptyList(), listOf(food, loanOut, loanIn),
        listOf(Account(id = wallet, name = "Wallet", balance = 500.0), Account(id = dorm, name = "Dorm", balance = 9000.0, isHeld = true, included = false))
    )

    /** Saves a change as the database does: new rows get their ids, and what is linked to a new debt gets its id. */
    private fun apply(change: LedgerChange) {
        val newDebts = HashMap<Long, Long>()
        var nextDebt = (ledger.debts.maxOfOrNull { it.id } ?: 0L) + 1
        val debts = ledger.debts.filterNot { it.id in change.deletedDebtIds }.associateByTo(LinkedHashMap()) { it.id }
        change.debts.forEach { d ->
            val id = if (d.id > 0L) d.id else nextDebt++
            if (d.id <= 0L) assertNull("one new debt per id", newDebts.put(if (d.id == 0L) LedgerChange.NEW_DEBT else d.id, id))
            debts[id] = d.copy(id = id)
        }
        fun debtOf(id: Long?) = if (id != null && id < 0L) newDebts.getValue(id) else id
        var nextTx = (ledger.transactions.maxOfOrNull { it.id } ?: 0L) + 1
        val txs = ledger.transactions.filterNot { it.id in change.deletedTransactionIds }.associateByTo(LinkedHashMap()) { it.id }
        change.transactions.forEach { t -> (if (t.id != 0L) t.id else nextTx++).let { txs[it] = t.copy(id = it, debtId = debtOf(t.debtId)) } }
        var nextMove = (ledger.transfers.maxOfOrNull { it.id } ?: 0L) + 1
        val moves = ledger.transfers.filterNot { it.id in change.deletedTransferIds }.associateByTo(LinkedHashMap()) { it.id }
        change.transfers.forEach { t -> (if (t.id != 0L) t.id else nextMove++).let { moves[it] = t.copy(id = it, debtId = debtOf(t.debtId)) } }
        ledger = ledger.copy(debts = debts.values.toList(), transactions = txs.values.toList(), transfers = moves.values.toList())
    }

    /** What the app does when a day comes, with the days it was logged up to kept as the database does. */
    private fun day(day: LocalDate): LedgerChange {
        val change = DebtLedger.repeatsDue(ledger, day)
        apply(change)
        ledger = ledger.copy(transactions = ledger.transactions.map {
            if (it.repeatCycle != RepeatCycle.NONE && it.dateEpochDay <= day.toEpochDay()) it.copy(lastGeneratedEpochDay = day.toEpochDay()) else it
        })
        assertTrue("the same day adds nothing more", DebtLedger.repeatsDue(ledger, day).isEmpty)
        return change
    }

    private fun debt(amount: Double = 2500.0, due: LocalDate? = start.plusDays(5), direction: DebtDirection = DebtDirection.I_OWE, on: LocalDate = start) = Debt(
        personName = "Ben", note = "Motorcycle", totalAmount = amount, direction = direction, createdEpochDay = on.toEpochDay(), dueEpochDay = due?.toEpochDay()
    )

    private fun add(debt: Debt, vararg entries: Transaction) = apply(LedgerChange(debts = listOf(debt), transactions = entries.toList()))

    private fun days(vararg text: String) = text.map(LocalDate::parse)
    private val created get() = ledger.debts.sortedBy { it.id }.map { LocalDate.ofEpochDay(it.createdEpochDay) }
    private val due get() = ledger.debts.sortedBy { it.id }.map { it.dueEpochDay?.let(LocalDate::ofEpochDay) }

    @Test
    fun aMonthlyDebtComesBackUntilItsLastOne() {
        val first = DebtLedger.withRepeat(debt(), RepeatCycle.MONTHLY, 3, start)
        assertEquals(3, DebtLedger.howMany(first))
        assertEquals(LocalDate.of(2026, 2, 15), DebtLedger.nextRepeat(first))
        assertEquals(LocalDate.of(2026, 3, 15), DebtLedger.lastRepeat(first))
        add(first)
        assertTrue(day(LocalDate.of(2026, 2, 14)).isEmpty)
        day(LocalDate.of(2026, 2, 15))
        assertEquals(days("2026-01-15", "2026-02-15"), created)
        assertEquals(days("2026-01-20", "2026-02-20"), due)
        // Only the newest carries it on.
        assertEquals(listOf(null, 2), ledger.debts.sortedBy { it.id }.map(DebtLedger::howMany))
        day(LocalDate.of(2026, 12, 31))
        assertEquals(days("2026-01-15", "2026-02-15", "2026-03-15"), created)
        assertTrue(ledger.debts.none { it.repeat != null })
        assertTrue(ledger.debts.all { it.inSeries && it.totalAmount == 2500.0 && it.paidAmount == 0.0 && !it.isSettled })
    }

    @Test
    fun aPhoneLeftOffForMonthsCatchesUpInOneStep() {
        add(DebtLedger.withRepeat(debt(), RepeatCycle.MONTHLY, null, start))
        day(LocalDate.of(2026, 4, 20))
        assertEquals(days("2026-01-15", "2026-02-15", "2026-03-15", "2026-04-15"), created)
        assertEquals(LocalDate.of(2026, 5, 15), DebtLedger.nextRepeat(ledger.debts.single { it.repeat != null }))
    }

    @Test
    fun payingOrSettlingOneDoesNotStopTheNext() {
        add(DebtLedger.withRepeat(debt(), RepeatCycle.MONTHLY, null, start))
        ledger = ledger.copy(debts = listOf(DebtLedger.withPaid(ledger.debts[0], 2500.0)))
        assertTrue(ledger.debts[0].isSettled)
        day(LocalDate.of(2026, 2, 15))
        val next = ledger.debts.maxBy { it.id }
        assertEquals(2500.0, next.remainingAmount, 0.0)
        assertNull(next.paidBeforeSettle)
    }

    @Test
    fun theLastDayOfTheMonthAndBothPaydays() {
        add(DebtLedger.withRepeat(debt(on = LocalDate.of(2026, 1, 31), due = LocalDate.of(2026, 2, 5)), RepeatCycle.MONTHLY, null, LocalDate.of(2026, 1, 31)))
        day(LocalDate.of(2026, 4, 30))
        assertEquals(days("2026-01-31", "2026-02-28", "2026-03-31", "2026-04-30"), created)
        assertEquals(days("2026-02-05", "2026-03-05", "2026-04-05", "2026-05-05"), due)
        ledger = ledger.copy(debts = emptyList())
        add(DebtLedger.withRepeat(debt(due = LocalDate.of(2026, 1, 20)), RepeatCycle.TWICE_MONTHLY, null, start))
        day(LocalDate.of(2026, 3, 1))
        assertEquals(days("2026-01-15", "2026-01-30", "2026-02-15", "2026-02-28"), created)
        assertEquals(days("2026-01-20", "2026-02-05", "2026-02-20", "2026-03-05"), due)
    }

    @Test
    fun setOnAnOldDebtItGoesOnFromToday() {
        val old = DebtLedger.withRepeat(debt(), RepeatCycle.MONTHLY, null, LocalDate.of(2026, 12, 26))
        add(old)
        assertTrue(day(LocalDate.of(2026, 12, 26)).isEmpty)
        day(LocalDate.of(2027, 1, 15))
        assertEquals(days("2026-01-15", "2027-01-15"), created)
        assertEquals(days("2026-01-20", "2027-01-20"), due)
    }

    @Test
    fun aRuleIsKeptChangedOrTakenOff() {
        val first = DebtLedger.withRepeat(debt(), RepeatCycle.MONTHLY, 12, start)
        // Saved again as it is, or with another end.
        assertEquals(first, DebtLedger.withRepeat(first, RepeatCycle.MONTHLY, 12, start.plusDays(3)))
        assertEquals(4, DebtLedger.withRepeat(first, RepeatCycle.MONTHLY, 5, start).repeat!!.left)
        assertNull(DebtLedger.howMany(DebtLedger.withRepeat(first, RepeatCycle.MONTHLY, null, start)))
        // Never, or only this one: a debt like any other again.
        assertEquals(debt(), DebtLedger.withRepeat(first, RepeatCycle.NONE, null, start))
        assertEquals(debt(), DebtLedger.withRepeat(first, RepeatCycle.MONTHLY, 1, start))
        add(first)
        day(LocalDate.of(2026, 2, 15))
        val second = ledger.debts.maxBy { it.id }
        val stopped = DebtLedger.withRepeat(second, RepeatCycle.NONE, null, LocalDate.of(2026, 2, 16))
        assertNull(stopped.repeat)
        assertTrue("it did come from a series", stopped.inSeries)
        // Another rhythm goes on from the newest.
        val weekly = DebtLedger.withRepeat(second, RepeatCycle.WEEKLY, null, LocalDate.of(2026, 2, 16))
        assertEquals(LocalDate.of(2026, 2, 22), DebtLedger.nextRepeat(weekly))
    }

    @Test
    fun aNewAmountOrDueDateIsForThisOneOrLaterOnesToo() {
        add(DebtLedger.withRepeat(debt(), RepeatCycle.MONTHLY, null, start))
        day(LocalDate.of(2026, 2, 15))
        val now = ledger.debts.maxBy { it.id }
        val dearer = now.copy(totalAmount = 3000.0, dueEpochDay = LocalDate.of(2026, 2, 25).toEpochDay())
        assertTrue(DebtLedger.asksScope(now, dearer))
        assertFalse(DebtLedger.asksScope(now, now.copy(note = "Motor")))
        val before = ledger
        apply(LedgerChange(debts = listOf(DebtLedger.withLater(now, dearer, SeriesScope.THIS))))
        day(LocalDate.of(2026, 3, 15))
        assertEquals(listOf(2500.0, 3000.0, 2500.0), ledger.debts.sortedBy { it.id }.map { it.totalAmount })
        assertEquals(LocalDate.of(2026, 3, 20), due.last())
        ledger = before
        apply(LedgerChange(debts = listOf(DebtLedger.withLater(now, dearer, SeriesScope.LATER))))
        day(LocalDate.of(2026, 4, 15))
        assertEquals(listOf(2500.0, 3000.0, 3000.0, 3000.0), ledger.debts.sortedBy { it.id }.map { it.totalAmount })
        assertEquals(days("2026-01-20", "2026-02-25", "2026-03-25", "2026-04-25"), due)
        // Set back to what the later ones are for anyway: nothing to ask.
        val single = ledger.debts.maxBy { it.id }.copy(totalAmount = 100.0)
        assertFalse(DebtLedger.asksScope(single, single.copy(totalAmount = 3000.0)))
    }

    @Test
    fun aDueDateOnThe31stIsKept() {
        // Recorded on 28 February from the 30th, then due on 31 March: February has no such day to count back to.
        add(DebtLedger.withRepeat(debt(on = LocalDate.of(2026, 1, 30), due = null), RepeatCycle.MONTHLY, null, LocalDate.of(2026, 1, 30)))
        day(LocalDate.of(2026, 2, 28))
        val now = ledger.debts.maxBy { it.id }
        apply(LedgerChange(debts = listOf(DebtLedger.withLater(now, now.copy(dueEpochDay = LocalDate.of(2026, 3, 31).toEpochDay()), SeriesScope.LATER))))
        day(LocalDate.of(2026, 3, 31))
        assertEquals(LocalDate.of(2026, 4, 30), due.last())
    }

    @Test
    fun aLoanLoggedOnAnAccountIsLoggedAgainEachTime() {
        add(
            DebtLedger.withRepeat(debt(due = null, direction = DebtDirection.OWED_TO_ME), RepeatCycle.MONTHLY, null, start),
            Transaction(amount = 2500.0, note = "Lent to Ben (Motorcycle)", categoryId = 2, type = TransactionType.EXPENSE, dateEpochDay = start.toEpochDay(), accountId = wallet, debtId = LedgerChange.NEW_DEBT, debtPart = DebtPart.ORIGIN)
        )
        day(LocalDate.of(2026, 3, 15))
        assertEquals(3, ledger.debts.size)
        ledger.debts.forEach { d ->
            val entry = ledger.entriesOf(d.id).single()
            assertEquals(d.createdEpochDay, entry.dateEpochDay)
            assertEquals(wallet, entry.accountId)
            assertEquals(DebtPart.ORIGIN, entry.debtPart)
            assertEquals(2500.0, entry.amount, 0.0)
        }
        // Deleting the newest entry takes its debt, and with it the series.
        val newest = ledger.transactions.maxBy { it.dateEpochDay }
        val gone = DebtLedger.deleteEntry(ledger, newest)
        val undo = DebtLedger.undo(ledger, gone)
        val before = ledger.debts.toSet()
        apply(gone)
        assertTrue(ledger.debts.none { it.repeat != null })
        apply(undo)
        assertEquals(before, ledger.debts.toSet())
    }

    @Test
    fun borrowingFromAManagedAccountMovesTheMoneyEachTime() {
        val borrowed = DebtLedger.withRepeat(debt(amount = 1000.0, due = null).copy(personName = "Dorm", managedAccountId = dorm), RepeatCycle.MONTHLY, null, start)
        apply(DebtLedger.borrow(ledger, borrowed, wallet, deduct = true))
        assertNotNull(ledger.debts.single().repeat)
        day(LocalDate.of(2026, 3, 15))
        assertEquals(3, ledger.transfers.size)
        assertEquals(ledger.debts.map { it.id }.toSet(), ledger.transfers.map { it.debtId }.toSet())
        assertTrue(ledger.transfers.all { it.amount == 1000.0 && it.fromAccountId == dorm && it.toAccountId == wallet })
        // The account is gone: the debt still comes back, but no money can move.
        ledger = ledger.copy(accounts = ledger.accounts.filter { it.id != wallet })
        day(LocalDate.of(2026, 4, 15))
        assertEquals(4, ledger.debts.size)
        assertEquals(3, ledger.transfers.size)
    }

    private fun groceries(day: LocalDate) = Transaction(
        amount = 300.0, note = "Water", categoryId = 1, type = TransactionType.EXPENSE, dateEpochDay = day.toEpochDay(), accountId = dorm, repeatCycle = RepeatCycle.MONTHLY
    )

    @Test
    fun arepeatingExpenseAManagedAccountPaysForIsOwedBackEveryTime() {
        apply(DebtLedger.spend(ledger, groceries(start), ledger.accounts[1]))
        day(LocalDate.of(2026, 3, 15))
        // Three charges on the one debt that is still open.
        val debt = ledger.debts.single()
        assertEquals(900.0, debt.totalAmount, 0.0)
        assertEquals(3, ledger.originsOf(debt.id).size)
        // Once that is settled, the next one starts a debt of its own.
        apply(LedgerChange(debts = listOf(DebtLedger.withPaid(debt, 900.0))))
        day(LocalDate.of(2026, 5, 15))
        assertEquals(listOf(900.0, 600.0), ledger.debts.sortedBy { it.id }.map { it.totalAmount })
        // Its debt deleted, the first entry stays the user's spending, and so do the ones to come.
        val root = ledger.transactions.single { it.repeatCycle != RepeatCycle.NONE }
        ledger = ledger.copy(debts = emptyList(), transactions = listOf(root.copy(debtId = null)))
        day(LocalDate.of(2026, 6, 15))
        assertTrue(ledger.debts.isEmpty())
        assertTrue(ledger.transactions.all { it.debtPart == DebtPart.ORIGIN && it.debtId == null })
    }

    @Test
    fun aNewPriceForLaterChargesChangesWhatIsOwedForEach() {
        apply(DebtLedger.spend(ledger, groceries(start), ledger.accounts[1]))
        day(LocalDate.of(2026, 3, 15))
        val february = ledger.transactions.first { it.localDate == LocalDate.of(2026, 2, 15) }
        val edits = com.dime.tracker.model.Series.edit(
            ledger.transactions, february.copy(amount = 350.0, repeatCycle = RepeatCycle.MONTHLY), SeriesScope.LATER, LocalDate.of(2026, 3, 20)
        )
        apply(DebtLedger.editEntries(ledger, edits) { 77L })
        assertEquals(1000.0, ledger.debts.single().totalAmount, 0.0)
        day(LocalDate.of(2026, 4, 15))
        assertEquals(1350.0, ledger.debts.single().totalAmount, 0.0)
    }

    @Test
    fun changesPutTogetherSaveEachThingOnceAsItEndedUp() {
        val a = Debt(id = 5, personName = "A", note = "", totalAmount = 10.0)
        val b = LedgerChange(debts = listOf(a), deletedTransactionIds = setOf(3L), transfers = listOf(Transfer(id = 2, fromAccountId = 1, toAccountId = 2, amount = 1.0, dateEpochDay = 0)))
        val both = b + LedgerChange(debts = listOf(a.copy(totalAmount = 20.0)), transactions = listOf(groceries(start).copy(id = 3)), deletedTransferIds = setOf(2L))
        assertEquals(20.0, both.debts.single().totalAmount, 0.0)
        assertTrue(both.deletedTransactionIds.isEmpty() && both.transfers.isEmpty())
        assertEquals(setOf(2L), both.deletedTransferIds)
        assertTrue((LedgerChange() + LedgerChange()).isEmpty)
    }
}
