package com.dime.tracker

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dime.tracker.data.Account
import com.dime.tracker.data.AutoBackup
import com.dime.tracker.data.AutoBackupState
import com.dime.tracker.data.BaryaRepository
import com.dime.tracker.data.Goal
import com.dime.tracker.data.GoalMove
import com.dime.tracker.data.OfflineFirstBaryaRepository
import com.dime.tracker.data.SettingsStore
import com.dime.tracker.data.Transfer
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetStatus
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DebtLedger
import com.dime.tracker.model.DebtPart
import com.dime.tracker.model.Ledger
import com.dime.tracker.model.LedgerChange
import com.dime.tracker.model.DebtSummary
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LogSummaryMode
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Series
import com.dime.tracker.model.SeriesScope
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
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
    val selectedPeriod: TimePeriod = TimePeriod.TODAY,
    val overallBudgetStatus: BudgetStatus? = null,
    val categoryBudgetStatuses: List<BudgetStatus> = emptyList(),
    val today: LocalDate = LocalDate.now()
)

/**
 * How a debt's money first moved: the account, whether it was an expense paid there, or the managed account it left.
 * [several]: more was added to it since, so its account can't be changed as one.
 */
data class DebtOrigin(val accountId: Long?, val spent: Boolean, val transferFrom: Long?, val several: Boolean = false)

class DimeViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: BaryaRepository = OfflineFirstBaryaRepository(application)
) : AndroidViewModel(application) {

    private val _selectedPeriod = MutableStateFlow(TimePeriod.TODAY)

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

    /**
     * Accounts with their balance as it stands: what they started with, plus income into them, minus spending
     * out of them, plus and minus transfers. The database keeps the starting balance.
     */
    val accounts: StateFlow<List<Account>> =
        // Today is an input too, so entries dated ahead count once their day comes.
        combine(repository.accounts, repository.transactions, repository.transfers, _today) { list, txs, transfers, day ->
            val flows = DimeAnalytics.accountNetFlows(txs, day, transfers)
            list.map { it.copy(balance = it.balance + (flows[it.id] ?: 0.0)) }
        }
            // Computed in place (one cheap pass), so the list is there from the first frame, e.g. for the
            // quick-add sheet opened straight from the tile.
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The entries and categories with their lookups, rebuilt only when one of the two changes. */
    private class Indexed(val categories: List<Category>, val transactions: List<Transaction>) {
        val categoriesById = categories.associateBy { it.id }
        val transactionsById = transactions.associateBy { it.id }
    }

    /** Everything worked out from the saved data. A new period, theme or other setting that budgets don't use leaves it as it is. */
    private val derived: Flow<BaryaUiState> = combine(
        combine(repository.categories, repository.transactions) { c, t -> Indexed(c, t) },
        repository.budgets,
        combine(repository.debts, _today) { d, day -> d to day },
        repository.settings.map { it.startWeekOnMonday to it.incomeAddsToBudget }.distinctUntilChanged(),
        // Hiding or showing an account changes what budgets count, so the accounts are an input too.
        repository.accounts
    ) { indexed, budgets, (debts, today), (startWeekOnMonday, incomeAddsToBudget), _ ->
        val allStatuses = budgets.map { budget ->
            DimeAnalytics.calculateBudgetStatus(
                budget = budget,
                allTransactions = indexed.transactions,
                categoriesById = indexed.categoriesById,
                referenceDate = today,
                startWeekOnMonday = startWeekOnMonday,
                allDebts = debts,
                incomeAddsToBudget = incomeAddsToBudget
            )
        }

        BaryaUiState(
            categories = indexed.categories,
            categoriesById = indexed.categoriesById,
            transactions = indexed.transactions,
            transactionsById = indexed.transactionsById,
            budgets = budgets,
            debts = debts,
            debtSummary = DimeAnalytics.calculateDebtSummary(debts),
            overallBudgetStatus = allStatuses.firstOrNull { it.budget.categoryId == null },
            categoryBudgetStatuses = allStatuses.filter { it.budget.categoryId != null },
            today = today
        )
    }

    val uiState: StateFlow<BaryaUiState> = combine(derived, repository.settings, _selectedPeriod) { state, settings, period ->
        state.copy(settings = settings, selectedPeriod = period)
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

    private fun ledger() = Ledger(
        repository.debts.value, repository.transactions.value, repository.transfers.value,
        repository.categories.value, repository.accounts.value
    )

    private fun newPair(): Long = kotlin.random.Random.nextLong(1L, Long.MAX_VALUE)

    /**
     * Saves an entry; one linked to a debt takes the debt, and a payment's other side, along. [scope]: whether what changed
     * is for the later entries of its series too.
     */
    fun saveTransaction(tx: Transaction, scope: SeriesScope = SeriesScope.THIS) {
        val ledger = ledger()
        val old = ledger.transactions.firstOrNull { it.id == tx.id && tx.id != 0L }
        // New, or on its own: one row to write.
        if (old == null || (old.debtId == null && old.templateId == null && old.repeatCycle == RepeatCycle.NONE)) return repository.saveTransaction(tx)
        repository.applyLedger(DebtLedger.editEntries(ledger, Series.edit(ledger.transactions, tx, scope, _today.value), ::newPair))
    }

    /** Logs [tx] once more, today and on its own; [onSaved] gets the new entry's id, for Undo. */
    fun logAgain(tx: Transaction, onSaved: (Long) -> Unit) = repository.saveTransaction(
        Transaction(amount = tx.amount, note = tx.note, categoryId = tx.categoryId, type = tx.type, dateEpochDay = _today.value.toEpochDay(), accountId = tx.accountId?.takeIf { id -> accounts.value.any { it.id == id } }),
        onSaved
    )

    /** Whether deleting [tx] ends a series: of entries, or of debts when it takes the newest one with it. */
    fun endsSeries(tx: Transaction): Boolean {
        val ledger = ledger()
        return Series.endsWith(tx, ledger.transactions) || DebtLedger.deleteEntry(ledger, tx).deletedDebtIds.any { ledger.debt(it)?.repeat != null }
    }

    /**
     * Saves a new expense on a managed account and adds what it took as owed back to that account, under I Owe: a debt
     * of its own with the entry's details, or more on the open debt [ontoId].
     */
    fun saveTransactionAsDebt(tx: Transaction, held: Account, ontoId: Long?) =
        repository.applyLedger(DebtLedger.spend(ledger(), tx, held, ontoId))

    /** Whether deleting [tx] takes the debt it belongs to with it. */
    fun deletesDebt(tx: Transaction): Boolean = DebtLedger.deleteEntry(ledger(), tx).deletedDebtIds.isNotEmpty()

    /** Stops a series; [root] is the entry it repeats from. What it already logged stays. */
    fun stopRepeating(root: Transaction) = saveTransaction(root.copy(repeatCycle = RepeatCycle.NONE))

    /** Deletes an entry with what is linked to it; the result, given to [undo], brings it all back. */
    fun deleteTransaction(txId: Long): LedgerChange? {
        val ledger = ledger()
        val tx = ledger.transactions.firstOrNull { it.id == txId } ?: return null
        // When its series repeated from it, another entry takes over first.
        val change = LedgerChange(transactions = Series.without(ledger.transactions, tx)) + DebtLedger.deleteEntry(ledger, tx)
        repository.applyLedger(change)
        return DebtLedger.undo(ledger, change)
    }

    fun undo(change: LedgerChange) = repository.applyLedger(change)

    fun addCategory(category: Category, onCreated: ((Long) -> Unit)? = null) {
        repository.addCategory(category, onCreated)
    }

    fun updateCategory(category: Category) {
        repository.updateCategory(category)
    }

    /** Deletes a category, moving its entries to [moveToId]; [onResult] says whether it could be. */
    fun deleteCategory(categoryId: Long, moveToId: Long? = null, onResult: ((Boolean) -> Unit)? = null) {
        repository.deleteCategory(categoryId, moveToId, onResult)
    }

    val goals: StateFlow<List<Goal>> = repository.goals
    val goalMoves: StateFlow<List<GoalMove>> = repository.goalMoves
    fun saveGoal(goal: Goal, accountId: Long? = null) = repository.saveGoal(goal, accountId)
    /** Into a goal (a positive [amount]) or out of it (negative), from or into [accountId]; null moves no account. */
    fun moveGoalMoney(goalId: Long, amount: Double, accountId: Long?) = repository.moveGoalMoney(goalId, amount, accountId)
    /** Deletes a goal, putting what it holds back into [returnToAccountId] (null: nowhere). */
    fun deleteGoal(goalId: Long, returnToAccountId: Long?) = repository.deleteGoal(goalId, returnToAccountId)

    /** Money moved between accounts, newest first. */
    val transfers: StateFlow<List<Transfer>> = repository.transfers


    /** Saved as shown (the balance now); stored as the starting balance that leads to it, in whole cents. */
    fun saveAccount(account: Account) = repository.saveAccount(account, _today.value)

    /**
     * Makes [account] show its [real] balance. What differs is logged as spending or income, so money that went missing
     * stays on record; with [log] off, the balance is only corrected.
     */
    fun matchBalance(account: Account, real: Double, log: Boolean) {
        val shown = accounts.value.firstOrNull { it.id == account.id } ?: return
        val difference = DimeAnalytics.roundToCents(real - shown.balance)
        if (kotlin.math.abs(difference) <= 0.005) return
        if (!log) return saveAccount(shown.copy(balance = DimeAnalytics.roundToCents(real)))
        val type = if (difference > 0.0) TransactionType.INCOME else TransactionType.EXPENSE
        fun save(categoryId: Long) = repository.saveTransaction(
            Transaction(
                amount = kotlin.math.abs(difference), note = "Balance correction", categoryId = categoryId, type = type,
                dateEpochDay = _today.value.toEpochDay(), accountId = shown.id
            )
        )
        // Money kept for someone else is never the user's spending.
        val key = if (shown.isHeld) Category.SYSTEM_KEY_HELD else null
        val category = repository.categories.value.firstOrNull { it.type == type && it.systemKey == key && (key != null || it.name == ADJUSTMENTS) }
        if (category != null) save(category.id)
        else repository.addCategory(Category(name = ADJUSTMENTS, emoji = "⚖️", colorHex = 0xFF859977L, type = type), ::save)
    }

    /** The first launch's setup, in one step: the accounts, then an overall budget drawing on them (on the one, if there's only one). */
    fun saveStartingSetup(budget: Budget, accounts: List<Account>, replacing: List<Long>, onSaved: (List<Long>) -> Unit) =
        repository.saveStartingSetup(accounts, budget.takeIf { it.limitAmount > 0.0 }, replacing, onSaved)

    fun deleteAccount(id: Long) = repository.deleteAccount(id)

    /** Moves money between two accounts as one transfer on [date]; [onMoved] gets the saved transfer, for Undo. */
    fun moveMoney(fromAccountId: Long, toAccountId: Long, amount: Double, date: LocalDate = _today.value, onMoved: (Transfer) -> Unit = {}) =
        repository.moveMoney(fromAccountId, toAccountId, amount, date, onMoved)

    /** Undoes a transfer: the money goes back. */
    fun deleteTransfer(transferId: Long) {
        val ledger = ledger()
        val transfer = ledger.transfers.firstOrNull { it.id == transferId } ?: return
        repository.applyLedger(DebtLedger.deleteTransfer(ledger, transfer))
    }

    fun restoreTransfer(transfer: Transfer) = repository.restoreTransfer(transfer)

    fun saveBudget(budget: Budget) {
        repository.saveBudget(budget)
    }

    fun deleteBudget(budgetId: Long) {
        repository.deleteBudget(budgetId)
    }

    /**
     * Takes [amount] out of a held account into one of the user's own: a transfer, so neither is counted as
     * spending or income, and an I Owe debt to that account so it's paid back.
     */
    fun borrowFromAccount(held: Account, amount: Double, intoAccountId: Long, note: String) {
        val value = DimeAnalytics.roundToCents(amount)
        if (value <= 0.0 || intoAccountId == held.id) return
        repository.applyLedger(
            DebtLedger.borrow(
                ledger(),
                Debt(
                    personName = held.name, note = note.trim(), emoji = held.type.emoji, totalAmount = value,
                    direction = DebtDirection.I_OWE, createdEpochDay = _today.value.toEpochDay(), managedAccountId = held.id
                ),
                intoAccountId, deduct = true
            )
        )
    }

    /**
     * Saves a debt. [managedSide] is for one owed to a managed account when [accountId] is null: whether that account
     * still gives out what is borrowed, or gets back what is paid. [scope]: whether a new amount or due date is for the
     * later debts of its series too.
     */
    fun saveDebt(debt: Debt, alsoLogTransaction: Boolean = false, accountId: Long? = null, managedSide: Boolean = false, scope: SeriesScope = SeriesScope.LATER) {
        if (debt.id == 0L) return addDebt(debt, accountId, alsoLogTransaction, managedSide)
        val ledger = ledger()
        val previous = ledger.debt(debt.id)
        val paidDelta = DimeAnalytics.roundToCents(debt.paidAmount - (previous?.paidAmount ?: debt.paidAmount))
        val entries = if ((alsoLogTransaction || managedSide) && kotlin.math.abs(paidDelta) > 0.005) {
            val repaying = paidDelta > 0.0
            val type = if ((debt.direction == DebtDirection.OWED_TO_ME) == repaying) TransactionType.INCOME else TransactionType.EXPENSE
            paymentEntries(ledger, debt, kotlin.math.abs(paidDelta), type, if (repaying) paymentNote(debt) else "Debt adjustment (${debt.personName})", accountId, managedSide)
        } else emptyList()
        val saved = if (previous != null) DebtLedger.withLater(previous, debt, scope) else debt
        repository.applyLedger(LedgerChange(debts = listOf(saved), transactions = entries))
    }

    private fun addDebt(debt: Debt, accountId: Long?, log: Boolean, deduct: Boolean) {
        // Owed to a managed account, picked or typed by its name: linked to it, so repayments return there.
        val managed = managedAccountFor(debt)
        if (managed != null) return repository.applyLedger(
            DebtLedger.borrow(ledger(), debt.copy(personName = managed.name, managedAccountId = managed.id), accountId, deduct)
        )
        // Only what is still owed changed hands as a loan: anything already paid back came back too.
        val outstanding = DimeAnalytics.roundToCents((debt.totalAmount - debt.paidAmount).coerceAtLeast(0.0))
        val logged = log && !debt.isSettled && outstanding > 0.005
        repository.applyLedger(
            LedgerChange(debts = listOf(debt), transactions = listOfNotNull(if (logged) loanEntry(debt, outstanding, accountId, LedgerChange.NEW_DEBT) else null))
        )
    }

    private fun managedAccountFor(debt: Debt): Account? {
        if (debt.direction != DebtDirection.I_OWE) return null
        val managed = repository.accounts.value.filter { it.isHeld }
        return managed.firstOrNull { it.id == debt.managedAccountId }
            ?: managed.firstOrNull { it.name.equals(debt.personName.trim(), ignoreCase = true) }
    }

    /** Lending money out is cash leaving (Expense); borrowing money is cash received (Income). */
    private fun loanEntry(debt: Debt, amount: Double, accountId: Long?, debtId: Long): Transaction? {
        val lent = debt.direction == DebtDirection.OWED_TO_ME
        val type = if (lent) TransactionType.EXPENSE else TransactionType.INCOME
        val suffix = if (debt.note.isNotBlank()) " (${debt.note})" else ""
        return Transaction(
            amount = DimeAnalytics.roundToCents(amount), note = "${if (lent) "Lent to" else "Borrowed from"} ${debt.personName}$suffix",
            categoryId = ledger().loanCategoryId(type) ?: return null, type = type, dateEpochDay = debt.createdEpochDay,
            accountId = accountId, debtId = debtId, debtPart = DebtPart.ORIGIN
        )
    }

    private fun paymentNote(debt: Debt) =
        if (debt.direction == DebtDirection.OWED_TO_ME) "Paid back by ${debt.personName}" else "Debt payment to ${debt.personName}"

    /** A payment's entry, and its other side when the debt is owed to a managed account. */
    private fun paymentEntries(ledger: Ledger, debt: Debt, amount: Double, type: TransactionType, note: String, accountId: Long?, returned: Boolean): List<Transaction> {
        val payment = Transaction(
            amount = amount, note = note, categoryId = ledger.loanCategoryId(type) ?: return emptyList(), type = type,
            dateEpochDay = LocalDate.now().toEpochDay(), accountId = accountId
        )
        return DebtLedger.paymentEntries(ledger, debt, payment, newPair(), returned)
    }

    /** [returned]: with no account logged, whether the managed account the debt is owed to still gets the money back. */
    fun recordDebtPayment(debt: Debt, paymentAmount: Double, alsoLogTransaction: Boolean, accountId: Long? = null, returned: Boolean = false) {
        // Never more than is still owed, and nothing at all on a settled debt (no zero-amount logs).
        val applied = DimeAnalytics.roundToCents(paymentAmount.coerceAtMost(debt.remainingAmount))
        if (applied <= 0.005) return
        val updated = DimeAnalytics.applyDebtPayment(debt, applied)
        // Receiving repayment from someone = Income; paying back your own debt = Expense
        val type = if (debt.direction == DebtDirection.OWED_TO_ME) TransactionType.INCOME else TransactionType.EXPENSE
        val entries = if (alsoLogTransaction || returned) paymentEntries(ledger(), debt, applied, type, paymentNote(debt), accountId, returned) else emptyList()
        repository.applyLedger(LedgerChange(debts = listOf(updated), transactions = entries))
    }

    /** How a debt's money first moved: see [DebtOrigin]. Null when it wasn't logged. */
    fun debtOrigin(debt: Debt): DebtOrigin? {
        val ledger = ledger()
        val several = ledger.startsOf(debt.id) > 1
        ledger.originOf(debt.id)?.let {
            // Taken out of the managed account without saying where it went.
            if (debt.direction == DebtDirection.I_OWE && ledger.isLoan(it) && it.type == TransactionType.EXPENSE) {
                return DebtOrigin(null, spent = false, transferFrom = it.accountId, several)
            }
            return DebtOrigin(it.accountId, spent = !ledger.isLoan(it), transferFrom = null, several)
        }
        return ledger.transfersOf(debt.id).firstOrNull()?.let { DebtOrigin(it.toAccountId, spent = false, transferFrom = it.fromAccountId, several) }
    }

    /**
     * Changes the account a debt's money came from or went into, after it was recorded: its entry or transfer moves to
     * [accountId]. A debt never logged to an account is logged to it now. Money borrowed from a managed account and
     * logged to none still leaves that account when [deduct].
     */
    fun setDebtAccount(debt: Debt, accountId: Long?, deduct: Boolean) {
        val now = ledger()
        // [debt] may carry edits that are still being saved.
        val ledger = now.copy(debts = now.debts.map { if (it.id == debt.id) debt else it })
        val entry = ledger.originOf(debt.id)
        val transfer = ledger.transfersOf(debt.id).firstOrNull()
        when {
            (entry == null || ledger.isLoan(entry)) && ledger.accounts.any { it.id == debt.managedAccountId } ->
                repository.applyLedger(DebtLedger.setBorrowed(ledger, debt, accountId, deduct))
            entry != null -> repository.applyLedger(DebtLedger.editEntry(ledger, entry.copy(accountId = accountId), newPair()))
            accountId == null -> {}
            transfer != null -> if (accountId != transfer.fromAccountId) {
                repository.applyLedger(LedgerChange(transfers = listOf(transfer.copy(toAccountId = accountId))))
            }
            else -> repository.applyLedger(LedgerChange(transactions = listOfNotNull(loanEntry(debt, debt.totalAmount, accountId, debt.id))))
        }
    }

    private val _snackbarMessages = Channel<String>(Channel.BUFFERED)
    val snackbarMessages = _snackbarMessages.receiveAsFlow()

    private val _lastBackupAt = MutableStateFlow(
        SettingsStore.prefs(application).getLong(SettingsStore.KEY_LAST_BACKUP_AT, 0L)
    )
    val lastBackupAt: StateFlow<Long> = _lastBackupAt.asStateFlow()

    private val _autoBackup = MutableStateFlow(AutoBackup.state(application))
    val autoBackup: StateFlow<AutoBackupState> = _autoBackup.asStateFlow()

    /** Saves automatic copies into [folder] from now on, the first one right away. */
    fun chooseBackupFolder(folder: Uri) = backUp { app ->
        AutoBackup.turnOn(app, folder)
        AutoBackup.runIfDue(app, force = true)
    }

    fun turnOffAutoBackup() = backUp { AutoBackup.turnOff(it) }

    /** Saves today's copy if the alarm that does it hasn't run (a phone that was off, a battery saver). */
    fun backUpIfDue() = backUp { AutoBackup.runIfDue(it) }

    private fun backUp(step: (Application) -> AutoBackupState) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { step(app) }.getOrNull() }?.let { _autoBackup.value = it }
            _lastBackupAt.value = SettingsStore.prefs(app).getLong(SettingsStore.KEY_LAST_BACKUP_AT, 0L)
        }
    }

    /** The backup holds every table, accounts, goals and transfers included, and restores in one step. */
    suspend fun buildBackupJson(): String = repository.buildBackupJson()

    /** Every entry as a spreadsheet, newest first. */
    suspend fun buildCsv(): String = withContext(Dispatchers.Default) {
        val state = uiState.value
        // The mark at the start is what tells Excel the file is UTF-8, so signs like ₱ come out right.
        "\uFEFF" + DimeAnalytics.exportToCsv(state.transactions, state.categoriesById, state.settings.currencyCode, repository.accounts.value)
    }

    suspend fun restoreBackupJson(json: String): Int = repository.restoreBackupJson(json)

    /** Runs SAF backup write in [viewModelScope] so rotation never truncates the file. */
    fun exportBackupToUri(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = runCatching {
                val json = buildBackupJson()
                writeTextToUri(app, uri, json)
            }
            if (result.isSuccess) {
                val now = System.currentTimeMillis()
                _lastBackupAt.value = now
                SettingsStore.prefs(app).edit().putLong(SettingsStore.KEY_LAST_BACKUP_AT, now).apply()
            }
            _snackbarMessages.send(
                if (result.isSuccess) "Backup saved" else "Backup failed: ${result.exceptionOrNull()?.message}"
            )
        }
    }

    /** Runs SAF CSV export in [viewModelScope] so rotation never truncates the file. */
    fun exportCsvToUri(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = runCatching {
                val csv = buildCsv()
                writeTextToUri(app, uri, csv)
            }
            _snackbarMessages.send(
                if (result.isSuccess) "Spreadsheet saved" else "Export failed: ${result.exceptionOrNull()?.message}"
            )
        }
    }

    /** Runs SAF backup restore in [viewModelScope] with a size cap to prevent OOM on wrong file picks. */
    fun restoreBackupFromUri(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = runCatching {
                val text = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            require(total <= MAX_BACKUP_BYTES) { "File is too large to be a Barya backup" }
                            out.write(buf, 0, n)
                        }
                        out.toByteArray().decodeToString()
                    } ?: throw IllegalArgumentException("Could not open selected file")
                }
                restoreBackupJson(text)
            }
            _snackbarMessages.send(
                result.fold(
                    onSuccess = { count -> "Restored $count transactions" },
                    onFailure = { "Restore failed: ${it.message}" }
                )
            )
        }
    }

    private suspend fun writeTextToUri(app: Application, uri: Uri, text: String) = withContext(Dispatchers.IO) {
        val out = runCatching { app.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: app.contentResolver.openOutputStream(uri, "w")
            ?: throw IllegalStateException("Could not open destination file")
        out.use { it.write(text.toByteArray()) }
    }

    private companion object {
        const val MAX_BACKUP_BYTES = 20 * 1024 * 1024 // 20 MB
        /** The category of what [matchBalance] logs. The user's own: it can be renamed, and the entries moved out of it. */
        const val ADJUSTMENTS = "Adjustments"
    }

    /**
     * Undoes the payment that settled a debt: what was paid goes back to what it was before that payment, and the
     * payment's logged entry, if it was logged, is removed. Earlier partial payments (and their entries) stay.
     */
    fun reopenDebt(debt: Debt) {
        repository.applyLedger(DebtLedger.reopen(ledger(), debt))
    }

    /** Deletes a debt; [removeLinkedTransactions] also undoes its loan entry or transfer, and its payments. */
    fun deleteDebt(debtId: Long, removeLinkedTransactions: Boolean = false) {
        val ledger = ledger()
        val debt = ledger.debt(debtId) ?: return
        repository.applyLedger(DebtLedger.deleteDebt(ledger, debt, removeLinkedTransactions))
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        repository.updateSettings(transform)
    }

    fun clearAllData() {
        repository.clearAllData()
    }

    /**
     * Test copy only: adds four months of sample entries, with accounts, budgets, debts and goals,
     * to what's already there. Does nothing once they're in. Started by launching with `--ez seed true`.
     */
    /**
     * Test copy only: a managed account, "Class Fund", left out of the total and budgets. Three sections
     * paid into it over three months, two payments went out, and ₱3,000 was borrowed into Sample Wallet as a debt.
     */
    private fun addSampleHeldMoney(db: com.dime.tracker.data.DimeDatabase, bank: Long, wallet: Long, today: LocalDate) {
        val cats = db.getAllCategories()
        val heldIn = cats.first { it.systemKey == Category.SYSTEM_KEY_HELD && it.type == TransactionType.INCOME }.id
        val heldOut = cats.first { it.systemKey == Category.SYSTEM_KEY_HELD && it.type == TransactionType.EXPENSE }.id
        val held = db.upsertAccount(
            Account(name = "Class Fund", type = com.dime.tracker.data.AccountType.CASH, balance = 0.0, colorHex = 0xFF158AB1L, isHeld = true, included = false)
        )
        val list = mutableListOf<Transaction>()
        fun at(daysAgo: Long) = today.minusDays(daysAgo).atTime(11, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun entry(daysAgo: Long, amount: Double, note: String, type: TransactionType) {
            list += Transaction(
                amount = amount, note = note, categoryId = if (type == TransactionType.INCOME) heldIn else heldOut, type = type,
                dateEpochDay = today.minusDays(daysAgo).toEpochDay(), createdAtMillis = at(daysAgo), accountId = held
            )
        }
        for (monthAgo in listOf(2L, 1L)) {
            val base = monthAgo * 30
            entry(base + 3, 6000.0, "Contributions, Section A", TransactionType.INCOME)
            entry(base + 2, 5500.0, "Contributions, Section B", TransactionType.INCOME)
            entry(base + 1, 6500.0, "Contributions, Section C", TransactionType.INCOME)
            entry(base - 3, 18000.0, "Paid to the event organizer", TransactionType.EXPENSE)
        }
        entry(4, 6000.0, "Contributions, Section A", TransactionType.INCOME)
        entry(3, 5500.0, "Contributions, Section B", TransactionType.INCOME)
        entry(2, 6500.0, "Contributions, Section C", TransactionType.INCOME)
        entry(1, 1200.0, "Printing and supplies", TransactionType.EXPENSE)
        db.insertTransactions(list)
        // Borrowed into the user's own wallet: a transfer, and a debt owed back to the held account.
        val debtId = db.insertDebt(
            Debt(personName = "Class Fund", note = "Short on cash", emoji = "💵", totalAmount = 3000.0,
                direction = DebtDirection.I_OWE, createdEpochDay = today.minusDays(1).toEpochDay(), managedAccountId = held)
        )
        db.insertTransfer(Transfer(fromAccountId = held, toAccountId = wallet, amount = 3000.0, dateEpochDay = today.minusDays(1).toEpochDay(), createdAtMillis = at(1) + 1, debtId = debtId))
    }

    /** Test copy only: wipes what's there and puts the sample back, so it can be loaded again after testing. */
    fun loadSampleData(days: Int = 120) {
        if (!BuildConfig.SAMPLE_DATA) return
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val db = com.dime.tracker.data.DimeDatabase.get(app)
            db.clearAllUserData()
            val cats = db.getAllCategories()
            fun cat(name: String, type: TransactionType) = cats.firstOrNull { it.name == name && it.type == type }?.id
            fun type(source: com.dime.tracker.model.MoneySource) =
                com.dime.tracker.data.AccountType.builtIn.first { it.source == source }
            val bank = db.upsertAccount(Account(name = "Sample Bank", type = type(com.dime.tracker.model.MoneySource.BANK), balance = 22000.0, lastDigits = "4821"))
            val wallet = db.upsertAccount(Account(name = "Sample Wallet", type = type(com.dime.tracker.model.MoneySource.CASH), balance = 5000.0))

            val today = LocalDate.now()
            val rnd = kotlin.random.Random(42)
            val list = mutableListOf<Transaction>()
            fun add(daysAgo: Long, amount: Double, note: String, category: String, account: Long, hour: Int, type: TransactionType = TransactionType.EXPENSE, repeat: RepeatCycle = RepeatCycle.NONE) {
                val day = today.minusDays(daysAgo)
                list += Transaction(
                    amount = amount, note = note, categoryId = cat(category, type) ?: return, type = type,
                    dateEpochDay = day.toEpochDay(), repeatCycle = repeat, accountId = account,
                    createdAtMillis = day.atTime(hour, rnd.nextInt(60)).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                )
            }
            // note, category, lowest and highest price, and how many days in a hundred it happens
            class Habit(val note: String, val category: String, val low: Int, val high: Int, val chance: Int, val hour: Int)
            val habits = listOf(
                Habit("Jeep fare", "Transport", 13, 30, 60, 8), Habit("Iced latte", "Coffee", 95, 180, 35, 9),
                Habit("Lunch", "Food", 85, 190, 75, 12), Habit("Milk tea", "Food", 80, 140, 15, 15),
                Habit("Grab ride", "Transport", 120, 320, 15, 18), Habit("Dinner", "Food", 110, 380, 40, 19),
                Habit("Groceries", "Groceries", 450, 1400, 13, 17), Habit("Shopee order", "Shopping", 180, 1200, 8, 20),
                Habit("Movie night", "Entertainment", 320, 650, 5, 21), Habit("Medicine", "Health", 60, 420, 5, 16)
            )
            // Today always has enough to fill the widget's list.
            add(0, 14.0, "Jeep fare", "Transport", wallet, 8)
            add(0, 145.0, "Iced latte", "Coffee", wallet, 9)
            add(0, 165.0, "Lunch", "Food", wallet, 12)
            add(0, 642.5, "Groceries", "Groceries", bank, 17)
            for (d in 1L until days.toLong()) {
                habits.forEach { h ->
                    if (rnd.nextInt(100) < h.chance) {
                        add(d, rnd.nextInt(h.low, h.high + 1).toDouble(), h.note, h.category, if (h.high > 400) bank else wallet, h.hour)
                    }
                }
                when (today.minusDays(d).dayOfMonth) {
                    1 -> add(d, 4500.0, "Rent share", "Home", bank, 10)
                    5 -> add(d, rnd.nextInt(1400, 2100).toDouble(), "Electric bill", "Bills", bank, 10)
                    10 -> add(d, 1299.0, "Internet", "Bills", bank, 10)
                    15, 30 -> add(d, 16000.0, "Salary", "Paycheck", bank, 9, TransactionType.INCOME)
                    22 -> add(d, rnd.nextInt(1500, 4000).toDouble(), "Logo design", "Freelance", bank, 14, TransactionType.INCOME)
                }
            }
            add(12, 549.0, "Netflix", "Subscriptions", bank, 11, repeat = RepeatCycle.MONTHLY)
            db.insertTransactions(list)
            // The cash the wallet runs on.
            for (d in listOf(3L, 18L, 33L, 48L, 63L, 78L, 93L, 108L)) {
                val day = today.minusDays(d)
                db.insertTransfer(Transfer(fromAccountId = bank, toAccountId = wallet, amount = 5000.0, dateEpochDay = day.toEpochDay(), createdAtMillis = day.atTime(10, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()))
            }

            // One near its limit, one over, one comfortable; a category that already has a budget keeps it.
            val budgeted = db.getAllBudgets().map { it.categoryId }
            listOf(null to 22000.0, "Food" to 6000.0, "Coffee" to 600.0, "Transport" to 2500.0).forEach { (name, limit) ->
                val id = name?.let { cat(it, TransactionType.EXPENSE) ?: return@forEach }
                if (id !in budgeted) db.upsertBudget(Budget(categoryId = id, limitAmount = limit))
            }
            fun day(offset: Long) = today.plusDays(offset).toEpochDay()
            db.insertDebt(Debt(personName = "Juan", note = "Concert tickets", emoji = "🎫", totalAmount = 3500.0, paidAmount = 1000.0, createdEpochDay = day(-20), dueEpochDay = day(10)))
            db.insertDebt(Debt(personName = "Maria", note = "Dinner split", emoji = "🍜", totalAmount = 820.0, createdEpochDay = day(-12), dueEpochDay = day(-2)))
            db.insertDebt(Debt(personName = "Ate Liza", note = "Rent help", emoji = "🏠", totalAmount = 5000.0, paidAmount = 2000.0, direction = DebtDirection.I_OWE, createdEpochDay = day(-30), dueEpochDay = day(20)))
            // One that comes back every month, the last one already paid.
            val loanFrom = today.minusMonths(1).minusDays(3)
            val loan = Debt(
                personName = "Kuya Ben", note = "Motorcycle", emoji = "🏍️", totalAmount = 2500.0, paidAmount = 2500.0, isSettled = true, paidBeforeSettle = 0.0,
                direction = DebtDirection.I_OWE, createdEpochDay = loanFrom.toEpochDay(), dueEpochDay = loanFrom.plusDays(10).toEpochDay()
            )
            db.insertDebt(DebtLedger.withRepeat(loan, RepeatCycle.MONTHLY, 12, loanFrom))
            db.insertDebt(Debt(personName = "Paolo", note = "Gas money", emoji = "⛽", totalAmount = 600.0, paidAmount = 600.0, createdEpochDay = day(-40), isSettled = true))
            db.upsertGoal(Goal(name = "Japan Trip", emoji = "✈️", targetAmount = 60000.0, savedAmount = 18500.0, dueEpochDay = today.plusMonths(8).toEpochDay()))
            db.upsertGoal(Goal(name = "Emergency Fund", emoji = "🛟", colorHex = 0xFF34C759L, targetAmount = 50000.0, savedAmount = 32000.0))
            db.upsertGoal(Goal(name = "New Headphones", emoji = "🎧", colorHex = 0xFFFE724EL, targetAmount = 4500.0, savedAmount = 4500.0))
            addSampleHeldMoney(db, bank, wallet, today)
            repository.refreshAll()
        }
    }
}
