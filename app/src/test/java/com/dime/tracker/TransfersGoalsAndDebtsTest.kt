package com.dime.tracker

import com.dime.tracker.data.Transfer
import com.dime.tracker.model.Budget
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Transfers between accounts, goal money, loans in the budget, reopened debts and CSV notes over several lines. */
class TransfersGoalsAndDebtsTest {
    private val today = LocalDate.of(2026, 12, 14)
    private val food = Category(id = 1, name = "Food", emoji = "🍔", colorHex = 0, type = TransactionType.EXPENSE)
    private val loans = Category(id = 9, name = "Debts & Loans", emoji = "🤝", colorHex = 0, type = TransactionType.EXPENSE, systemKey = Category.SYSTEM_KEY_DEBT)
    private val categories = listOf(food, loans).associateBy { it.id }

    private fun tx(amount: Double, type: TransactionType, account: Long? = null, category: Category = food, date: LocalDate = today) =
        Transaction(amount = amount, note = "", categoryId = category.id, type = type, dateEpochDay = date.toEpochDay(), accountId = account)

    @Test
    fun aTransferMovesMoneyBetweenAccountsWithoutMakingOrLosingAny() {
        val transfers = listOf(
            Transfer(id = 1, fromAccountId = 1, toAccountId = 2, amount = 500.0, dateEpochDay = today.toEpochDay()),
            // Dated ahead: not moved yet.
            Transfer(id = 2, fromAccountId = 2, toAccountId = 1, amount = 100.0, dateEpochDay = today.plusDays(3).toEpochDay())
        )
        val flows = DimeAnalytics.accountNetFlows(listOf(tx(200.0, TransactionType.EXPENSE, account = 1)), today, transfers)
        assertEquals(-700.0, flows.getValue(1L), 0.001)
        assertEquals(500.0, flows.getValue(2L), 0.001)
        // Across all accounts, only the spending changed the total.
        assertEquals(-200.0, flows.values.sum(), 0.001)

        // Undoing the transfer (deleting it) puts both balances back.
        val undone = DimeAnalytics.accountNetFlows(listOf(tx(200.0, TransactionType.EXPENSE, account = 1)), today, transfers.drop(1))
        assertEquals(-200.0, undone.getValue(1L), 0.001)
        assertNull(undone[2L])
    }

    @Test
    fun goalMoneyNeverComesOutBeyondWhatTheGoalHolds() {
        assertEquals(500.0, DimeAnalytics.goalMoneyMove(saved = 1000.0, requested = 500.0), 0.001)
        assertEquals(-300.0, DimeAnalytics.goalMoneyMove(saved = 1000.0, requested = -300.0), 0.001)
        assertEquals(-1000.0, DimeAnalytics.goalMoneyMove(saved = 1000.0, requested = -5000.0), 0.001)
        assertEquals(0.0, DimeAnalytics.goalMoneyMove(saved = 0.0, requested = -50.0), 0.001)
        // In whole cents, so an account and a goal never drift apart by float noise.
        assertEquals(0.3, DimeAnalytics.goalMoneyMove(saved = 0.0, requested = 0.1 + 0.2), 0.0)
    }

    @Test
    fun aLoanLowersTheOverallBudgetOnlyInTheCycleItWasMade() {
        val overall = Budget(categoryId = null, limitAmount = 5000.0)
        val lastMonth = Debt(personName = "Juan", note = "", totalAmount = 1000.0, direction = DebtDirection.OWED_TO_ME, createdEpochDay = LocalDate.of(2026, 11, 20).toEpochDay())
        val thisMonth = Debt(personName = "Maria", note = "", totalAmount = 300.0, direction = DebtDirection.OWED_TO_ME, createdEpochDay = LocalDate.of(2026, 12, 10).toEpochDay())
        val dueToLendLater = Debt(personName = "Ana", note = "", totalAmount = 200.0, direction = DebtDirection.OWED_TO_ME, createdEpochDay = today.plusDays(5).toEpochDay())
        val debts = listOf(lastMonth, thisMonth, dueToLendLater)

        val december = DimeAnalytics.calculateBudgetStatus(overall, emptyList(), categories, today, allDebts = debts)
        assertEquals(300.0, december.lentOut, 0.001)
        assertEquals(4700.0, december.remaining, 0.001)

        // November's budget is where the November loan counts, until it's paid back.
        val november = DimeAnalytics.calculateBudgetStatus(overall, emptyList(), categories, LocalDate.of(2026, 11, 28), allDebts = debts)
        assertEquals(1000.0, november.lentOut, 0.001)
    }

