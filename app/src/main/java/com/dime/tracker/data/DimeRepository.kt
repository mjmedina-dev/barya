package com.dime.tracker.data

import android.content.Context
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.DimeColorPalette
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Transaction
import com.dime.tracker.reminders.BaryaAlerts
import com.dime.tracker.reminders.BaryaReminderScheduler
import com.dime.tracker.widgets.BaryaWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class CsvImportSummary(val imported: Int, val skipped: Int, val createdCategories: Int)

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
    fun updateCategory(category: Category) = Unit
    fun deleteCategory(categoryId: Long, onResult: ((Boolean) -> Unit)? = null)
    fun saveBudget(budget: Budget)
    fun deleteBudget(budgetId: Long)
    fun saveDebt(debt: Debt)
    fun deleteDebt(debtId: Long)
    fun clearAllData()
    fun updateSettings(transform: (AppSettings) -> AppSettings)

    /** Re-inserts a transaction removed by [deleteTransaction] (Undo), keeping its id. */
    fun restoreTransaction(tx: Transaction) = saveTransaction(tx.copy(id = 0L))
    suspend fun buildBackupJson(): String = throw UnsupportedOperationException()
    suspend fun restoreBackupJson(json: String): Int = throw UnsupportedOperationException()
    suspend fun importCsv(text: String): CsvImportSummary = throw UnsupportedOperationException()
}

/**
 * Off-main-thread SQLite repository. All database reads/writes are serialized onto a single
 * background IO lane, so UI frames never block on disk I/O and writes never interleave.
 */
class OfflineFirstBaryaRepository(context: Context) : BaryaRepository {

    private val appContext = context.applicationContext
    private val db by lazy { DimeDatabase.get(appContext) }
    private val prefs = SettingsStore.prefs(appContext)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val ioDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    override val categories: StateFlow<List<Category>> = _categories.asStateFlow()

    private val _transactions = MutableStateFlow<List<Transaction>>(emptyList())
    override val transactions: StateFlow<List<Transaction>> = _transactions.asStateFlow()

    private val _budgets = MutableStateFlow<List<Budget>>(emptyList())
    override val budgets: StateFlow<List<Budget>> = _budgets.asStateFlow()

    private val _debts = MutableStateFlow<List<Debt>>(emptyList())
    override val debts: StateFlow<List<Debt>> = _debts.asStateFlow()

    private val _settings = MutableStateFlow(SettingsStore.load(prefs))
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    init {
        refreshAll()
    }

    override fun refreshAll() {
        ioScope.launch { reloadFromDbSync() }
    }

    private fun reloadFromDbSync() {
        db.materializeDueRecurring(LocalDate.now())
        _categories.value = db.getAllCategories()
        _transactions.value = db.getAllTransactions()
        _budgets.value = db.getAllBudgets()
        _debts.value = db.getAllDebts()
        refreshWidgets()
    }

    private fun refreshWidgets() {
        runCatching { BaryaWidgetUpdater.updateAllSync(appContext) }
    }

    override fun saveTransaction(tx: Transaction) {
        ioScope.launch {
            // Turning a generated instance into a repeating one makes it a new series root.
            val normalized = if (tx.repeatCycle != RepeatCycle.NONE && tx.templateId != null) {
                tx.copy(templateId = null, lastGeneratedEpochDay = null)
            } else tx
            if (normalized.id == 0L) db.insertTransaction(normalized) else db.updateTransaction(normalized)
            // A new or back-dated series may already have due instances.
            if (normalized.repeatCycle != RepeatCycle.NONE) db.materializeDueRecurring(LocalDate.now())
            _transactions.value = db.getAllTransactions()
            runCatching {
                BaryaAlerts.checkBudgetThresholds(
                    context = appContext,
                    settings = _settings.value,
                    budgets = _budgets.value,
                    transactions = _transactions.value,
                    categoriesById = _categories.value.associateBy { it.id },
                    debts = _debts.value
                )
            }
            refreshWidgets()
        }
    }

