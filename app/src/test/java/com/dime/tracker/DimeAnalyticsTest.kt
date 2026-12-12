package com.dime.tracker

import com.dime.tracker.data.BaryaRepository
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetPeriod
import com.dime.tracker.model.Category
import com.dime.tracker.model.CurrencyOption
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LogSummaryMode
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

private class FakeBaryaRepository : BaryaRepository {
    override val categories = MutableStateFlow(
        listOf(
            Category(id = 1L, name = "Food", emoji = "🍔", colorHex = 0xFFFE724EL, type = TransactionType.EXPENSE, isDefault = true)
        )
    )
    override val transactions = MutableStateFlow<List<Transaction>>(emptyList())
    override val budgets = MutableStateFlow<List<Budget>>(emptyList())
    override val debts = MutableStateFlow<List<Debt>>(emptyList())
    override val settings: StateFlow<AppSettings>
        get() = _settings
    private val _settings = MutableStateFlow(AppSettings())

    override fun refreshAll() = Unit
    override fun saveTransaction(tx: Transaction) {
        val id = if (tx.id == 0L) (transactions.value.size + 1L) else tx.id
        transactions.value = transactions.value.filterNot { it.id == id } + tx.copy(id = id)
    }
    override fun deleteTransaction(txId: Long) {
        transactions.value = transactions.value.filterNot { it.id == txId }
    }
    override fun addCategory(category: Category, onCreated: ((Long) -> Unit)?) {
        val newId = categories.value.size + 1L
        categories.value = categories.value + category.copy(id = newId)
        onCreated?.invoke(newId)
    }
    override fun deleteCategory(categoryId: Long, onResult: ((Boolean) -> Unit)?) {
        if (transactions.value.any { it.categoryId == categoryId }) {
            onResult?.invoke(false)
            return
        }
        categories.value = categories.value.filterNot { it.id == categoryId }
        onResult?.invoke(true)
    }
    override fun saveBudget(budget: Budget) {
        val id = if (budget.id == 0L) (budgets.value.size + 1L) else budget.id
        budgets.value = budgets.value.filterNot { it.categoryId == budget.categoryId } + budget.copy(id = id)
    }
    override fun deleteBudget(budgetId: Long) {
        budgets.value = budgets.value.filterNot { it.id == budgetId }
    }
    override fun saveDebt(debt: Debt) {
        val id = if (debt.id == 0L) (debts.value.size + 1L) else debt.id
        debts.value = debts.value.filterNot { it.id == id } + debt.copy(id = id)
    }
    override fun deleteDebt(debtId: Long) {
        debts.value = debts.value.filterNot { it.id == debtId }
    }
    override fun clearAllData() {
        transactions.value = emptyList()
        budgets.value = emptyList()
        debts.value = emptyList()
    }
    override fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _settings.value = transform(_settings.value)
    }
}

class DimeAnalyticsTest {

    private val foodCat = Category(id = 1L, name = "Food", emoji = "🍔", colorHex = 0xFFFE724EL, type = TransactionType.EXPENSE)
    private val coffeeCat = Category(id = 2L, name = "Coffee", emoji = "☕", colorHex = 0xFFFDBC3BL, type = TransactionType.EXPENSE)
    private val salaryCat = Category(id = 3L, name = "Paycheck", emoji = "💼", colorHex = 0xFF3BB19FL, type = TransactionType.INCOME)
    private val categoriesById = mapOf(1L to foodCat, 2L to coffeeCat, 3L to salaryCat)

    @Test
    fun splitAndFormatCurrency_handlesDualTonePartsAndZeroDecimalCurrencies() {
        val parts = DimeAnalytics.splitCurrency(1250.5, CurrencyOption.PHP, showCents = true)
        assertEquals("₱", parts.prefix)
        assertEquals("1,250.50", parts.digits)

        val smartWhole = DimeAnalytics.splitCurrency(1200.0, CurrencyOption.PHP, showCents = true, smartOmitZeroCents = true)
        assertEquals("1,200", smartWhole.digits)

        assertEquals("₱1,251", DimeAnalytics.formatCurrency(1250.5, CurrencyOption.PHP, showCents = false))
        assertEquals("+₱500.00", DimeAnalytics.formatCurrency(500.0, CurrencyOption.PHP, showCents = true, signed = true))
        assertEquals("-₱250.00", DimeAnalytics.formatCurrency(-250.0, CurrencyOption.PHP, showCents = true))
        assertEquals("¥3,400", DimeAnalytics.formatCurrency(3400.0, CurrencyOption.JPY, showCents = true))
    }

