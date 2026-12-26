package com.dime.tracker.data

import android.content.Context
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtLedger
import com.dime.tracker.model.Ledger
import com.dime.tracker.model.LedgerChange
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Series
import com.dime.tracker.model.SeriesScope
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

interface BaryaRepository {
    val categories: StateFlow<List<Category>>
    val transactions: StateFlow<List<Transaction>>
    val budgets: StateFlow<List<Budget>>
    val debts: StateFlow<List<Debt>>
    val settings: StateFlow<AppSettings>
    /** Accounts with their starting balances (the view model adds what has moved since). */
    val accounts: StateFlow<List<Account>>
    val goals: StateFlow<List<Goal>>
    /** Every goal's history, newest first. */
    val goalMoves: StateFlow<List<GoalMove>> get() = MutableStateFlow(emptyList())
    /** Newest first. */
    val transfers: StateFlow<List<Transfer>>

    fun refreshAll()
    /** [onSaved] gets the entry's id on the main thread. */
    fun saveTransaction(tx: Transaction, onSaved: ((Long) -> Unit)? = null)
    fun deleteTransaction(txId: Long)
    fun addCategory(category: Category, onCreated: ((Long) -> Unit)? = null)
    fun updateCategory(category: Category) = Unit
    /** Deletes a category, moving its entries to [moveToId]. Refused when it has entries and nowhere to move them, or is the last of its type. */
    fun deleteCategory(categoryId: Long, moveToId: Long? = null, onResult: ((Boolean) -> Unit)? = null)
    fun saveBudget(budget: Budget)
    fun deleteBudget(budgetId: Long)
    fun saveDebt(debt: Debt)
    /** Saves a debt and its linked entries and transfers in one step. */
    fun applyLedger(change: LedgerChange) = Unit
    fun deleteDebt(debtId: Long)
    fun clearAllData()
    fun updateSettings(transform: (AppSettings) -> AppSettings)

    /** [Account.balance] is the balance as shown on [today]; it's stored as the starting balance that leads to it. */
    fun saveAccount(account: Account, today: LocalDate)
    fun deleteAccount(accountId: Long)
    /**
     * The first launch's accounts and overall budget (null: none), saved in one step. [replacing] are the accounts an
     * earlier pass of setup saved, taken out first: going back and continuing again doesn't add them twice.
     * [onSaved] gets the new accounts' ids on the main thread.
     */
    fun saveStartingSetup(accounts: List<Account>, budget: Budget?, replacing: List<Long> = emptyList(), onSaved: (List<Long>) -> Unit = {})
    /** Moves money between two accounts as one transfer; [onMoved] gets it on the main thread, for Undo. */
    fun moveMoney(fromAccountId: Long, toAccountId: Long, amount: Double, today: LocalDate, onMoved: (Transfer) -> Unit = {})
    /** Deleting a transfer moves the money back. */
    fun deleteTransfer(transferId: Long)
    /** Brings back a deleted transfer under its id (Undo). */
    fun restoreTransfer(transfer: Transfer)
    /** Saves a goal; if [accountId] is set, any change in [Goal.savedAmount] moves from/to that account. */
    fun saveGoal(goal: Goal, accountId: Long? = null)
    /** Into a goal (positive [amount]) or out of it (negative), from or into [accountId] (null: no account). */
    fun moveGoalMoney(goalId: Long, amount: Double, accountId: Long?)
    /** Deletes a goal, putting what it holds back into [returnToAccountId] (null: nowhere). */
    fun deleteGoal(goalId: Long, returnToAccountId: Long?)

    /** Re-inserts a transaction removed by [deleteTransaction] (Undo), keeping its id. */
    fun restoreTransaction(tx: Transaction) = saveTransaction(tx.copy(id = 0L))
    suspend fun buildBackupJson(): String = throw UnsupportedOperationException()
    suspend fun restoreBackupJson(json: String): Int = throw UnsupportedOperationException()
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

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    override val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    private val _goals = MutableStateFlow<List<Goal>>(emptyList())
    override val goals: StateFlow<List<Goal>> = _goals.asStateFlow()

    private val _goalMoves = MutableStateFlow<List<GoalMove>>(emptyList())
    override val goalMoves: StateFlow<List<GoalMove>> = _goalMoves.asStateFlow()

    private val _transfers = MutableStateFlow<List<Transfer>>(emptyList())
    override val transfers: StateFlow<List<Transfer>> = _transfers.asStateFlow()

    /** The day the loaded lists last had that day's recurring entries added. Declared before [init] starts loading. */
    @Volatile private var loadedDay: LocalDate? = null

