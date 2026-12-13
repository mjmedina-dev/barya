package com.dime.tracker

import com.dime.tracker.data.BaryaRepository
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetCycleAnchor
import com.dime.tracker.model.BudgetPeriod
import com.dime.tracker.model.Category
import com.dime.tracker.model.CurrencyOption
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LogSummaryMode
import com.dime.tracker.model.PinHasher
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.widgets.BaryaWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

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
    fun customBudgetCycleRange_handles28thStartShortMonthClampingAndCustomWeekEnds() {
        // 1. User's example: Monthly budget starting on the 28th of the month
        val payDayBudget = Budget(
            id = 20L,
            categoryId = null,
            limitAmount = 15000.0,
            period = BudgetPeriod.MONTHLY,
            cycleAnchor = BudgetCycleAnchor.STARTS_ON,
            cycleDay = 28
        )

        // On Dec 13 (before Dec 28), active cycle is Nov 28 .. Dec 27
        val dec13 = LocalDate.of(2026, 12, 13)
        val txs = listOf(
            // Nov 27 is BEFORE cycle start -> excluded
            Transaction(id = 1, amount = 999.0, note = "Old", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = LocalDate.of(2026, 11, 27).toEpochDay()),
            // Nov 28 is ON cycle start -> included
            Transaction(id = 2, amount = 2500.0, note = "Rent part", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = LocalDate.of(2026, 11, 28).toEpochDay()),
            // Dec 13 -> included
            Transaction(id = 3, amount = 500.0, note = "Lunch", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = dec13.toEpochDay())
        )
        val statusBefore28 = DimeAnalytics.calculateBudgetStatus(
            budget = payDayBudget,
            allTransactions = txs,
            categoriesById = categoriesById,
            referenceDate = dec13
        )
        assertEquals(LocalDate.of(2026, 11, 28), statusBefore28.cycleStart)
        assertEquals(LocalDate.of(2026, 12, 27), statusBefore28.cycleEnd)
        assertEquals("28 Nov – 27 Dec", statusBefore28.cycleRangeLabel)
        assertEquals(3000.0, statusBefore28.spent, 0.01)
        assertEquals(15, statusBefore28.daysRemainingInPeriod)

        // On Dec 28, new cycle rolls over to Dec 28 .. Jan 27
        val (rollStart, rollEnd) = DimeAnalytics.budgetCycleRange(
            period = BudgetPeriod.MONTHLY,
            cycleAnchor = BudgetCycleAnchor.STARTS_ON,
            cycleDay = 28,
            referenceDate = LocalDate.of(2026, 12, 28)
        )
        assertEquals(LocalDate.of(2026, 12, 28), rollStart)
        assertEquals(LocalDate.of(2027, 1, 27), rollEnd)

        // 2. Monthly budget starting on 31st clamps cleanly in non-leap February (28 days)
        val (febStart, febEnd) = DimeAnalytics.budgetCycleRange(
            period = BudgetPeriod.MONTHLY,
            cycleAnchor = BudgetCycleAnchor.STARTS_ON,
            cycleDay = 31,
            referenceDate = LocalDate.of(2026, 2, 15)
        )
        assertEquals(LocalDate.of(2026, 1, 31), febStart)
        assertEquals(LocalDate.of(2026, 2, 27), febEnd)

        // 3. Monthly budget ending on 15th
        val (end15Start, end15End) = DimeAnalytics.budgetCycleRange(
            period = BudgetPeriod.MONTHLY,
            cycleAnchor = BudgetCycleAnchor.ENDS_ON,
            cycleDay = 15,
            referenceDate = LocalDate.of(2026, 12, 13)
        )
        assertEquals(LocalDate.of(2026, 11, 16), end15Start)
        assertEquals(LocalDate.of(2026, 12, 15), end15End)

        // 4. Weekly budget ending on Friday (ISO day 5) when today is Sunday Dec 13, 2026 -> Sat Dec 12 .. Fri Dec 18
        val (weekStart, weekEnd) = DimeAnalytics.budgetCycleRange(
            period = BudgetPeriod.WEEKLY,
            cycleAnchor = BudgetCycleAnchor.ENDS_ON,
            cycleDay = 5,
            referenceDate = dec13
        )
        assertEquals(LocalDate.of(2026, 12, 12), weekStart)
        assertEquals(LocalDate.of(2026, 12, 18), weekEnd)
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

    @Test
    fun recurringB02_deletedGeneratedInstanceStaysDeletedWhenRootAdvances() {
        val start = LocalDate.of(2026, 12, 1)
        val today = LocalDate.of(2026, 12, 15)
        // Root has already materialized through Dec 15; user deleted the Dec 8 and Dec 15 instances.
        val root = Transaction(
            id = 50L,
            amount = 200.0,
            note = "Gym",
            categoryId = 1L,
            type = TransactionType.EXPENSE,
            dateEpochDay = start.toEpochDay(),
            repeatCycle = RepeatCycle.WEEKLY,
            lastGeneratedEpochDay = today.toEpochDay()
        )
        assertTrue(DimeAnalytics.findDueRecurringInstances(listOf(root), today).isEmpty())

        // On Dec 22, only Dec 22 is generated — not the deleted Dec 8 or Dec 15 instances.
        val nextWeek = DimeAnalytics.findDueRecurringInstances(listOf(root), LocalDate.of(2026, 12, 22))
        assertEquals(1, nextWeek.size)
        assertEquals(LocalDate.of(2026, 12, 22), nextWeek.single().localDate)
    }

    @Test
    fun recurringB03_dailySeriesOlderThanOneYearStillGeneratesAndPreviewsTomorrow() {
        val start = LocalDate.of(2025, 1, 1)
        val today = LocalDate.of(2026, 12, 13) // > 700 days after start
        val root = Transaction(
            id = 60L,
            amount = 50.0,
            note = "Commute",
            categoryId = 1L,
            type = TransactionType.EXPENSE,
            dateEpochDay = start.toEpochDay(),
            repeatCycle = RepeatCycle.DAILY,
            lastGeneratedEpochDay = today.minusDays(2).toEpochDay()
        )

        val due = DimeAnalytics.findDueRecurringInstances(listOf(root), today)
        assertEquals(listOf(today.minusDays(1), today), due.map { it.localDate })

        val upcoming = DimeAnalytics.buildUpcomingPreviewList(listOf(root), today)
        assertEquals(1, upcoming.size)
        assertEquals(today.plusDays(1), upcoming.single().localDate)
    }

    @Test
    fun recurringB04_monthlyJan31DoesNotDriftAfterShortMonths() {
        val jan31 = LocalDate.of(2026, 1, 31)
        val root = Transaction(
            id = 70L,
            amount = 1000.0,
            note = "Rent",
            categoryId = 1L,
            type = TransactionType.EXPENSE,
            dateEpochDay = jan31.toEpochDay(),
            repeatCycle = RepeatCycle.MONTHLY
        )

        val due = DimeAnalytics.findDueRecurringInstances(listOf(root), LocalDate.of(2026, 5, 31))
        assertEquals(
            listOf(
                LocalDate.of(2026, 2, 28),
                LocalDate.of(2026, 3, 31),
                LocalDate.of(2026, 4, 30),
                LocalDate.of(2026, 5, 31)
            ),
            due.map { it.localDate }
        )

        // Leap year Feb 29 is also honored without drifting March
        val leapRoot = root.copy(dateEpochDay = LocalDate.of(2028, 1, 31).toEpochDay())
        val leapDue = DimeAnalytics.findDueRecurringInstances(listOf(leapRoot), LocalDate.of(2028, 3, 31))
        assertEquals(
            listOf(LocalDate.of(2028, 2, 29), LocalDate.of(2028, 3, 31)),
            leapDue.map { it.localDate }
        )
    }

    @Test
    fun pinHasherB05_saltsAndVerifiesCorrectly() {
        val h1 = PinHasher.hash("1234")
        val h2 = PinHasher.hash("1234")
        assertTrue(PinHasher.isHashed(h1))
        assertNotEquals("Each hash must use a fresh salt", h1, h2)
        assertTrue(PinHasher.verify("1234", h1))
        assertFalse(PinHasher.verify("0000", h1))
        assertFalse(PinHasher.isHashed("1234"))
        assertTrue("Legacy plaintext verifies once for migration", PinHasher.verify("1234", "1234"))
    }

    @Test
    fun budgetStatusB10AndB14_excludesFutureScheduledAndDebtTransfersFromOverallSpent() {
        val today = LocalDate.of(2026, 12, 12)
        val debtCat = Category(
            id = 9L,
            name = "Debts & Loans",
            emoji = "🤝",
            colorHex = 0xFF859977L,
            type = TransactionType.EXPENSE,
            isDefault = true,
            systemKey = Category.SYSTEM_KEY_DEBT
        )
        val cats = categoriesById + (9L to debtCat)
        val txs = listOf(
            Transaction(id = 1, amount = 500.0, note = "Lunch", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = today.toEpochDay()),
            Transaction(id = 2, amount = 1200.0, note = "Future bill", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = today.plusDays(5).toEpochDay()),
            Transaction(id = 3, amount = 3000.0, note = "Lent to Marco", categoryId = 9L, type = TransactionType.EXPENSE, dateEpochDay = today.toEpochDay())
        )
        val overall = Budget(id = 1L, categoryId = null, limitAmount = 5000.0, period = BudgetPeriod.MONTHLY)
        val status = DimeAnalytics.calculateBudgetStatus(overall, txs, cats, today)

        assertEquals(500.0, status.spent, 0.01)
        assertEquals(1200.0, status.scheduled, 0.01)
        assertEquals(4500.0, status.remaining, 0.01)
    }

    @Test
    fun budgetAlertLevelAndPace_classifyThresholdsCorrectly() {
        assertNull(DimeAnalytics.budgetAlertLevel(0.49f))
        assertEquals(50, DimeAnalytics.budgetAlertLevel(0.50f))
        assertEquals(80, DimeAnalytics.budgetAlertLevel(0.85f))
        assertEquals(100, DimeAnalytics.budgetAlertLevel(1.05f))

        val base = Budget(id = 1L, categoryId = null, limitAmount = 1000.0, period = BudgetPeriod.MONTHLY)
        val onTrack = DimeAnalytics.calculateBudgetStatus(
            base,
            listOf(Transaction(id = 1, amount = 300.0, note = "A", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = LocalDate.of(2026, 12, 15).toEpochDay())),
            categoriesById,
            LocalDate.of(2026, 12, 15)
        )
        val ahead = DimeAnalytics.calculateBudgetStatus(
            base,
            listOf(Transaction(id = 1, amount = 800.0, note = "A", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = LocalDate.of(2026, 12, 10).toEpochDay())),
            categoriesById,
            LocalDate.of(2026, 12, 10)
        )
        val over = DimeAnalytics.calculateBudgetStatus(
            base,
            listOf(Transaction(id = 1, amount = 1200.0, note = "A", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = LocalDate.of(2026, 12, 10).toEpochDay())),
            categoriesById,
            LocalDate.of(2026, 12, 10)
        )
        assertEquals(DimeAnalytics.BudgetPace.ON_TRACK, DimeAnalytics.budgetPace(onTrack))
        assertEquals(DimeAnalytics.BudgetPace.AHEAD, DimeAnalytics.budgetPace(ahead))
        assertEquals(DimeAnalytics.BudgetPace.OVER, DimeAnalytics.budgetPace(over))
    }

    @Test
    fun csvExportAndImportB20AndF2_neutralizesFormulasAndRoundTrips() {
        val day = LocalDate.of(2026, 12, 12).toEpochDay()
        val txs = listOf(
            Transaction(id = 1, amount = 125.50, note = "=SUM(A1:A2), \"quoted\"", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = day),
            Transaction(id = 2, amount = 5000.0, note = "+bonus", categoryId = 3L, type = TransactionType.INCOME, dateEpochDay = day)
        )
        val csv = DimeAnalytics.exportToCsv(txs, categoriesById, "PHP")
        assertTrue("Formula cells must be apostrophe-prefixed", csv.contains("\"'=SUM(A1:A2), \"\"quoted\"\"\""))
        assertTrue("Leading + must be apostrophe-prefixed", csv.contains("\"'+bonus\""))

        val imported = DimeAnalytics.parseCsvImport(csv)
        assertEquals(0, imported.skippedLines)
        assertEquals(2, imported.rows.size)
        assertEquals("=SUM(A1:A2), \"quoted\"", imported.rows[0].note)
        assertEquals(125.50, imported.rows[0].amount, 0.001)
        assertEquals(TransactionType.EXPENSE, imported.rows[0].type)
        assertEquals(TransactionType.INCOME, imported.rows[1].type)

        // Generic bank CSV without Type column: negative = expense, positive = income
        val bankCsv = "Date,Description,Amount\n12/13/2026,Coffee,-150.00\n12/13/2026,Refund,75.00\nbad,row,abc"
        val bankParsed = DimeAnalytics.parseCsvImport(bankCsv)
        assertEquals(1, bankParsed.skippedLines)
        assertEquals(2, bankParsed.rows.size)
        assertEquals(TransactionType.EXPENSE, bankParsed.rows[0].type)
        assertEquals(150.0, bankParsed.rows[0].amount, 0.001)
        assertEquals(TransactionType.INCOME, bankParsed.rows[1].type)
    }

    @Test
    fun reminderTriggerAndMidnight_handleDstTransitionsAccurately() {
        val ny = ZoneId.of("America/New_York")
        // Spring forward: 2026-03-08 02:00 jumps to 03:00 (23-hour day)
        val beforeSpring = ZonedDateTime.of(2026, 3, 7, 21, 0, 0, 0, ny).toInstant().toEpochMilli()
        val nextTrigger = DimeAnalytics.computeNextReminderTriggerMillis(beforeSpring, ny, hour = 20, minute = 0)
        val triggerZdt = java.time.Instant.ofEpochMilli(nextTrigger).atZone(ny)
        assertEquals(LocalDate.of(2026, 3, 8), triggerZdt.toLocalDate())
        assertEquals(20, triggerZdt.hour)
        assertEquals(0, triggerZdt.minute)

        val nextMidnight = DimeAnalytics.nextLocalMidnightMillis(beforeSpring, ny)
        val midnightZdt = java.time.Instant.ofEpochMilli(nextMidnight).atZone(ny)
        assertEquals(LocalDate.of(2026, 3, 8), midnightZdt.toLocalDate())
        assertEquals(0, midnightZdt.hour)
    }

    @Test
    fun widgetSizeClassMapping_selectsExpectedLayoutForAllSizes() {
        assertEquals(BaryaWidgetUpdater.SizeClass.TINY, BaryaWidgetUpdater.sizeClassFor(110, 50))
        assertEquals(BaryaWidgetUpdater.SizeClass.SMALL, BaryaWidgetUpdater.sizeClassFor(150, 110))
        assertEquals(BaryaWidgetUpdater.SizeClass.FULL, BaryaWidgetUpdater.sizeClassFor(250, 110))
        assertEquals(BaryaWidgetUpdater.SizeClass.LARGE, BaryaWidgetUpdater.sizeClassFor(250, 200))
    }

    @Test
    fun extractLastGrapheme_preservesMultiCodepointKeyboardEmojis() {
        assertEquals("🧋", com.dime.tracker.model.DimeColorPalette.extractLastGrapheme("🍔🧋"))
        assertEquals("🏋️", com.dime.tracker.model.DimeColorPalette.extractLastGrapheme("🍔🏋️"))
        assertEquals("🇵🇭", com.dime.tracker.model.DimeColorPalette.extractLastGrapheme("🇵🇭"))
        assertNull(com.dime.tracker.model.DimeColorPalette.extractLastGrapheme("   "))
        // Cursor before existing emoji (e.g. "🌮🍔") or after ("🍔🌮") both pick the NEW emoji
        assertEquals("🌮", com.dime.tracker.model.DimeColorPalette.extractNewEmoji("🍔", "🌮🍔"))
        assertEquals("🌮", com.dime.tracker.model.DimeColorPalette.extractNewEmoji("🍔", "🍔🌮"))
        assertEquals("🫠", com.dime.tracker.model.DimeColorPalette.extractNewEmoji("🍔", "🫠"))
    }

    @Test
    fun overallBudget_deductsOwedToMeDebtsAndRestoresWhenSettled() {
        val today = LocalDate.of(2026, 12, 13)
        val txs = listOf(
            Transaction(id = 1, amount = 273.0, note = "Lunch", categoryId = 1L, type = TransactionType.EXPENSE, dateEpochDay = today.toEpochDay())
        )
        val overall = Budget(id = 1L, categoryId = null, limitAmount = 3456.0, period = BudgetPeriod.MONTHLY)
        val activeLent = Debt(id = 1L, personName = "Yue", note = "Food", totalAmount = 114.0, paidAmount = 0.0, direction = DebtDirection.OWED_TO_ME)
        val iOwe = Debt(id = 2L, personName = "Bea", note = "Ticket", totalAmount = 500.0, paidAmount = 0.0, direction = DebtDirection.I_OWE)

        // Active OWED_TO_ME deducts ₱114 from budget left; I_OWE does not
        val withLent = DimeAnalytics.calculateBudgetStatus(overall, txs, categoriesById, today, allDebts = listOf(activeLent, iOwe))
        assertEquals(114.0, withLent.lentOut, 0.01)
        assertEquals(387.0, withLent.spent, 0.01)
        assertEquals(3069.0, withLent.remaining, 0.01)

        // Partial repayment of ₱40 adds ₱40 back to budget left
        val partial = DimeAnalytics.applyDebtPayment(activeLent, 40.0)
        val afterPartial = DimeAnalytics.calculateBudgetStatus(overall, txs, categoriesById, today, allDebts = listOf(partial, iOwe))
        assertEquals(74.0, afterPartial.lentOut, 0.01)
        assertEquals(3109.0, afterPartial.remaining, 0.01)

        // Full settlement adds the rest back to budget left
        val settled = DimeAnalytics.applyDebtPayment(partial, 74.0)
        val afterSettled = DimeAnalytics.calculateBudgetStatus(overall, txs, categoriesById, today, allDebts = listOf(settled, iOwe))
        assertEquals(0.0, afterSettled.lentOut, 0.01)
        assertEquals(3183.0, afterSettled.remaining, 0.01)
    }
}