    @Test
    fun evaluateCalculatorExpression_computesDimeOperatorRowSums() {
        val splitDinner = DimeAnalytics.evaluateCalculatorExpression("86.40÷3")
        assertNotNull(splitDinner)
        assertEquals(28.80, splitDinner!!, 0.001)

        val combined = DimeAnalytics.evaluateCalculatorExpression("120+45×2−10")
        assertNotNull(combined)
        assertEquals(200.0, combined!!, 0.001)
    }

    @Test
    fun calculateSparklineAndUpcomingPreview_matchDimeBehavior() {
        val d1 = LocalDate.of(2026, 12, 10)
        val d2 = LocalDate.of(2026, 12, 11)
        val today = LocalDate.of(2026, 12, 12)
        val txs = listOf(
            Transaction(id = 1L, amount = 1000.0, note = "Gig", categoryId = 3L, type = TransactionType.INCOME, dateEpochDay = d1.toEpochDay()),
            Transaction(id = 2L, amount = 300.0, note = "Lunch", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = d2.toEpochDay(), repeatCycle = RepeatCycle.MONTHLY)
        )

        val netPoints = DimeAnalytics.calculateSparklinePoints(txs, LogSummaryMode.NET_TOTAL)
        assertEquals(listOf(1000.0, 700.0), netPoints)

        val upcoming = DimeAnalytics.buildUpcomingPreviewList(txs, today)
        assertEquals(1, upcoming.size)
        assertEquals(LocalDate.of(2027, 1, 11), upcoming.single().localDate)
    }

    @Test
    fun calculateCategoryBreakdown_computesPercentagesAndSorting() {
        val day = LocalDate.of(2026, 12, 12).toEpochDay()
        val txs = listOf(
            Transaction(id = 1, amount = 300.0, note = "Lunch", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = day),
            Transaction(id = 2, amount = 100.0, note = "Latte", categoryId = 2L, type = TransactionType.EXPENSE, dateEpochDay = day),
            Transaction(id = 3, amount = 5000.0, note = "Pay", categoryId = 3L, type = TransactionType.INCOME, dateEpochDay = day)
        )

        val breakdown = DimeAnalytics.calculateCategoryBreakdown(txs, categoriesById, TransactionType.EXPENSE)
        assertEquals(2, breakdown.size)
        assertEquals("Food", breakdown[0].category.name)
        assertEquals(75.0f, breakdown[0].percentage, 0.01f)
        assertEquals("Coffee", breakdown[1].category.name)
        assertEquals(25.0f, breakdown[1].percentage, 0.01f)
    }

    @Test
    fun calculateBudgetStatus_computesElapsedTickRemainingAndDailySafeAllowance() {
        val refDate = LocalDate.of(2026, 12, 12)
        val txs = listOf(
            Transaction(id = 1, amount = 4000.0, note = "Groceries", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = refDate.toEpochDay()),
            Transaction(id = 2, amount = 2000.0, note = "Coffee", categoryId = 2L, type = TransactionType.EXPENSE, dateEpochDay = refDate.minusDays(3).toEpochDay())
        )
        val overallBudget = Budget(id = 10L, categoryId = null, limitAmount = 10000.0, period = BudgetPeriod.MONTHLY)

        val status = DimeAnalytics.calculateBudgetStatus(
            budget = overallBudget,
            allTransactions = txs,
            categoriesById = categoriesById,
            referenceDate = refDate
        )

        assertEquals(6000.0, status.spent, 0.01)
        assertEquals(4000.0, status.remaining, 0.01)
        assertEquals(20, status.daysRemainingInPeriod)
        assertEquals(12f / 31f, status.elapsedPeriodRatio, 0.01f)
        assertEquals(200.0, status.dailySafeAllowance, 0.01)
        assertFalse(status.isOverBudget)
    }

