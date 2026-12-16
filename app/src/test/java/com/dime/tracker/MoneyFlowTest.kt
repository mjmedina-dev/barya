package com.dime.tracker

import com.dime.tracker.model.Budget
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Where money ends up: budgets, lending, borrowing and repayments, end to end through the pure calculations. */
class MoneyFlowTest {
    private val today = LocalDate.of(2026, 12, 14)
    private val day = LocalDate.of(2026, 12, 10).toEpochDay()
    private val food = Category(id = 1, name = "Food", emoji = "🍔", colorHex = 0, type = TransactionType.EXPENSE)
    private val salary = Category(id = 2, name = "Salary", emoji = "💼", colorHex = 0, type = TransactionType.INCOME)
    private val loanOut = Category(id = 3, name = "Debts & Loans", emoji = "🤝", colorHex = 0, type = TransactionType.EXPENSE, systemKey = Category.SYSTEM_KEY_DEBT)
    private val loanIn = Category(id = 4, name = "Debts & Loans", emoji = "🤝", colorHex = 0, type = TransactionType.INCOME, systemKey = Category.SYSTEM_KEY_DEBT)
    private val categories = listOf(food, salary, loanOut, loanIn).associateBy { it.id }
    private val overall = Budget(categoryId = null, limitAmount = 5000.0)

    private fun tx(amount: Double, category: Category, date: Long = day) =
        Transaction(amount = amount, note = "", categoryId = category.id, type = category.type, dateEpochDay = date)

    private fun overall(txs: List<Transaction>, debts: List<Debt> = emptyList()) =
        DimeAnalytics.calculateBudgetStatus(overall, txs, categories, today, allDebts = debts)

    @Test
    fun spendingLowersTheOverallBudgetAndIncomeLeavesItAlone() {
        val status = overall(listOf(tx(300.0, food), tx(1000.0, salary)))
        assertEquals(300.0, status.spent, 0.001)
        // Income received this cycle doesn't raise the limit unless asked to.
        assertEquals(5000.0, status.limit, 0.001)
        assertEquals(4700.0, status.remaining, 0.001)
    }

    @Test
    fun lendingIsTakenFromTheBudgetOnceAndComesBackAsItIsRepaid() {
        var debt = Debt(id = 1, personName = "Juan", note = "", totalAmount = 1000.0, direction = DebtDirection.OWED_TO_ME, createdEpochDay = day)
        val logs = mutableListOf(tx(1000.0, loanOut))

        // Lent: the logged loan isn't counted again on top of the money still owed.
        assertEquals(1000.0, overall(logs, listOf(debt)).spent, 0.001)

        // Paid back 400: only 600 is still out, and the repayment isn't counted as income.
        debt = DimeAnalytics.applyDebtPayment(debt, 400.0)
        logs += tx(400.0, loanIn)
        assertEquals(600.0, debt.remainingAmount, 0.001)
        assertFalse(debt.isSettled)
        val partly = overall(logs, listOf(debt))
        assertEquals(600.0, partly.spent, 0.001)
        assertEquals(5000.0, partly.limit, 0.001)

        // Paid back the rest: settled, and the budget is whole again.
        debt = DimeAnalytics.applyDebtPayment(debt, 600.0)
        logs += tx(600.0, loanIn)
        assertTrue(debt.isSettled)
        assertEquals(0.0, overall(logs, listOf(debt)).spent, 0.001)
    }

    @Test
    fun aPaymentNeverGoesPastWhatIsOwed() {
        val debt = Debt(personName = "Maria", note = "", totalAmount = 500.0, paidAmount = 200.0)
        val paid = DimeAnalytics.applyDebtPayment(debt, 5000.0)
        assertEquals(500.0, paid.paidAmount, 0.001)
        assertTrue(paid.isSettled)
        assertEquals(0.0, paid.remainingAmount, 0.001)
    }

    @Test
    fun borrowingAndPayingBackLeaveTheBudgetAlone() {
        val debt = Debt(personName = "Ate Liza", note = "", totalAmount = 2000.0, direction = DebtDirection.I_OWE, createdEpochDay = day)
        // Borrowed money isn't income to spend from.
        val borrowed = overall(listOf(tx(2000.0, loanIn)), listOf(debt))
        assertEquals(0.0, borrowed.spent, 0.001)
        assertEquals(5000.0, borrowed.limit, 0.001)
        // Paying it back isn't spending either.
        val repaid = DimeAnalytics.applyDebtPayment(debt, 2000.0)
        val after = overall(listOf(tx(2000.0, loanIn), tx(2000.0, loanOut)), listOf(repaid))
        assertEquals(0.0, after.spent, 0.001)
        assertEquals(5000.0, after.limit, 0.001)
    }

    @Test
    fun aCategoryBudgetCountsOnlyItsCategory() {
        val foodBudget = Budget(categoryId = food.id, limitAmount = 1000.0)
        val lent = Debt(personName = "Juan", note = "", totalAmount = 700.0, direction = DebtDirection.OWED_TO_ME)
        val status = DimeAnalytics.calculateBudgetStatus(
            foodBudget, listOf(tx(250.0, food), tx(900.0, salary), tx(700.0, loanOut)), categories, today, allDebts = listOf(lent)
        )
        assertEquals(250.0, status.spent, 0.001)
        assertEquals(1000.0, status.limit, 0.001)
    }

    @Test
    fun scheduledExpensesAreNotSpentYet() {
        val later = today.plusDays(5).toEpochDay()
        val status = overall(listOf(tx(100.0, food), tx(400.0, food, later)))
        assertEquals(100.0, status.spent, 0.001)
    }
}
