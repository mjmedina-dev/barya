package com.dime.tracker.data

import android.content.Context
import android.content.SharedPreferences
import com.dime.tracker.model.AppFontChoice
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LogSummaryMode
import com.dime.tracker.model.NumberEntryMode
import com.dime.tracker.model.ThemeMode
import com.dime.tracker.model.Transaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

interface BaryaRepository {
    val categories: StateFlow<List<Category>>
    val transactions: StateFlow<List<Transaction>>
    val budgets: StateFlow<List<Budget>>
    val debts: StateFlow<List<Debt>>
    val settings: StateFlow<AppSettings>

    fun refreshAll()
    fun saveTransaction(tx: Transaction)
    fun deleteTransaction(txId: Long)
    fun addCategory(category: Category, onCreated: ((Long) -> Unit)? = null)
    fun deleteCategory(categoryId: Long, onResult: ((Boolean) -> Unit)? = null)
    fun saveBudget(budget: Budget)
    fun deleteBudget(budgetId: Long)
    fun saveDebt(debt: Debt)
    fun deleteDebt(debtId: Long)
    fun clearAllData()
    fun updateSettings(transform: (AppSettings) -> AppSettings)
}

/**
 * 100% Off-Main-Thread SQLite WAL Repository:
 * Serializes all database reads/writes onto a single background IO dispatcher lane so
 * 120Hz UI animations and scroll frames never block on disk I/O.
 */
class OfflineFirstBaryaRepository(context: Context) : BaryaRepository {

    private val appContext = context.applicationContext
    private val db by lazy { DimeDatabase(appContext) }
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("dime_settings", Context.MODE_PRIVATE)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    override val categories: StateFlow<List<Category>> = _categories.asStateFlow()

    private val _transactions = MutableStateFlow<List<Transaction>>(emptyList())
    override val transactions: StateFlow<List<Transaction>> = _transactions.asStateFlow()

    private val _budgets = MutableStateFlow<List<Budget>>(emptyList())
    override val budgets: StateFlow<List<Budget>> = _budgets.asStateFlow()

    private val _debts = MutableStateFlow<List<Debt>>(emptyList())
    override val debts: StateFlow<List<Debt>> = _debts.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    init {
        refreshAll()
    }

    override fun refreshAll() {
        ioScope.launch {
            reloadFromDbSync()
        }
    }

    private fun reloadFromDbSync() {
        _categories.value = db.getAllCategories()
        val currentTx = db.getAllTransactions()
        val dueRecurring = DimeAnalytics.findDueRecurringInstances(currentTx, LocalDate.now())
        if (dueRecurring.isNotEmpty()) {
            dueRecurring.forEach { db.insertTransaction(it) }
            _transactions.value = db.getAllTransactions()
        } else {
            _transactions.value = currentTx
        }
        _budgets.value = db.getAllBudgets()
        _debts.value = db.getAllDebts()
    }

    override fun saveTransaction(tx: Transaction) {
        ioScope.launch {
            if (tx.id == 0L) db.insertTransaction(tx) else db.updateTransaction(tx)
            _transactions.value = db.getAllTransactions()
        }
    }

    override fun deleteTransaction(txId: Long) {
        ioScope.launch {
            db.deleteTransaction(txId)
            _transactions.value = db.getAllTransactions()
        }
    }

    override fun addCategory(category: Category, onCreated: ((Long) -> Unit)?) {
        ioScope.launch {
            val newId = db.insertCategory(category)
            _categories.value = db.getAllCategories()
            if (onCreated != null) {
                withContext(Dispatchers.Main.immediate) {
                    onCreated(newId)
                }
            }
        }
    }

    override fun deleteCategory(categoryId: Long, onResult: ((Boolean) -> Unit)?) {
        ioScope.launch {
            val inUse = _transactions.value.any { it.categoryId == categoryId }
            if (inUse) {
                if (onResult != null) {
                    withContext(Dispatchers.Main.immediate) {
                        onResult(false)
                    }
                }
            } else {
                db.deleteCategory(categoryId)
                _categories.value = db.getAllCategories()
                _budgets.value = db.getAllBudgets()
                if (onResult != null) {
                    withContext(Dispatchers.Main.immediate) {
                        onResult(true)
                    }
                }
            }
        }
    }

