package com.dime.tracker

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dime.tracker.data.Account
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
import com.dime.tracker.model.DebtSummary
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LogSummaryMode
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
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
                allDebts = debts,
                incomeAddsToBudget = settings.incomeAddsToBudget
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

    /** Stops a series; [root] is the entry it repeats from. What it already logged stays. */
    fun stopRepeating(root: Transaction) = repository.saveTransaction(root.copy(repeatCycle = RepeatCycle.NONE))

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

    val goals: StateFlow<List<Goal>> = repository.goals
    val goalMoves: StateFlow<List<GoalMove>> = repository.goalMoves
    fun saveGoal(goal: Goal, accountId: Long? = null) = repository.saveGoal(goal, accountId)
    /** Into a goal (a positive [amount]) or out of it (negative), from or into [accountId]; null moves no account. */
    fun moveGoalMoney(goalId: Long, amount: Double, accountId: Long?) = repository.moveGoalMoney(goalId, amount, accountId)
    /** Deletes a goal, putting what it holds back into [returnToAccountId] (null: nowhere). */
    fun deleteGoal(goalId: Long, returnToAccountId: Long?) = repository.deleteGoal(goalId, returnToAccountId)

    /** Money moved between accounts, newest first. */
    val transfers: StateFlow<List<Transfer>> = repository.transfers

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

    /** Saved as shown (the balance now); stored as the starting balance that leads to it, in whole cents. */
    fun saveAccount(account: Account) = repository.saveAccount(account, _today.value)

    /** The first launch's setup, in one step: the accounts, then an overall budget drawing on them (on the one, if there's only one). */
    fun saveStartingSetup(budget: Budget, accounts: List<Account>) =
        repository.saveStartingSetup(accounts, budget.takeIf { it.limitAmount > 0.0 })

    fun deleteAccount(id: Long) = repository.deleteAccount(id)

    /** Moves money between two accounts as one transfer; [onMoved] gets the saved transfer, for Undo. */
    fun moveMoney(fromAccountId: Long, toAccountId: Long, amount: Double, onMoved: (Transfer) -> Unit = {}) =
        repository.moveMoney(fromAccountId, toAccountId, amount, _today.value, onMoved)

    /** Undoes a transfer: the money goes back. */
    fun deleteTransfer(transferId: Long) = repository.deleteTransfer(transferId)

    fun restoreTransfer(transfer: Transfer) = repository.restoreTransfer(transfer)

    fun saveBudget(budget: Budget) {
        repository.saveBudget(budget)
    }

    fun deleteBudget(budgetId: Long) {
        repository.deleteBudget(budgetId)
    }

    fun saveDebt(debt: Debt, alsoLogTransaction: Boolean = false, accountId: Long? = null) {
        val previous = if (debt.id != 0L) repository.debts.value.firstOrNull { it.id == debt.id } else null
        repository.saveDebt(debt)
        // Only what is still owed changed hands as a loan: anything already paid back came back too.
        val outstanding = DimeAnalytics.roundToCents((debt.totalAmount - debt.paidAmount).coerceAtLeast(0.0))
        if (alsoLogTransaction && debt.id == 0L && !debt.isSettled && outstanding > 0.005) {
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
                    amount = outstanding,
                    note = "$labelPrefix ${debt.personName}$noteSuffix",
                    categoryId = defaultCatId,
                    type = txType,
                    dateEpochDay = debt.createdEpochDay,
                    accountId = accountId
                )
            )
        } else if (alsoLogTransaction && debt.id != 0L && previous != null) {
            val paidDelta = DimeAnalytics.roundToCents(debt.paidAmount - previous.paidAmount)
            if (kotlin.math.abs(paidDelta) > 0.005) {
                val increasing = paidDelta > 0.0
                val txType = when {
                    debt.direction == DebtDirection.OWED_TO_ME && increasing -> TransactionType.INCOME
                    debt.direction == DebtDirection.OWED_TO_ME && !increasing -> TransactionType.EXPENSE
                    increasing -> TransactionType.EXPENSE
                    else -> TransactionType.INCOME
                }
                val defaultCatId = debtCategoryId(txType) ?: return
                val noteText = when {
                    increasing && debt.direction == DebtDirection.OWED_TO_ME -> "Paid back by ${debt.personName}"
                    increasing -> "Debt payment to ${debt.personName}"
                    else -> "Debt adjustment (${debt.personName})"
                }
                repository.saveTransaction(
                    Transaction(
                        amount = kotlin.math.abs(paidDelta),
                        note = noteText,
                        categoryId = defaultCatId,
                        type = txType,
                        dateEpochDay = LocalDate.now().toEpochDay(),
                        accountId = accountId
                    )
                )
            }
        }
    }

    fun recordDebtPayment(debt: Debt, paymentAmount: Double, alsoLogTransaction: Boolean, accountId: Long? = null) {
        // Never more than is still owed, and nothing at all on a settled debt (no zero-amount logs).
        val applied = DimeAnalytics.roundToCents(paymentAmount.coerceAtMost(debt.remainingAmount))
        if (applied <= 0.005) return
        val updated = DimeAnalytics.applyDebtPayment(debt, applied)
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
                    amount = applied,
                    note = actionText,
                    categoryId = defaultCatId,
                    type = txType,
                    dateEpochDay = LocalDate.now().toEpochDay(),
                    accountId = accountId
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

    private val _snackbarMessages = Channel<String>(Channel.BUFFERED)
    val snackbarMessages = _snackbarMessages.receiveAsFlow()

    private val _lastBackupAt = MutableStateFlow(
        SettingsStore.prefs(application).getLong(SettingsStore.KEY_LAST_BACKUP_AT, 0L)
    )
    val lastBackupAt: StateFlow<Long> = _lastBackupAt.asStateFlow()

    /** The backup holds every table, accounts, goals and transfers included, and restores in one step. */
    suspend fun buildBackupJson(): String = repository.buildBackupJson()

    /** Every entry as a spreadsheet, newest first. */
    suspend fun buildCsv(): String = withContext(Dispatchers.Default) {
        val state = uiState.value
        // The mark at the start is what tells Excel the file is UTF-8, so signs like ₱ come out right.
        "\uFEFF" + DimeAnalytics.exportToCsv(state.transactions, state.categoriesById, state.settings.currencyCode)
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
    }

    /**
     * Undoes the payment that settled a debt: what was paid goes back to what it was before that payment, and the
     * payment's logged entry, if it was logged, is removed. Earlier partial payments (and their entries) stay.
     */
    fun reopenDebt(debt: Debt) {
        val type = if (debt.direction == DebtDirection.OWED_TO_ME) TransactionType.INCOME else TransactionType.EXPENSE
        val note = if (debt.direction == DebtDirection.OWED_TO_ME) "Paid back by ${debt.personName}" else "Debt payment to ${debt.personName}"
        val categoryId = debtCategoryId(type)
        // Known exactly when the debt kept what was paid before it was settled; for a debt settled before that
        // was kept, the last logged payment is taken to be the one that settled it.
        val settlingPayment = debt.paidBeforeSettle?.let { DimeAnalytics.roundToCents(debt.paidAmount - it) }
        val logged = repository.transactions.value
            .filter {
                it.type == type && it.categoryId == categoryId && it.note == note && it.dateEpochDay >= debt.createdEpochDay &&
                    if (settlingPayment != null) kotlin.math.abs(it.amount - settlingPayment) <= 0.005
                    else it.amount <= debt.paidAmount + 0.005
            }
            .maxWithOrNull(compareBy<Transaction>({ it.dateEpochDay }, { it.createdAtMillis }))
        if (logged != null) repository.deleteTransaction(logged.id)
        repository.saveDebt(
            debt.copy(
                paidAmount = DimeAnalytics.reopenedPaidAmount(debt, logged?.amount),
                isSettled = false,
                paidBeforeSettle = null
            )
        )
    }

    fun deleteDebt(debtId: Long, removeLinkedTransactions: Boolean = false) {
        if (removeLinkedTransactions) {
            val debt = repository.debts.value.firstOrNull { it.id == debtId }
            if (debt != null) {
                val debtCatIds = repository.categories.value
                    .filter { it.systemKey == Category.SYSTEM_KEY_DEBT }
                    .map { it.id }
                    .toSet()
                val noteSuffix = if (debt.note.isNotBlank()) " (${debt.note})" else ""
                val initialNote = (if (debt.direction == DebtDirection.OWED_TO_ME) "Lent to" else "Borrowed from") +
                    " ${debt.personName}$noteSuffix"
                val payNote = if (debt.direction == DebtDirection.OWED_TO_ME) {
                    "Paid back by ${debt.personName}"
                } else {
                    "Debt payment to ${debt.personName}"
                }
                val adjNote = "Debt adjustment (${debt.personName})"
                repository.transactions.value
                    .filter {
                        it.categoryId in debtCatIds &&
                            it.dateEpochDay >= debt.createdEpochDay &&
                            (it.note == initialNote || it.note == payNote || it.note == adjNote)
                    }
                    .forEach { repository.deleteTransaction(it.id) }
            }
        }
        repository.deleteDebt(debtId)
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
    fun loadSampleData() {
        if (!BuildConfig.SAMPLE_DATA) return
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val db = com.dime.tracker.data.DimeDatabase.get(app)
            if (db.getAllAccounts().any { it.name == "Sample Bank" }) return@launch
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
            for (d in 1L until 120L) {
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
            db.insertDebt(Debt(personName = "Paolo", note = "Gas money", emoji = "⛽", totalAmount = 600.0, paidAmount = 600.0, createdEpochDay = day(-40), isSettled = true))
            db.upsertGoal(Goal(name = "Japan Trip", emoji = "✈️", targetAmount = 60000.0, savedAmount = 18500.0, dueEpochDay = today.plusMonths(8).toEpochDay()))
            db.upsertGoal(Goal(name = "Emergency Fund", emoji = "🛟", colorHex = 0xFF34C759L, targetAmount = 50000.0, savedAmount = 32000.0))
            db.upsertGoal(Goal(name = "New Headphones", emoji = "🎧", colorHex = 0xFFFE724EL, targetAmount = 4500.0, savedAmount = 4500.0))
            repository.refreshAll()
        }
    }
}
