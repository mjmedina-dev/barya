package com.dime.tracker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dime.tracker.data.BaryaRepository
import com.dime.tracker.data.OfflineFirstBaryaRepository
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetStatus
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DebtSummary
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LogSummaryMode
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.data.CsvImportSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * Intentionally unannotated with @Immutable per compose/references/performance.md line 66:
 * Strong Skipping compares List/Map fields by O(1) reference identity (`===`) instead of O(N) list equality.
 */
data class BaryaUiState(
    val categories: List<Category> = emptyList(),
    val categoriesById: Map<Long, Category> = emptyMap(),
    val transactions: List<Transaction> = emptyList(),
    val transactionsById: Map<Long, Transaction> = emptyMap(),
    val budgets: List<Budget> = emptyList(),
    val debts: List<Debt> = emptyList(),
    val debtSummary: DebtSummary = DebtSummary(),
    val settings: AppSettings = AppSettings(),
    val selectedPeriod: TimePeriod = TimePeriod.MONTH,
    val overallBudgetStatus: BudgetStatus? = null,
    val categoryBudgetStatuses: List<BudgetStatus> = emptyList(),
    val today: LocalDate = LocalDate.now()
)

class DimeViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: BaryaRepository = OfflineFirstBaryaRepository(application)
) : AndroidViewModel(application) {

    private val _selectedPeriod = MutableStateFlow(TimePeriod.MONTH)

    /**
     * "Today", re-emitted when the local date changes so budgets, days-left and "Today" labels
     * stay correct when the app is left open past midnight. [refreshDate] is also called on
     * resume and on time/zone changes.
     */
    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today

    init {
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val next = DimeAnalytics.nextLocalMidnightMillis(now, ZoneId.systemDefault())
                delay((next - now).coerceAtLeast(1_000L) + 1_000L)
                refreshDate()
            }
        }
    }

    fun refreshDate() {
        val now = LocalDate.now()
        if (now != _today.value) {
            _today.value = now
            repository.refreshAll() // materializes recurring transactions for the new day
        }
    }

    val uiState: StateFlow<BaryaUiState> = combine(
        combine(repository.categories, repository.transactions, repository.budgets) { c, t, b -> Triple(c, t, b) },
        combine(repository.debts, _today) { d, day -> d to day },
        repository.settings,
        _selectedPeriod
    ) { (categories, transactions, budgets), (debts, today), settings, period ->
        val catMap = categories.associateBy { it.id }
        val txMap = transactions.associateBy { it.id }

        val allStatuses = budgets.map { budget ->
            DimeAnalytics.calculateBudgetStatus(
                budget = budget,
                allTransactions = transactions,
                categoriesById = catMap,
                referenceDate = today,
                startWeekOnMonday = settings.startWeekOnMonday,
                allDebts = debts
            )
        }

        val overall = allStatuses.firstOrNull { it.budget.categoryId == null }
        val categoryStatuses = allStatuses.filter { it.budget.categoryId != null }
        val debtSummary = DimeAnalytics.calculateDebtSummary(debts)

        BaryaUiState(
            categories = categories,
            categoriesById = catMap,
            transactions = transactions,
            transactionsById = txMap,
            budgets = budgets,
            debts = debts,
            debtSummary = debtSummary,
            settings = settings,
            selectedPeriod = period,
            overallBudgetStatus = overall,
            categoryBudgetStatuses = categoryStatuses,
            today = today
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = BaryaUiState(settings = repository.settings.value)
        )

    fun selectPeriod(period: TimePeriod) {
        _selectedPeriod.value = period
    }

    fun selectLogSummaryMode(mode: LogSummaryMode) {
        repository.updateSettings { it.copy(logSummaryMode = mode) }
    }

    fun saveTransaction(tx: Transaction) {
        repository.saveTransaction(tx)
    }

    fun deleteTransaction(txId: Long) {
        repository.deleteTransaction(txId)
    }

    fun addCategory(category: Category, onCreated: ((Long) -> Unit)? = null) {
        repository.addCategory(category, onCreated)
    }

    fun updateCategory(category: Category) {
        repository.updateCategory(category)
    }

    fun deleteCategory(categoryId: Long, onResult: ((Boolean) -> Unit)? = null) {
        repository.deleteCategory(categoryId, onResult)
    }

    fun saveBudget(budget: Budget) {
        repository.saveBudget(budget)
    }

    fun deleteBudget(budgetId: Long) {
        repository.deleteBudget(budgetId)
    }

    fun saveDebt(debt: Debt, alsoLogTransaction: Boolean = false) {
        repository.saveDebt(debt)
        if (alsoLogTransaction && debt.id == 0L && debt.totalAmount > 0.0) {
            // Lending money out is cash leaving (Expense); borrowing money is cash received (Income)
            val txType = if (debt.direction == DebtDirection.OWED_TO_ME) {
                TransactionType.EXPENSE
            } else {
                TransactionType.INCOME
            }
            val defaultCatId = debtCategoryId(txType) ?: return
            val labelPrefix = if (debt.direction == DebtDirection.OWED_TO_ME) "Lent to" else "Borrowed from"
            val noteSuffix = if (debt.note.isNotBlank()) " (${debt.note})" else ""
            repository.saveTransaction(
                Transaction(
                    amount = debt.totalAmount,
                    note = "$labelPrefix ${debt.personName}$noteSuffix",
                    categoryId = defaultCatId,
                    type = txType,
                    dateEpochDay = debt.createdEpochDay
                )
            )
        }
    }

    fun recordDebtPayment(debt: Debt, paymentAmount: Double, alsoLogTransaction: Boolean) {
        if (paymentAmount <= 0.0) return
        val updated = DimeAnalytics.applyDebtPayment(debt, paymentAmount)
        repository.saveDebt(updated)

        if (alsoLogTransaction) {
            // Receiving repayment from someone = Income; paying back your own debt = Expense
            val txType = if (debt.direction == DebtDirection.OWED_TO_ME) {
                TransactionType.INCOME
            } else {
                TransactionType.EXPENSE
            }
            val defaultCatId = debtCategoryId(txType) ?: return
            val actionText = if (debt.direction == DebtDirection.OWED_TO_ME) {
                "Paid back by ${debt.personName}"
            } else {
                "Debt payment to ${debt.personName}"
            }
            repository.saveTransaction(
                Transaction(
                    amount = paymentAmount.coerceAtMost(debt.remainingAmount),
                    note = actionText,
                    categoryId = defaultCatId,
                    type = txType,
                    dateEpochDay = LocalDate.now().toEpochDay()
                )
            )
        }
    }

    /** Loan transfers go to the built-in "Debts & Loans" category, not the first category. */
    private fun debtCategoryId(type: TransactionType): Long? {
        val cats = repository.categories.value.filter { it.type == type }
        return (cats.firstOrNull { it.systemKey == Category.SYSTEM_KEY_DEBT } ?: cats.firstOrNull())?.id
    }

    fun restoreTransaction(tx: Transaction) {
        repository.restoreTransaction(tx)
    }

    suspend fun buildBackupJson(): String = repository.buildBackupJson()

    suspend fun restoreBackupJson(json: String): Int = repository.restoreBackupJson(json)

    suspend fun importCsv(text: String): CsvImportSummary = repository.importCsv(text)

    fun reopenDebt(debt: Debt) {
        repository.saveDebt(debt.copy(paidAmount = 0.0, isSettled = false))
    }

    fun deleteDebt(debtId: Long) {
        repository.deleteDebt(debtId)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        repository.updateSettings(transform)
    }

    fun clearAllData() {
        repository.clearAllData()
    }

    fun buildCsvExport(): String {
        val current = uiState.value
        return DimeAnalytics.exportToCsv(
            transactions = current.transactions,
            categoriesById = current.categoriesById,
            currencyCode = current.settings.currencyCode
        )
    }
}
