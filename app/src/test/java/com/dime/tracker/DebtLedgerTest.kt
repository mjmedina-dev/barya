package com.dime.tracker

import com.dime.tracker.data.Account
import com.dime.tracker.data.Transfer
import com.dime.tracker.model.Budget
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DebtLedger
import com.dime.tracker.model.DebtPart
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.Ledger
import com.dime.tracker.model.LedgerChange
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** A wallet and a managed "Dorm" account: debts to it, their payments, and undoing any of it. */
class DebtLedgerTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val day = today.toEpochDay()
    private val food = Category(id = 1, name = "Food", emoji = "🍔", colorHex = 0, type = TransactionType.EXPENSE)
    private val loanOut = Category(id = 2, name = "Debts & Loans", emoji = "🤝", colorHex = 0, type = TransactionType.EXPENSE, systemKey = Category.SYSTEM_KEY_DEBT)
    private val loanIn = Category(id = 3, name = "Debts & Loans", emoji = "🤝", colorHex = 0, type = TransactionType.INCOME, systemKey = Category.SYSTEM_KEY_DEBT)
    private val wallet = 1L
    private val dorm = 2L

    private var ledger = Ledger(
        emptyList(), emptyList(), emptyList(), listOf(food, loanOut, loanIn),
        listOf(Account(id = wallet, name = "Wallet", balance = 500.0), Account(id = dorm, name = "Dorm", balance = 1000.0, isHeld = true, included = false))
    )

    /** Saves a change as the database does. */
    private fun apply(change: LedgerChange) {
        var newDebt: Long? = null
        val debts = ledger.debts.filterNot { it.id in change.deletedDebtIds }.associateByTo(LinkedHashMap()) { it.id }
        change.debts.forEach { d ->
            val id = if (d.id != 0L) d.id else ((debts.keys + ledger.debts.map { it.id }).maxOrNull() ?: 0L) + 1
            if (d.id == 0L) newDebt = id
            debts[id] = d.copy(id = id)
        }
        val txs = ledger.transactions.filterNot { it.id in change.deletedTransactionIds }.associateByTo(LinkedHashMap()) { it.id }
        change.transactions.forEach { t ->
            val id = if (t.id != 0L) t.id else ((txs.keys + ledger.transactions.map { it.id }).maxOrNull() ?: 0L) + 1
            txs[id] = t.copy(id = id, debtId = if (t.debtId == LedgerChange.NEW_DEBT) newDebt else t.debtId)
        }
        val moves = ledger.transfers.filterNot { it.id in change.deletedTransferIds }.associateByTo(LinkedHashMap()) { it.id }
        change.transfers.forEach { t ->
            val id = if (t.id != 0L) t.id else ((moves.keys).maxOrNull() ?: 0L) + 1
            moves[id] = t.copy(id = id, debtId = if (t.debtId == LedgerChange.NEW_DEBT) newDebt else t.debtId)
        }
        ledger = ledger.copy(debts = debts.values.toList(), transactions = txs.values.toList(), transfers = moves.values.toList())
    }

    private fun balance(account: Long) = ledger.accounts.first { it.id == account }.balance +
        (DimeAnalytics.accountNetFlows(ledger.transactions, today, ledger.transfers)[account] ?: 0.0)

    private fun check(walletIs: Double, dormIs: Double) {
        assertEquals(walletIs, balance(wallet), 0.001)
        assertEquals(dormIs, balance(dorm), 0.001)
    }

    private fun lunch(amount: Double = 99.0, note: String = "Mcdo"): Debt {
        apply(
            LedgerChange(
                debts = listOf(Debt(personName = "Dorm", note = note, totalAmount = amount, direction = DebtDirection.I_OWE, createdEpochDay = day, managedAccountId = dorm)),
                transactions = listOf(Transaction(amount = amount, note = note, categoryId = 1, type = TransactionType.EXPENSE, dateEpochDay = day, accountId = dorm, debtId = LedgerChange.NEW_DEBT, debtPart = DebtPart.ORIGIN))
            )
        )
        return ledger.debts.last()
    }

    private var pair = 100L
    private fun pay(debt: Debt, amount: Double) {
        val payment = Transaction(amount = amount, note = "Debt payment to Dorm", categoryId = 2, type = TransactionType.EXPENSE, dateEpochDay = day, accountId = wallet)
        apply(LedgerChange(debts = listOf(DimeAnalytics.applyDebtPayment(debt, amount)), transactions = DebtLedger.paymentEntries(ledger, debt, payment, pair++)))
    }

    private fun debt(id: Long) = ledger.debt(id)!!
    private fun part(debtId: Long, part: DebtPart) = ledger.entriesOf(debtId).first { it.debtPart == part }

    @After
    fun reset() {
        DimeAnalytics.hiddenAccountIds = emptySet()
    }

    @Test
    fun deletingOneDebtKeepsTheOthersPayments() {
        val first = lunch()
        val second = lunch()
        pay(first, 99.0)
        check(401.0, 901.0)
        apply(DebtLedger.deleteDebt(ledger, second, undoEntries = true))
        // The first one's repayment stands; the second lunch did happen, so its expense stays.
        check(401.0, 901.0)
        assertTrue(debt(first.id).isSettled)
        assertEquals(2, ledger.entriesOf(first.id).count { it.debtPart != DebtPart.ORIGIN })
        assertEquals(2, ledger.transactions.count { it.categoryId == 1L })
    }

    @Test
    fun deletingEitherSideOfAPaymentUndoesIt() {
        for (side in listOf(DebtPart.PAYMENT, DebtPart.RETURN)) {
            val d = lunch()
            val before = balance(wallet) to balance(dorm)
            pay(d, 99.0)
            assertTrue(debt(d.id).isSettled)
            apply(DebtLedger.deleteEntry(ledger, part(d.id, side)))
            check(before.first, before.second)
            assertEquals(99.0, debt(d.id).remainingAmount, 0.001)
        }
    }

    @Test
    fun deletingTheExpenseDeletesItsDebtAndUndoBringsItBack() {
        val d = lunch()
        pay(d, 40.0)
        val before = ledger
        val change = DebtLedger.deleteEntry(ledger, part(d.id, DebtPart.ORIGIN))
        val undo = DebtLedger.undo(ledger, change)
        apply(change)
        check(500.0, 1000.0)
        assertTrue(ledger.debts.isEmpty())
        apply(undo)
        assertEquals(before.debts.toSet(), ledger.debts.toSet())
        assertEquals(before.transactions.toSet(), ledger.transactions.toSet())
    }

    @Test
    fun editingAPaymentKeepsItsOtherSideAndTheDebtInStep() {
        val d = lunch()
        pay(d, 99.0)
        apply(DebtLedger.editEntry(ledger, part(d.id, DebtPart.PAYMENT).copy(amount = 50.0), pair++))
        check(450.0, 951.0)
        assertEquals(49.0, debt(d.id).remainingAmount, 0.001)
        // From the other side as well.
        apply(DebtLedger.editEntry(ledger, part(d.id, DebtPart.RETURN).copy(amount = 99.0), pair++))
        check(401.0, 1000.0)
        assertTrue(debt(d.id).isSettled)
        // A payment taken off any account no longer reaches the managed one.
        apply(DebtLedger.editEntry(ledger, part(d.id, DebtPart.PAYMENT).copy(accountId = null), pair++))
        check(500.0, 901.0)
        apply(DebtLedger.editEntry(ledger, part(d.id, DebtPart.PAYMENT).copy(accountId = wallet), pair++))
        check(401.0, 1000.0)
    }

    @Test
    fun editingTheExpenseChangesWhatIsOwed() {
        val d = lunch()
        apply(DebtLedger.editEntry(ledger, part(d.id, DebtPart.ORIGIN).copy(amount = 120.0, note = "Jollibee"), pair++))
        assertEquals(120.0, debt(d.id).totalAmount, 0.001)
        assertEquals("Jollibee", debt(d.id).note)
        // Paid from the wallet after all: nothing left Dorm, so repayments no longer go there.
        apply(DebtLedger.editEntry(ledger, part(d.id, DebtPart.ORIGIN).copy(accountId = wallet), pair++))
        check(380.0, 1000.0)
        assertNull(debt(d.id).managedAccountId)
    }

    @Test
    fun reopeningRemovesOnlyTheSettlingPayment() {
        val first = lunch()
        val second = lunch()
        pay(first, 99.0)
        pay(second, 40.0)
        pay(debt(second.id), 59.0)
        check(302.0, 1000.0)
        apply(DebtLedger.reopen(ledger, debt(second.id)))
        check(361.0, 941.0)
        assertEquals(59.0, debt(second.id).remainingAmount, 0.001)
        assertTrue(debt(first.id).isSettled)
        apply(DebtLedger.reopen(ledger, debt(first.id)))
        check(460.0, 842.0)
    }

    @Test
    fun undoingABorrowedTransferDeletesItsDebt() {
        apply(
            LedgerChange(
                debts = listOf(Debt(personName = "Dorm", note = "", totalAmount = 300.0, direction = DebtDirection.I_OWE, createdEpochDay = day, managedAccountId = dorm)),
                transfers = listOf(Transfer(fromAccountId = dorm, toAccountId = wallet, amount = 300.0, dateEpochDay = day, debtId = LedgerChange.NEW_DEBT))
            )
        )
        check(800.0, 700.0)
        apply(DebtLedger.deleteTransfer(ledger, ledger.transfers.single()))
        check(500.0, 1000.0)
        assertTrue(ledger.debts.isEmpty())
    }

    @Test
    fun spendingBorrowedFromAManagedAccountCountsInBudgetsOnce() {
        val d = lunch()
        pay(d, 99.0)
        DimeAnalytics.hiddenAccountIds = setOf(dorm)
        val byId = ledger.categories.associateBy { it.id }
        fun spent() = DimeAnalytics.calculateBudgetStatus(Budget(categoryId = null, limitAmount = 1000.0), ledger.transactions, byId, today, allDebts = ledger.debts).spent
        assertEquals(99.0, spent(), 0.001)
        assertEquals(99.0, ledger.transactions.filter { DimeAnalytics.isOwnEntry(it, byId) }.sumOf { it.amount }, 0.001)
        // The same account's other spending is still not the user's.
        apply(LedgerChange(transactions = listOf(Transaction(amount = 700.0, note = "Repair", categoryId = 1, type = TransactionType.EXPENSE, dateEpochDay = day, accountId = dorm))))
        assertEquals(99.0, spent(), 0.001)
    }

    @Test
    fun olderDebtsAreLinkedToTheirOwnEntries() {
        val a = lunch()
        val b = lunch(note = "")
        pay(a, 99.0)
        pay(b, 99.0)
        // As recorded before links: the blank one was named after its category.
        ledger = ledger.copy(
            debts = ledger.debts.map { if (it.id == b.id) it.copy(note = "Food") else it },
            transactions = ledger.transactions.map { it.copy(debtId = null, debtPart = null, debtPair = null) }
        )
        val change = DebtLedger.linkExisting(ledger)
        apply(change)
        assertEquals("Mcdo", part(a.id, DebtPart.ORIGIN).note)
        assertEquals("", part(b.id, DebtPart.ORIGIN).note)
        for (d in listOf(a, b)) {
            assertEquals(3, ledger.entriesOf(d.id).size)
            assertEquals(part(d.id, DebtPart.PAYMENT).debtPair, part(d.id, DebtPart.RETURN).debtPair)
        }
        // Nothing left to link, so running it again changes nothing.
        assertTrue(DebtLedger.linkExisting(ledger).isEmpty)
        check(302.0, 1000.0)
    }

    @Test
    fun incomeIsNeverTakenForADebtsOrigin() {
        apply(
            LedgerChange(
                debts = listOf(Debt(personName = "Dorm", note = "Paycheck", totalAmount = 200.0, direction = DebtDirection.I_OWE, createdEpochDay = day, managedAccountId = dorm)),
                transactions = listOf(Transaction(amount = 200.0, note = "Paycheck", categoryId = 3, type = TransactionType.INCOME, dateEpochDay = day, accountId = dorm))
            )
        )
        assertTrue(DebtLedger.linkExisting(ledger).isEmpty)
        apply(DebtLedger.deleteDebt(ledger, ledger.debts.single(), undoEntries = true))
        assertFalse(ledger.transactions.isEmpty())
    }

    private fun borrow(amount: Double, into: Long?, deduct: Boolean): Debt {
        val debt = Debt(personName = "Dorm", note = "", totalAmount = amount, direction = DebtDirection.I_OWE, createdEpochDay = day, managedAccountId = dorm)
        apply(DebtLedger.borrow(ledger, debt, into, deduct))
        return ledger.debts.last()
    }

    /** A payment that isn't logged to any account of the user's. */
    private fun payUnlogged(debt: Debt, amount: Double, returned: Boolean) {
        val payment = Transaction(amount = amount, note = "Debt payment to Dorm", categoryId = 2, type = TransactionType.EXPENSE, dateEpochDay = day, accountId = null)
        apply(LedgerChange(debts = listOf(DimeAnalytics.applyDebtPayment(debt, amount)), transactions = DebtLedger.paymentEntries(ledger, debt, payment, pair++, returned)))
    }

    @Test
    fun borrowingWithoutLoggingCanStillDeductTheManagedAccount() {
        borrow(500.0, into = null, deduct = true)
        check(500.0, 500.0)
        borrow(100.0, into = null, deduct = false)
        check(500.0, 500.0)
        borrow(200.0, into = wallet, deduct = true)
        check(700.0, 300.0)
        assertEquals(3, ledger.debts.size)
        // Borrowing isn't spending, however it's recorded.
        val byId = ledger.categories.associateBy { it.id }
        assertTrue(ledger.transactions.none { DimeAnalytics.isOwnEntry(it, byId) })
    }

    @Test
    fun payingWithoutLoggingCanStillReturnTheMoney() {
        val d = borrow(500.0, into = null, deduct = true)
        payUnlogged(d, 200.0, returned = true)
        check(500.0, 700.0)
        payUnlogged(debt(d.id), 300.0, returned = false)
        check(500.0, 700.0)
        assertTrue(debt(d.id).isSettled)
    }

    @Test
    fun anUnloggedRepaymentCanBeEditedDeletedAndUndone() {
        val d = borrow(500.0, into = null, deduct = true)
        payUnlogged(d, 200.0, returned = true)
        val back = part(d.id, DebtPart.RETURN)
        apply(DebtLedger.editEntry(ledger, back.copy(amount = 300.0), pair++))
        check(500.0, 800.0)
        assertEquals(300.0, debt(d.id).paidAmount, 0.001)
        val before = ledger
        val change = DebtLedger.deleteEntry(ledger, part(d.id, DebtPart.RETURN))
        apply(change)
        check(500.0, 500.0)
        assertEquals(0.0, debt(d.id).paidAmount, 0.001)
        apply(DebtLedger.undo(before, change))
        check(500.0, 800.0)
        assertEquals(300.0, debt(d.id).paidAmount, 0.001)
    }

    @Test
    fun reopeningTakesAnUnloggedRepaymentBackOut() {
        val d = borrow(500.0, into = null, deduct = true)
        payUnlogged(d, 100.0, returned = true)
        payUnlogged(debt(d.id), 400.0, returned = true)
        check(500.0, 1000.0)
        apply(DebtLedger.reopen(ledger, debt(d.id)))
        check(500.0, 600.0)
        assertEquals(100.0, debt(d.id).paidAmount, 0.001)
        assertFalse(debt(d.id).isSettled)
    }

    @Test
    fun whereBorrowedMoneyWentCanChangeAnyWay() {
        val d = borrow(500.0, into = null, deduct = false)
        check(500.0, 1000.0)
        apply(DebtLedger.setBorrowed(ledger, d, null, deduct = true))
        check(500.0, 500.0)
        apply(DebtLedger.setBorrowed(ledger, d, wallet, deduct = true))
        check(1000.0, 500.0)
        assertTrue(ledger.entriesOf(d.id).isEmpty())
        // A changed total moves the difference too, without a second transfer.
        apply(DebtLedger.setBorrowed(ledger, d.copy(totalAmount = 600.0), wallet, deduct = true))
        check(1100.0, 400.0)
        assertEquals(1, ledger.transfersOf(d.id).size)
        apply(DebtLedger.setBorrowed(ledger, d, null, deduct = false))
        check(500.0, 1000.0)
        // An expense recorded as a debt isn't a loan: it stays.
        val meal = lunch()
        assertTrue(DebtLedger.setBorrowed(ledger, meal, wallet, deduct = true).isEmpty)
    }

    @Test
    fun deletingAnUnloggedLoanGivesTheMoneyBack() {
        val d = borrow(500.0, into = null, deduct = true)
        payUnlogged(d, 200.0, returned = true)
        apply(DebtLedger.deleteDebt(ledger, debt(d.id), undoEntries = true))
        check(500.0, 1000.0)
        assertTrue(ledger.transactions.isEmpty())
    }

    @Test
    fun anExpenseKeptAfterItsDebtIsDeletedStillCountsAsSpending() {
        val categories = ledger.categories.associateBy { it.id }
        DimeAnalytics.hiddenAccountIds = setOf(dorm)
        val d = lunch()
        apply(DebtLedger.deleteDebt(ledger, d, undoEntries = true))
        val kept = ledger.transactions.single()
        assertNull(kept.debtId)
        assertTrue(DimeAnalytics.isOwnEntry(kept, categories))
    }

    @Test
    fun aBudgetOnOneAccountCountsOnlyWhatWasLentFromIt() {
        val debts = listOf(1L, 2L).map { Debt(id = it, personName = "Ana", note = "", totalAmount = 500.0 * it, direction = DebtDirection.OWED_TO_ME, createdEpochDay = day) }
        val loans = debts.zip(listOf(wallet, 9L)).map { (d, account) ->
            Transaction(id = d.id, amount = d.totalAmount, note = "", categoryId = 2, type = TransactionType.EXPENSE, dateEpochDay = day, accountId = account, debtId = d.id, debtPart = DebtPart.ORIGIN)
        }
        val categories = ledger.categories.associateBy { it.id }
        fun spent(budget: Budget) = DimeAnalytics.calculateBudgetStatus(budget, loans, categories, today, allDebts = debts).spent
        assertEquals(500.0, spent(Budget(categoryId = null, limitAmount = 5000.0, sourceAccountId = wallet)), 0.001)
        assertEquals(1500.0, spent(Budget(categoryId = null, limitAmount = 5000.0)), 0.001)
    }
}