    override fun saveBudget(budget: Budget) {
        ioScope.launch {
            db.upsertBudget(budget)
            _budgets.value = db.getAllBudgets()
        }
    }

    override fun deleteBudget(budgetId: Long) {
        ioScope.launch {
            db.deleteBudget(budgetId)
            _budgets.value = db.getAllBudgets()
        }
    }

    override fun saveDebt(debt: Debt) {
        ioScope.launch {
            if (debt.id == 0L) db.insertDebt(debt) else db.updateDebt(debt)
            _debts.value = db.getAllDebts()
        }
    }

    override fun deleteDebt(debtId: Long) {
        ioScope.launch {
            db.deleteDebt(debtId)
            _debts.value = db.getAllDebts()
        }
    }

    override fun clearAllData() {
        ioScope.launch {
            db.clearAllUserData()
            reloadFromDbSync()
        }
    }

    override fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        ioScope.launch {
            prefs.edit()
                .putString("currency_code", updated.currencyCode)
                .putString("theme_mode", updated.themeMode.name)
                .putString("app_font", updated.appFont.name)
                .putString("number_entry_mode", updated.numberEntryMode.name)
                .putBoolean("start_week_monday", updated.startWeekOnMonday)
                .putString("passcode", updated.passcode)
                .putBoolean("show_cents", updated.showCents)
                .putBoolean("show_plus_minus", updated.showPlusMinusSign)
                .putBoolean("show_calculator", updated.showCalculator)
                .putBoolean("income_tracking", updated.incomeTracking)
                .putBoolean("show_upcoming", updated.showUpcomingLogs)
                .putBoolean("show_line_graph", updated.showLogLineGraph)
                .putBoolean("animated_charts", updated.animatedCharts)
                .putBoolean("haptics_enabled", updated.hapticsEnabled)
                .putString("log_summary_mode", updated.logSummaryMode.name)
                .apply()
        }
    }

    private fun loadSettings(): AppSettings {
        val currency = prefs.getString("currency_code", "PHP") ?: "PHP"
        val themeName = prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        val theme = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.SYSTEM)
        val fontName = prefs.getString("app_font", AppFontChoice.ROUNDED.name) ?: AppFontChoice.ROUNDED.name
        val font = runCatching { AppFontChoice.valueOf(fontName) }.getOrDefault(AppFontChoice.ROUNDED)
        val entryName = prefs.getString("number_entry_mode", NumberEntryMode.DECIMAL.name)
            ?: NumberEntryMode.DECIMAL.name
        val entryMode = runCatching { NumberEntryMode.valueOf(entryName) }.getOrDefault(NumberEntryMode.DECIMAL)
        val summaryName = prefs.getString("log_summary_mode", LogSummaryMode.TOTAL_SPENT.name)
            ?: LogSummaryMode.TOTAL_SPENT.name
        val summaryMode = runCatching { LogSummaryMode.valueOf(summaryName) }.getOrDefault(LogSummaryMode.TOTAL_SPENT)

        return AppSettings(
            currencyCode = currency,
            themeMode = theme,
            appFont = font,
            numberEntryMode = entryMode,
            startWeekOnMonday = prefs.getBoolean("start_week_monday", true),
            passcode = prefs.getString("passcode", "") ?: "",
            showCents = prefs.getBoolean("show_cents", true),
            showPlusMinusSign = prefs.getBoolean("show_plus_minus", true),
            showCalculator = prefs.getBoolean("show_calculator", true),
            incomeTracking = prefs.getBoolean("income_tracking", true),
            showUpcomingLogs = prefs.getBoolean("show_upcoming", true),
            showLogLineGraph = prefs.getBoolean("show_line_graph", false),
            animatedCharts = prefs.getBoolean("animated_charts", true),
            hapticsEnabled = prefs.getBoolean("haptics_enabled", true),
            logSummaryMode = summaryMode
        )
    }
}