    @Test
    fun findDueRecurringInstances_generatesMissingOccurrencesWithoutDuplicates() {
        val startDate = LocalDate.of(2026, 12, 1)
        val today = LocalDate.of(2026, 12, 15)
        val root = Transaction(
            id = 99L,
            amount = 150.0,
            note = "Weekly Bus Pass",
            categoryId = 1L,
            type = TransactionType.EXPENSE,
            dateEpochDay = startDate.toEpochDay(),
            repeatCycle = RepeatCycle.WEEKLY
        )

        val firstPass = DimeAnalytics.findDueRecurringInstances(listOf(root), today)
        assertEquals(2, firstPass.size)
        assertEquals(LocalDate.of(2026, 12, 8), firstPass[0].localDate)
        assertEquals(LocalDate.of(2026, 12, 15), firstPass[1].localDate)
        assertEquals(99L, firstPass[0].templateId)

        val secondPass = DimeAnalytics.findDueRecurringInstances(listOf(root) + firstPass, today)
        assertTrue(secondPass.isEmpty())
    }

    @Test
    fun debtSummaryAndRepayments_trackOtherPeoplesDebtAndOwnDebtAccurately() {
        val today = LocalDate.of(2026, 12, 13).toEpochDay()
        val marcoOwesMe = Debt(
            id = 1L,
            personName = "Marco",
            note = "Dinner split",
            totalAmount = 2000.0,
            paidAmount = 500.0,
            direction = DebtDirection.OWED_TO_ME,
            dueEpochDay = today - 2L
        )
        val iOweBea = Debt(
            id = 2L,
            personName = "Bea",
            note = "Concert ticket",
            totalAmount = 1200.0,
            paidAmount = 0.0,
            direction = DebtDirection.I_OWE,
            dueEpochDay = today + 5L
        )
        val settledPast = Debt(
            id = 3L,
            personName = "Carlo",
            note = "Coffee",
            totalAmount = 250.0,
            paidAmount = 250.0,
            direction = DebtDirection.OWED_TO_ME,
            isSettled = true
        )

        assertTrue(marcoOwesMe.isOverdue(today))
        assertFalse(iOweBea.isOverdue(today))
        assertFalse(settledPast.isOverdue(today))

        val summary = DimeAnalytics.calculateDebtSummary(listOf(marcoOwesMe, iOweBea, settledPast))
        assertEquals(1500.0, summary.totalOwedToMe, 0.01)
        assertEquals(1200.0, summary.totalIOwe, 0.01)
        assertEquals(300.0, summary.netPosition, 0.01)
        assertEquals(2, summary.activeCount)
        assertEquals(1, summary.settledCount)

        val partial = DimeAnalytics.applyDebtPayment(iOweBea, 400.0)
        assertFalse(partial.isSettled)
        assertEquals(800.0, partial.remainingAmount, 0.01)
        assertEquals(400f / 1200f, partial.progressRatio, 0.01f)

        val settled = DimeAnalytics.applyDebtPayment(partial, 800.0)
        assertTrue(settled.isSettled)
        assertEquals(0.0, settled.remainingAmount, 0.001)
        assertEquals(1.0f, settled.progressRatio, 0.001f)
    }

    @Test
    fun periodStepperAndFakeRepository_workEndToEnd() {
        val ref = LocalDate.of(2026, 12, 12)
        assertEquals("December 2026", DimeAnalytics.formatPeriodStepperTitle(TimePeriod.MONTH, ref, periodOffset = 0))
        assertEquals("November 2026", DimeAnalytics.formatPeriodStepperTitle(TimePeriod.MONTH, ref, periodOffset = -1))

        val repo = FakeBaryaRepository()
        var newCatId = 0L
        repo.addCategory(Category(name = "Snacks", emoji = "🍪", colorHex = 0xFFFDBC3BL, type = TransactionType.EXPENSE)) {
            newCatId = it
        }
        repo.saveTransaction(
            Transaction(amount = 95.0, note = "Cookie", categoryId = newCatId, type = TransactionType.EXPENSE, dateEpochDay = ref.toEpochDay())
        )
        repo.saveDebt(
            Debt(personName = "Ana", note = "Grab share", totalAmount = 320.0, direction = DebtDirection.OWED_TO_ME)
        )
        assertEquals(1, repo.debts.value.size)

        var deletedInUse = true
        repo.deleteCategory(newCatId) { deletedInUse = it }
        assertFalse("Category in use must not be deleted", deletedInUse)

        repo.clearAllData()
        assertTrue(repo.debts.value.isEmpty())

        var deletedUnused = false
        repo.deleteCategory(newCatId) { deletedUnused = it }
        assertTrue("Unused category can be deleted", deletedUnused)
    }
}