    @Test
    fun reopeningASettledDebtGoesBackToWhatWasPaidBeforeIt() {
        var debt = Debt(personName = "Juan", note = "", totalAmount = 1000.0, direction = DebtDirection.OWED_TO_ME, createdEpochDay = today.toEpochDay())
        debt = DimeAnalytics.applyDebtPayment(debt, 400.0)
        assertFalse(debt.isSettled)
        assertNull(debt.paidBeforeSettle)

        debt = DimeAnalytics.applyDebtPayment(debt, 600.0)
        assertTrue(debt.isSettled)
        assertEquals(400.0, debt.paidBeforeSettle!!, 0.001)
        // Reopened: still 400 paid, 600 owed; not back to nothing paid, logged or not.
        assertEquals(400.0, DimeAnalytics.reopenedPaidAmount(debt, loggedSettlingPayment = null), 0.001)
        assertEquals(400.0, DimeAnalytics.reopenedPaidAmount(debt, loggedSettlingPayment = 600.0), 0.001)

        // Settled in one payment: reopens owing everything.
        val inOne = DimeAnalytics.applyDebtPayment(debt.copy(paidAmount = 0.0, isSettled = false, paidBeforeSettle = null), 1000.0)
        assertEquals(0.0, inOne.paidBeforeSettle!!, 0.001)
        assertEquals(0.0, DimeAnalytics.reopenedPaidAmount(inOne, null), 0.001)

        // Settled before what was paid was kept: the logged settling payment comes off; with none, nothing is known.
        val older = debt.copy(paidBeforeSettle = null)
        assertEquals(400.0, DimeAnalytics.reopenedPaidAmount(older, loggedSettlingPayment = 600.0), 0.001)
        assertEquals(0.0, DimeAnalytics.reopenedPaidAmount(older, loggedSettlingPayment = null), 0.001)
    }

    @Test
    fun loansAreNotSpendingOrIncome() {
        assertTrue(DimeAnalytics.isLoanEntry(tx(500.0, TransactionType.EXPENSE, category = loans), categories))
        assertFalse(DimeAnalytics.isLoanEntry(tx(500.0, TransactionType.EXPENSE), categories))
    }

    @Test
    fun aNoteWrittenOverSeveralLinesSurvivesExportAndImport() {
        val note = "Dinner\nwith \"Ana\", Ben\r\nand Cy"
        val csv = DimeAnalytics.exportToCsv(
            listOf(tx(120.0, TransactionType.EXPENSE).copy(note = note), tx(80.0, TransactionType.EXPENSE).copy(note = "Coffee")),
            categories,
            "PHP"
        )
        val parsed = DimeAnalytics.parseCsvImport(csv)
        assertEquals(0, parsed.skippedLines)
        assertEquals(2, parsed.rows.size)
        assertEquals("Dinner\nwith \"Ana\", Ben\nand Cy", parsed.rows.first { it.amount == 120.0 }.note)
        assertEquals("Coffee", parsed.rows.first { it.amount == 80.0 }.note)
    }

    @Test
    fun csvRowsSplitOnlyOutsideQuotes() {
        val rows = DimeAnalytics.parseCsvRows("a,\"b\nc\",d\r\n\r\n\"e\"\"f\",g\n")
        assertEquals(listOf(listOf("a", "b\nc", "d"), listOf("e\"f", "g")), rows)
    }
}