    override fun deleteTransaction(txId: Long) {
        ioScope.launch {
            db.deleteTransaction(txId)
            _transactions.value = db.getAllTransactions()
            refreshWidgets()
        }
    }

    override fun restoreTransaction(tx: Transaction) {
        ioScope.launch {
            db.inTransaction {
                insert("transactions", null, android.content.ContentValues().apply {
                    put("id", tx.id)
                    put("amount", tx.amount)
                    put("note", tx.note)
                    put("category_id", tx.categoryId)
                    put("type", tx.type.name)
                    put("date_epoch_day", tx.dateEpochDay)
                    put("created_at_millis", tx.createdAtMillis)
                    put("repeat_cycle", tx.repeatCycle.name)
                    if (tx.templateId != null) put("template_id", tx.templateId) else putNull("template_id")
                    if (tx.lastGeneratedEpochDay != null) put("last_generated_epoch_day", tx.lastGeneratedEpochDay)
                    else putNull("last_generated_epoch_day")
                })
            }
            _transactions.value = db.getAllTransactions()
            refreshWidgets()
        }
    }

    override fun addCategory(category: Category, onCreated: ((Long) -> Unit)?) {
        ioScope.launch {
            val newId = db.insertCategory(category)
            _categories.value = db.getAllCategories()
            refreshWidgets()
            if (onCreated != null) {
                withContext(Dispatchers.Main.immediate) { onCreated(newId) }
            }
        }
    }

    override fun updateCategory(category: Category) {
        ioScope.launch {
            db.updateCategory(category)
            _categories.value = db.getAllCategories()
            refreshWidgets()
        }
    }

    override fun deleteCategory(categoryId: Long, onResult: ((Boolean) -> Unit)?) {
        ioScope.launch {
            val isSystem = _categories.value.firstOrNull { it.id == categoryId }?.systemKey != null
            val inUse = _transactions.value.any { it.categoryId == categoryId }
            val deleted = !inUse && !isSystem
            if (deleted) {
                db.deleteCategory(categoryId)
                _categories.value = db.getAllCategories()
                _budgets.value = db.getAllBudgets()
                refreshWidgets()
            }
            if (onResult != null) {
                withContext(Dispatchers.Main.immediate) { onResult(deleted) }
            }
        }
    }

    override fun saveBudget(budget: Budget) {
        ioScope.launch {
            db.upsertBudget(budget)
            _budgets.value = db.getAllBudgets()
            refreshWidgets()
        }
    }

    override fun deleteBudget(budgetId: Long) {
        ioScope.launch {
            db.deleteBudget(budgetId)
            _budgets.value = db.getAllBudgets()
            if (_settings.value.widgetBudgetId == budgetId) {
                _settings.update { it.copy(widgetBudgetId = null) }
                SettingsStore.save(prefs, _settings.value)
            }
            refreshWidgets()
        }
    }

    override fun saveDebt(debt: Debt) {
        ioScope.launch {
            if (debt.id == 0L) db.insertDebt(debt) else db.updateDebt(debt)
            _debts.value = db.getAllDebts()
            refreshWidgets()
        }
    }

    override fun deleteDebt(debtId: Long) {
        ioScope.launch {
            db.deleteDebt(debtId)
            _debts.value = db.getAllDebts()
            refreshWidgets()
        }
    }

    override fun clearAllData() {
        ioScope.launch {
            db.clearAllUserData()
            BaryaAlerts.clearAlertState(appContext)
            _settings.update { it.copy(widgetBudgetId = null) }
            SettingsStore.save(prefs, _settings.value)
            reloadFromDbSync()
        }
    }