    private companion object {
        const val KEY_DEBTS_LINKED = "debts_linked"
    }

    init {
        refreshAll()
        // A PIN an old version saved as typed is hashed here, off the main thread.
        ioScope.launch {
            runCatching { SettingsStore.migrateLegacyPin(prefs) }.getOrNull()?.let { hashed ->
                _settings.update { it.copy(passcode = hashed) }
            }
        }
    }

    override fun refreshAll() {
        ioScope.launch { reloadFromDbSync() }
    }

    private fun reloadFromDbSync() {
        val today = LocalDate.now()
        val charged = db.materializeDueRecurring(today)
        loadedDay = today
        linkOlderDebts()
        // All read first, then shown together: the screens are worked out once, not again after every table.
        val categories = db.getAllCategories()
        val transactions = db.getAllTransactions()
        val budgets = db.getAllBudgets()
        val debts = db.getAllDebts()
        val accounts = db.getAllAccounts()
        val goals = db.getAllGoals()
        val goalMoves = db.getAllGoalMoves()
        val transfers = db.getAllTransfers()
        _categories.value = categories
        _transactions.value = transactions
        _budgets.value = budgets
        _debts.value = debts
        _accounts.value = accounts
        _goals.value = goals
        _goalMoves.value = goalMoves
        _transfers.value = transfers
        refreshWidgets()
        // A bill logged by itself can use up a budget too.
        if (charged > 0) checkBudgets()
    }

    private fun checkBudgets() {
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
    }

    /**
     * Redraws widgets from what is already loaded here, instead of reading the whole database again.
     * After midnight the lists can miss the new day's recurring entries (the midnight alarm adds them
     * to the database only), so until the next reload the widgets read the database themselves.
     */
    private fun refreshWidgets() {
        runCatching {
            val loaded = if (loadedDay == LocalDate.now()) {
                BaryaWidgetUpdater.Loaded(
                    transactions = _transactions.value,
                    categories = _categories.value,
                    settings = _settings.value
                )
            } else null
            BaryaWidgetUpdater.updateAllSync(appContext, loaded = loaded)
        }
    }

    override fun saveTransaction(tx: Transaction, onSaved: ((Long) -> Unit)?) {
        ioScope.launch {
            val changed = Series.edit(_transactions.value, tx, SeriesScope.THIS, LocalDate.now())
            changed.drop(1).forEach(db::updateTransaction)
            val normalized = changed.first()
            val id = if (normalized.id == 0L) {
                // First in its day, even when an entry there carries a later time (a backup, a changed clock).
                val latest = _transactions.value.filter { it.dateEpochDay == normalized.dateEpochDay }.maxOfOrNull { it.createdAtMillis } ?: 0L
                db.insertTransaction(normalized.copy(createdAtMillis = maxOf(normalized.createdAtMillis, latest + 1)))
            } else {
                db.updateTransaction(normalized)
                normalized.id
            }
            // A new or back-dated series may already have due instances.
            if (normalized.repeatCycle != RepeatCycle.NONE) db.materializeDueRecurring(LocalDate.now())
            _transactions.value = db.getAllTransactions()
            if (onSaved != null) withContext(Dispatchers.Main.immediate) { onSaved(id) }
            checkBudgets()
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
            // Same columns as any save, so Undo also puts the money back in its account.
            db.restoreTransaction(tx)
            if (tx.repeatCycle != RepeatCycle.NONE) db.materializeDueRecurring(LocalDate.now())
            _transactions.value = db.getAllTransactions()
            refreshWidgets()
        }
    }

    override fun addCategory(category: Category, onCreated: ((Long) -> Unit)?) {
        ioScope.launch {
            val newId = db.insertCategory(category)
            _categories.value = db.getAllCategories()
            // Before the widgets, which take a while to draw: the new category is picked at once.
            if (onCreated != null) {
                withContext(Dispatchers.Main.immediate) { onCreated(newId) }
            }
            refreshWidgets()
        }
    }

    override fun updateCategory(category: Category) {
        ioScope.launch {
            db.updateCategory(category)
            _categories.value = db.getAllCategories()
            refreshWidgets()
        }
    }

