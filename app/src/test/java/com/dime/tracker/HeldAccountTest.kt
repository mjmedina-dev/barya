package com.dime.tracker

import com.dime.tracker.model.Budget
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Accounts left out of the totals (held money, or the eye switched off) stay out of budgets and insights. */
class HeldAccountTest {
    private val today = LocalDate.of(2026, 12, 14)
    private val day = LocalDate.of(2026, 12, 10).toEpochDay()
    private val food = Category(id = 1, name = "Food", emoji = "🍔", colorHex = 0, type = TransactionType.EXPENSE)
    private val salary = Category(id = 2, name = "Salary", emoji = "💼", colorHex = 0, type = TransactionType.INCOME)
    private val heldIn = Category(id = 5, name = "Held Money", emoji = "🏠", colorHex = 0, type = TransactionType.INCOME, systemKey = Category.SYSTEM_KEY_HELD)
    private val categories = listOf(food, salary, heldIn).associateBy { it.id }

    private fun tx(amount: Double, category: Category, account: Long?) =
        Transaction(amount = amount, note = "", categoryId = category.id, type = category.type, dateEpochDay = day, accountId = account)

    @After
    fun reset() {
        DimeAnalytics.hiddenAccountIds = emptySet()
    }

    @Test
    fun entriesOnAHiddenAccountAreNotTheUsersOwn() {
        DimeAnalytics.hiddenAccountIds = setOf(3L)
        assertFalse(DimeAnalytics.isOwnEntry(tx(6000.0, salary, account = 3L), categories))
        assertTrue(DimeAnalytics.isOwnEntry(tx(6000.0, salary, account = 1L), categories))
        assertTrue(DimeAnalytics.isOwnEntry(tx(6000.0, salary, account = null), categories))
        // The held-money category is never the user's own, wherever it's logged.
        assertFalse(DimeAnalytics.isOwnEntry(tx(6000.0, heldIn, account = 1L), categories))
    }

    @Test
    fun hiddenAccountsStayOutOfBudgets() {
        val overall = Budget(categoryId = null, limitAmount = 10000.0)
        val txs = listOf(tx(1200.0, food, account = 3L), tx(300.0, food, account = 1L), tx(18000.0, salary, account = 3L))
        DimeAnalytics.hiddenAccountIds = setOf(3L)
        val hidden = DimeAnalytics.calculateBudgetStatus(overall, txs, categories, today, incomeAddsToBudget = true)
        assertEquals(300.0, hidden.spent, 0.001)
        assertEquals(10000.0, hidden.limit, 0.001)
        // Shown again (the eye on): it counts like any account.
        DimeAnalytics.hiddenAccountIds = emptySet()
        val shown = DimeAnalytics.calculateBudgetStatus(overall, txs, categories, today, incomeAddsToBudget = true)
        assertEquals(1500.0, shown.spent, 0.001)
    }

    private val dormDebt = Debt(id = 1, personName = "Dorm", note = "Mcdo", totalAmount = 99.0, direction = DebtDirection.I_OWE, managedAccountId = 2L)
    private fun payment(account: Long?, type: TransactionType = TransactionType.EXPENSE) =
        Transaction(amount = 99.0, note = "Debt payment to Dorm", categoryId = 7, type = type, dateEpochDay = day, accountId = account)

    @Test
    fun repayingAManagedAccountPutsTheMoneyBack() {
        // Dorm pays for a 99 lunch; the wallet earns 200 and pays the 99 back.
        val paid = payment(account = 1L)
        val returned = DimeAnalytics.managedCounterpart(paid, dormDebt, categoryId = 8)!!
        val flows = DimeAnalytics.accountNetFlows(listOf(tx(99.0, food, 2L), tx(200.0, salary, 1L), paid, returned), today)
        assertEquals(0.0, flows[2L] ?: 0.0, 0.001)
        assertEquals(101.0, flows[1L] ?: 0.0, 0.001)
        assertEquals(8L, returned.categoryId)
    }

    @Test
    fun aPaymentTakenBackLeavesTheManagedAccountAgain() {
        val undone = DimeAnalytics.managedCounterpart(payment(account = 1L, type = TransactionType.INCOME), dormDebt, categoryId = 7)!!
        assertEquals(TransactionType.EXPENSE, undone.type)
        assertEquals(2L, undone.accountId)
    }

    @Test
    fun otherPaymentsHaveNoCounterpart() {
        assertNull(DimeAnalytics.managedCounterpart(payment(account = 1L), dormDebt.copy(managedAccountId = null), 8))
        assertNull(DimeAnalytics.managedCounterpart(payment(account = 2L), dormDebt, 8))
        assertNull(DimeAnalytics.managedCounterpart(payment(account = null), dormDebt, 8))
    }
}