    override fun updateSettings(transform: (AppSettings) -> AppSettings) {
        var prev: AppSettings? = null
        val updated = _settings.updateAndGetPrev { old -> prev = old; transform(old) }
        val before = prev ?: return
        ioScope.launch {
            SettingsStore.save(prefs, updated)
            if (before.reminderEnabled != updated.reminderEnabled ||
                before.reminderRandomTime != updated.reminderRandomTime ||
                before.reminderHour != updated.reminderHour ||
                before.reminderMinute != updated.reminderMinute
            ) {
                runCatching { BaryaReminderScheduler.syncSchedule(appContext, updated) }
            }
            if (before.billReminders != updated.billReminders || before.debtReminders != updated.debtReminders) {
                runCatching { BaryaReminderScheduler.syncDailyDigest(appContext, updated) }
            }
            val affectsWidgets = before.currencyCode != updated.currencyCode ||
                before.themeMode != updated.themeMode ||
                before.startWeekOnMonday != updated.startWeekOnMonday ||
                before.hideWidgetAmounts != updated.hideWidgetAmounts ||
                before.widgetBudgetId != updated.widgetBudgetId ||
                before.widgetStyle != updated.widgetStyle ||
                before.showCents != updated.showCents ||
                before.incomeTracking != updated.incomeTracking
            if (affectsWidgets) refreshWidgets()
        }
    }

    private inline fun MutableStateFlow<AppSettings>.updateAndGetPrev(
        transform: (AppSettings) -> AppSettings
    ): AppSettings {
        while (true) {
            val current = value
            val next = transform(current)
            if (compareAndSet(current, next)) return next
        }
    }

    // ------------------------------------------------------------ backup & import

    override suspend fun buildBackupJson(): String = withContext(ioDispatcher) {
        BackupCodec.encode(
            BackupCodec.Snapshot(
                categories = db.getAllCategories(),
                transactions = db.getAllTransactions(),
                budgets = db.getAllBudgets(),
                debts = db.getAllDebts(),
                settings = _settings.value
            )
        )
    }

    override suspend fun restoreBackupJson(json: String): Int = withContext(ioDispatcher) {
        val snapshot = BackupCodec.decode(json)
        db.replaceAll(snapshot.categories, snapshot.transactions, snapshot.budgets, snapshot.debts)
        _settings.update { current ->
            val restored = snapshot.settings
            if (restored != null) {
                current.copy(
                    currencyCode = restored.currencyCode,
                    startWeekOnMonday = restored.startWeekOnMonday,
                    showCents = restored.showCents,
                    incomeTracking = restored.incomeTracking,
                    widgetBudgetId = null
                )
            } else {
                current.copy(widgetBudgetId = null)
            }
        }
        SettingsStore.save(prefs, _settings.value)
        BaryaAlerts.clearAlertState(appContext)
        reloadFromDbSync()
        snapshot.transactions.size
    }

    override suspend fun importCsv(text: String): CsvImportSummary = withContext(ioDispatcher) {
        val parsed = DimeAnalytics.parseCsvImport(text)
        val existing = db.getAllCategories()
        val byKey = existing.associateBy { it.name.lowercase() to it.type }.toMutableMap()
        var created = 0
        val txs = parsed.rows.map { row ->
            val key = row.categoryName.lowercase() to row.type
            val cat = byKey[key] ?: run {
                val color = DimeColorPalette.categoryColors[(existing.size + created) % DimeColorPalette.categoryColors.size]
                val newCat = Category(name = row.categoryName, emoji = "🏷️", colorHex = color, type = row.type)
                val id = db.insertCategory(newCat)
                created++
                newCat.copy(id = id).also { byKey[key] = it }
            }
            Transaction(
                amount = row.amount,
                note = row.note,
                categoryId = cat.id,
                type = row.type,
                dateEpochDay = row.date.toEpochDay()
            )
        }
        db.insertTransactions(txs)
        reloadFromDbSync()
        CsvImportSummary(imported = txs.size, skipped = parsed.skippedLines, createdCategories = created)
    }
}