    override fun deleteCategory(categoryId: Long, moveToId: Long?, onResult: ((Boolean) -> Unit)?) {
        ioScope.launch {
            val category = _categories.value.firstOrNull { it.id == categoryId && it.systemKey == null }
            val others = _categories.value.filter { it.id != categoryId && it.type == category?.type && it.systemKey == null }
            val moveTo = others.firstOrNull { it.id == moveToId }?.id
            val inUse = _transactions.value.any { it.categoryId == categoryId }
            val deleted = category != null && others.isNotEmpty() && (!inUse || moveTo != null)
            if (deleted) {
                db.deleteCategory(categoryId, moveTo)
                _categories.value = db.getAllCategories()
                if (inUse) _transactions.value = db.getAllTransactions()
                val budgets = db.getAllBudgets()
                _budgets.value = budgets
                val pinned = _settings.value.widgetBudgetId
                if (pinned != null && budgets.none { it.id == pinned }) {
                    _settings.update { it.copy(widgetBudgetId = null) }
                    SettingsStore.save(prefs, _settings.value)
                }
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
            // Money lent out counts against the overall budget.
            checkBudgets()
            refreshWidgets()
        }
    }

    override fun applyLedger(change: LedgerChange) {
        if (change.isEmpty) return
        ioScope.launch {
            // New entries go first in their day, as in saveTransaction, and in the order given.
            val latest = HashMap<Long, Long>()
            val entries = change.transactions.map { tx ->
                if (tx.id != 0L) return@map tx
                val last = latest[tx.dateEpochDay]
                    ?: _transactions.value.filter { it.dateEpochDay == tx.dateEpochDay }.maxOfOrNull { it.createdAtMillis } ?: 0L
                val at = maxOf(tx.createdAtMillis, last + 1)
                latest[tx.dateEpochDay] = at
                tx.copy(createdAtMillis = at)
            }
            db.applyLedger(change.copy(transactions = entries))
            if (entries.any { it.repeatCycle != RepeatCycle.NONE } || change.debts.any { it.repeat != null }) db.materializeDueRecurring(LocalDate.now())
            val debts = db.getAllDebts()
            val transfers = db.getAllTransfers()
            val transactions = db.getAllTransactions()
            _debts.value = debts
            _transfers.value = transfers
            _transactions.value = transactions
            checkBudgets()
            refreshWidgets()
        }
    }

    /** Links debts recorded before entries were linked to them; once, and again after restoring such a backup. */
    private fun linkOlderDebts() {
        if (prefs.getBoolean(KEY_DEBTS_LINKED, false)) return
        runCatching {
            val change = DebtLedger.linkExisting(
                Ledger(db.getAllDebts(), db.getAllTransactions(), db.getAllTransfers(), db.getAllCategories(), db.getAllAccounts())
            )
            if (!change.isEmpty) db.applyLedger(change)
            prefs.edit().putBoolean(KEY_DEBTS_LINKED, true).apply()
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
            // The copy of accounts and goals that earlier versions kept outside the database goes too.
            LegacyAccountsAndGoals.clear(appContext)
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
            // A random reminder picks its next time while the app is open: saving something else mustn't put the old one back.
            if (updated.reminderRandomTime && before.reminderRandomTime &&
                before.reminderHour == updated.reminderHour && before.reminderMinute == updated.reminderMinute
            ) {
                val stored = SettingsStore.load(appContext)
                _settings.update {
                    if (it.reminderHour == updated.reminderHour && it.reminderMinute == updated.reminderMinute) it.copy(reminderHour = stored.reminderHour, reminderMinute = stored.reminderMinute)
                    else it
                }
            }
            SettingsStore.save(prefs, _settings.value)
            if (before.reminderEnabled != updated.reminderEnabled ||
                before.reminderRandomTime != updated.reminderRandomTime ||
                before.reminderHour != updated.reminderHour ||
                before.reminderMinute != updated.reminderMinute
            ) {
                runCatching { BaryaReminderScheduler.syncSchedule(appContext, updated) }
            }
            if (before.billReminders != updated.billReminders || before.debtReminders != updated.debtReminders ||
                before.budgetAlerts != updated.budgetAlerts || before.backupReminder != updated.backupReminder
            ) {
                runCatching { BaryaReminderScheduler.syncDailyDigest(appContext, updated) }
            }
            val affectsWidgets = before.currencyCode != updated.currencyCode ||
                before.themeMode != updated.themeMode ||
                before.startWeekOnMonday != updated.startWeekOnMonday ||
                before.hideWidgetAmounts != updated.hideWidgetAmounts ||
                before.appFont != updated.appFont ||
                before.widgetStyle != updated.widgetStyle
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

    // ------------------------------------------------- accounts, transfers, goals

    override fun saveAccount(account: Account, today: LocalDate) {
        ioScope.launch {
            // Worked out here, on the write lane, so it counts every entry and transfer saved before it.
            val flow = if (account.id == 0L) 0.0
            else DimeAnalytics.accountNetFlows(_transactions.value, today, _transfers.value)[account.id] ?: 0.0
            db.upsertAccount(account.copy(balance = DimeAnalytics.startingBalance(account.balance, flow)))
            _accounts.value = db.getAllAccounts()
            // Hiding or showing an account changes what the widgets count.
            refreshWidgets()
        }
    }

    override fun deleteAccount(accountId: Long) {
        ioScope.launch {
            db.deleteAccount(accountId)
            _accounts.value = db.getAllAccounts()
            // Budgets that counted only this account now count all of them.
            _budgets.value = db.getAllBudgets()
            // Debts owed to it are no longer tied to it.
            _debts.value = db.getAllDebts()
            refreshWidgets()
        }
    }

    override fun saveStartingSetup(accounts: List<Account>, budget: Budget?, replacing: List<Long>, onSaved: (List<Long>) -> Unit) {
        ioScope.launch {
            replacing.forEach { db.deleteAccount(it) }
            val ids = db.saveStartingSetup(accounts, budget)
            withContext(Dispatchers.Main.immediate) { onSaved(ids) }
            _accounts.value = db.getAllAccounts()
            _budgets.value = db.getAllBudgets()
            refreshWidgets()
        }
    }

    override fun moveMoney(fromAccountId: Long, toAccountId: Long, amount: Double, today: LocalDate, onMoved: (Transfer) -> Unit) {
        ioScope.launch {
            val transfer = Transfer(
                fromAccountId = fromAccountId,
                toAccountId = toAccountId,
                amount = DimeAnalytics.roundToCents(amount),
                dateEpochDay = today.toEpochDay()
            )
            val id = db.insertTransfer(transfer)
            _transfers.value = db.getAllTransfers()
            withContext(Dispatchers.Main.immediate) { onMoved(transfer.copy(id = id)) }
        }
    }

    override fun deleteTransfer(transferId: Long) {
        ioScope.launch {
            db.deleteTransfer(transferId)
            _transfers.value = db.getAllTransfers()
        }
    }

    override fun restoreTransfer(transfer: Transfer) {
        ioScope.launch {
            // Already back (Undo tapped twice) is fine.
            runCatching { db.insertTransfer(transfer) }
            _transfers.value = db.getAllTransfers()
        }
    }

    override fun saveGoal(goal: Goal, accountId: Long?) {
        ioScope.launch {
            db.upsertGoal(goal, accountId)
            _goals.value = db.getAllGoals()
            _goalMoves.value = db.getAllGoalMoves()
            if (accountId != null) _accounts.value = db.getAllAccounts()
        }
    }

    override fun moveGoalMoney(goalId: Long, amount: Double, accountId: Long?) {
        ioScope.launch {
            db.moveGoalMoney(goalId, amount, accountId)
            _goals.value = db.getAllGoals()
            _goalMoves.value = db.getAllGoalMoves()
            if (accountId != null) _accounts.value = db.getAllAccounts()
        }
    }

    override fun deleteGoal(goalId: Long, returnToAccountId: Long?) {
        ioScope.launch {
            db.deleteGoal(goalId, returnToAccountId)
            _goals.value = db.getAllGoals()
            _goalMoves.value = db.getAllGoalMoves()
            if (returnToAccountId != null) _accounts.value = db.getAllAccounts()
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
                settings = _settings.value,
                accounts = db.getAllAccounts(),
                goals = db.getAllGoals(),
                transfers = db.getAllTransfers(),
                goalMoves = db.getAllGoalMoves()
            )
        )
    }

    override suspend fun restoreBackupJson(json: String): Int = withContext(ioDispatcher) {
        val snapshot = BackupCodec.decode(json)
        db.replaceAll(
            snapshot.categories, snapshot.transactions, snapshot.budgets, snapshot.debts,
            snapshot.accounts, snapshot.goals, snapshot.transfers, snapshot.goalMoves
        )
        _settings.update { current ->
            val restored = snapshot.settings
            if (restored != null) {
                current.copy(
                    currencyCode = restored.currencyCode,
                    startWeekOnMonday = restored.startWeekOnMonday,
                    incomeTracking = restored.incomeTracking,
                    incomeAddsToBudget = restored.incomeAddsToBudget,
                    widgetBudgetId = null
                )
            } else {
                current.copy(widgetBudgetId = null)
            }
        }
        SettingsStore.save(prefs, _settings.value)
        BaryaAlerts.clearAlertState(appContext)
        // A backup from before entries were linked to their debts is linked now.
        prefs.edit().putBoolean(KEY_DEBTS_LINKED, false).apply()
        reloadFromDbSync()
        snapshot.transactions.size
    }
}
