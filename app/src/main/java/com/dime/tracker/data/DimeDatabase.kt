package com.dime.tracker.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetCycleAnchor
import com.dime.tracker.model.BudgetPeriod
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DebtLedger
import com.dime.tracker.model.DebtPart
import com.dime.tracker.model.DebtRepeat
import com.dime.tracker.model.Ledger
import com.dime.tracker.model.LedgerChange
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import java.time.LocalDate

/**
 * Process-wide SQLite helper. Always obtain it through [DimeDatabase.get]: one helper means one
 * connection pool shared by the app, widgets, reminders and the QS tile (no leaked connections,
 * no SQLITE_BUSY between pools).
 */
class DimeDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val appContext: Context = context.applicationContext

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE categories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                emoji TEXT NOT NULL,
                color_hex INTEGER NOT NULL,
                type TEXT NOT NULL,
                is_default INTEGER NOT NULL DEFAULT 0,
                system_key TEXT
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                amount REAL NOT NULL,
                note TEXT NOT NULL,
                category_id INTEGER NOT NULL,
                type TEXT NOT NULL,
                date_epoch_day INTEGER NOT NULL,
                created_at_millis INTEGER NOT NULL,
                repeat_cycle TEXT NOT NULL DEFAULT 'NONE',
                template_id INTEGER,
                last_generated_epoch_day INTEGER,
                account_id INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_tx_date ON transactions(date_epoch_day DESC)")
        db.execSQL("CREATE INDEX idx_tx_template ON transactions(template_id)")

        db.execSQL(
            """
            CREATE TABLE budgets (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                category_id INTEGER,
                limit_amount REAL NOT NULL,
                period TEXT NOT NULL DEFAULT 'MONTHLY',
                cycle_anchor TEXT NOT NULL DEFAULT 'STARTS_ON',
                cycle_day INTEGER,
                custom_start INTEGER,
                source TEXT NOT NULL DEFAULT 'CASH'
            )
            """.trimIndent()
        )

        createDebtsTable(db)
        addVersion8(db)
        addVersion9(db)
        addVersion11(db)
        addVersion14(db)
        addVersion15(db)
        addVersion17(db)
        seedDefaultCategories(db)
        seedDebtCategories(db)
        seedHeldCategories(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createDebtsTable(db)
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE budgets ADD COLUMN cycle_anchor TEXT NOT NULL DEFAULT 'STARTS_ON'")
            db.execSQL("ALTER TABLE budgets ADD COLUMN cycle_day INTEGER")
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE budgets ADD COLUMN custom_start INTEGER")
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE budgets ADD COLUMN source TEXT NOT NULL DEFAULT 'CASH'")
        }
        if (oldVersion < 7) {
            db.execSQL("ALTER TABLE transactions ADD COLUMN account_id INTEGER")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE categories ADD COLUMN system_key TEXT")
            db.execSQL("ALTER TABLE transactions ADD COLUMN last_generated_epoch_day INTEGER")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_template ON transactions(template_id)")
            // Existing recurring roots resume after their latest generated instance, so
            // instances the user already deleted stay deleted.
            db.execSQL(
                """
                UPDATE transactions SET last_generated_epoch_day = MAX(
                    date_epoch_day,
                    COALESCE((SELECT MAX(t2.date_epoch_day) FROM transactions t2
                              WHERE t2.template_id = transactions.id), date_epoch_day)
                )
                WHERE repeat_cycle != 'NONE' AND template_id IS NULL
                """.trimIndent()
            )
            seedDebtCategories(db)
        }
        if (oldVersion < 9) addVersion9(db)
        if (oldVersion < 8) {
            addVersion8(db)
            // Before accounts are brought in, which are saved with these columns.
            addVersion11(db)
            importLegacyAccountsAndGoals(db)
        }
        if (oldVersion < 10) seedHeldCategories(db)
        if (oldVersion < 11) addVersion11(db)
        if (oldVersion < 12) {
            // A test build kept held money apart from accounts; held accounts replaced it.
            db.execSQL("DROP INDEX IF EXISTS idx_tx_fund")
            db.execSQL("DROP TABLE IF EXISTS held_funds")
        }
        if (oldVersion < 13) {
            // The built-in category for managed funds was named "Held Money" before.
            db.execSQL("UPDATE categories SET name = 'Managed Funds' WHERE system_key = ? AND name = 'Held Money'", arrayOf<Any>(Category.SYSTEM_KEY_HELD))
        }
        if (oldVersion < 14) addVersion14(db)
        if (oldVersion < 15) addVersion15(db)
        // Managed money is any kind of money, not only for a home. An icon the user picked stays.
        if (oldVersion < 16) db.execSQL(
            "UPDATE categories SET emoji = ? WHERE system_key = ? AND emoji = '🏠'", arrayOf<Any>(MANAGED_EMOJI, Category.SYSTEM_KEY_HELD)
        )
        if (oldVersion < 17) addVersion17(db)
    }

    /** The accounts left out of the totals, known as soon as the database opens: alarms and widgets need them too. */
    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        DimeAnalytics.hiddenAccountIds = db.rawQuery("SELECT id FROM accounts WHERE included = 0", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getLong(0)) }
        }
    }

    /** Version 17: debts can come back by themselves, and a series keeps its days when another of its entries takes over. */
    private fun addVersion17(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN repeat_from INTEGER")
        db.execSQL("ALTER TABLE debts ADD COLUMN repeat_cycle TEXT")
        db.execSQL("ALTER TABLE debts ADD COLUMN repeat_amount REAL")
        db.execSQL("ALTER TABLE debts ADD COLUMN repeat_from INTEGER")
        db.execSQL("ALTER TABLE debts ADD COLUMN repeat_due_from INTEGER")
        db.execSQL("ALTER TABLE debts ADD COLUMN repeat_count INTEGER")
        db.execSQL("ALTER TABLE debts ADD COLUMN repeat_left INTEGER")
        db.execSQL("ALTER TABLE debts ADD COLUMN in_series INTEGER NOT NULL DEFAULT 0")
    }

    /** Version 15: entries and transfers are linked to their debt, instead of being matched by name. */
    private fun addVersion15(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN debt_id INTEGER")
        db.execSQL("ALTER TABLE transactions ADD COLUMN debt_part TEXT")
        db.execSQL("ALTER TABLE transactions ADD COLUMN debt_pair INTEGER")
        db.execSQL("ALTER TABLE transfers ADD COLUMN debt_id INTEGER")
    }

    /**
     * Version 14: a debt knows the managed account it's owed to, so repayments go back into it. Debts made before are
     * linked by name, except ones logged as "Borrowed from ...", whose money never left the managed account.
     */
    private fun addVersion14(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE debts ADD COLUMN managed_account_id INTEGER")
        db.execSQL(
            """
            UPDATE debts SET managed_account_id =
                (SELECT a.id FROM accounts a WHERE a.is_held = 1 AND a.name = debts.person_name ORDER BY a.id LIMIT 1)
            WHERE direction = 'I_OWE' AND NOT EXISTS (
                SELECT 1 FROM transactions t
                WHERE t.date_epoch_day = debts.created_epoch_day AND t.note LIKE 'Borrowed from ' || debts.person_name || '%'
            )
            """.trimIndent()
        )
    }

    /** Version 11: an account can hold someone else's money, and can be left out of the totals and budgets. */
    private fun addVersion11(db: SQLiteDatabase) {
        val cols = db.rawQuery("PRAGMA table_info(accounts)", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(1)) }
        }
        if ("is_held" !in cols) db.execSQL("ALTER TABLE accounts ADD COLUMN is_held INTEGER NOT NULL DEFAULT 0")
        if ("included" !in cols) db.execSQL("ALTER TABLE accounts ADD COLUMN included INTEGER NOT NULL DEFAULT 1")
    }


    /** Version 9: a goal keeps its history, the money put into it and taken out. */
    private fun addVersion9(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS goal_moves (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                goal_id INTEGER NOT NULL,
                account_id INTEGER,
                amount REAL NOT NULL,
                date_epoch_day INTEGER NOT NULL,
                created_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    /**
     * Version 8: accounts, goals and transfers move into the database, so a change to one of them is saved in the
     * same step as anything it touches; and a settled debt remembers what had been paid before it was settled.
     */
    private fun addVersion8(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS accounts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                type TEXT NOT NULL,
                starting_balance REAL NOT NULL DEFAULT 0,
                color_hex INTEGER NOT NULL,
                last_digits TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS goals (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                emoji TEXT NOT NULL,
                color_hex INTEGER NOT NULL,
                target_amount REAL NOT NULL,
                saved_amount REAL NOT NULL DEFAULT 0,
                due_epoch_day INTEGER,
                last_account_id INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS transfers (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                from_account_id INTEGER NOT NULL,
                to_account_id INTEGER NOT NULL,
                amount REAL NOT NULL,
                date_epoch_day INTEGER NOT NULL,
                created_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("ALTER TABLE debts ADD COLUMN paid_before_settle REAL")
    }

    /**
     * Moves accounts and goals out of the preferences files earlier versions kept them in ([LegacyAccountsAndGoals]),
     * under the same ids, so entries, budgets and goals still point at the same accounts. Unreadable items are
     * skipped rather than failing the upgrade.
     */
    private fun importLegacyAccountsAndGoals(db: SQLiteDatabase) {
        val legacy = LegacyAccountsAndGoals.read(appContext)
        legacy.accounts.forEach { a ->
            db.insertWithOnConflict("accounts", null, accountValues(a).apply { put("id", a.id) }, SQLiteDatabase.CONFLICT_IGNORE)
        }
        legacy.goals.forEach { g ->
            db.insertWithOnConflict("goals", null, goalValues(g).apply { put("id", g.id) }, SQLiteDatabase.CONFLICT_IGNORE)
        }
        keepAccountIdsUnique(db, legacy.nextAccountId - 1)
    }

    /**
     * A new account never takes an id that entries, transfers, goals or budgets still point to (a deleted account's),
     * or it would take that account's money with it.
     */
    private fun keepAccountIdsUnique(db: SQLiteDatabase, atLeast: Long = 0L) {
        fun highest(sql: String) = DatabaseUtils.longForQuery(db, sql, null)
        val budgetSources = db.rawQuery("SELECT source FROM budgets WHERE source LIKE 'ACCOUNT:%'", null).use { c ->
            var top = 0L
            while (c.moveToNext()) top = maxOf(top, Budget.sourceAccountOf(c.getString(0)) ?: 0L)
            top
        }
        val top = maxOf(
            atLeast,
            budgetSources,
            highest("SELECT COALESCE(MAX(id), 0) FROM accounts"),
            highest("SELECT COALESCE(MAX(account_id), 0) FROM transactions"),
            highest("SELECT COALESCE(MAX(MAX(from_account_id, to_account_id)), 0) FROM transfers"),
            highest("SELECT COALESCE(MAX(last_account_id), 0) FROM goals"),
            highest("SELECT COALESCE(MAX(account_id), 0) FROM goal_moves")
        )
        if (top <= 0L) return
        db.execSQL("UPDATE sqlite_sequence SET seq = MAX(seq, ?) WHERE name = 'accounts'", arrayOf<Any>(top))
        if (highest("SELECT COUNT(*) FROM sqlite_sequence WHERE name = 'accounts'") == 0L) {
            db.execSQL("INSERT INTO sqlite_sequence(name, seq) VALUES ('accounts', ?)", arrayOf<Any>(top))
        }
    }

    private fun createDebtsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS debts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                person_name TEXT NOT NULL,
                note TEXT NOT NULL,
                emoji TEXT NOT NULL,
                color_hex INTEGER NOT NULL,
                total_amount REAL NOT NULL,
                paid_amount REAL NOT NULL DEFAULT 0,
                direction TEXT NOT NULL,
                created_epoch_day INTEGER NOT NULL,
                due_epoch_day INTEGER,
                is_settled INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_debts_settled ON debts(is_settled ASC, id DESC)")
    }

    private fun seedDefaultCategories(db: SQLiteDatabase) {
        defaultCategories().forEach { db.insert("categories", null, categoryValues(it)) }
    }

    /** Dedicated categories for loan transfers so they don't pollute Food/Paycheck insights. */
    private fun seedDebtCategories(db: SQLiteDatabase) {
        TransactionType.entries.forEach { type ->
            val exists = db.rawQuery(
                "SELECT 1 FROM categories WHERE system_key = ? AND type = ? LIMIT 1",
                arrayOf(Category.SYSTEM_KEY_DEBT, type.name)
            ).use { it.moveToFirst() }
            if (!exists) {
                db.insert(
                    "categories", null, categoryValues(
                        Category(
                            name = "Debts & Loans",
                            emoji = "🤝",
                            colorHex = 0xFF859977L,
                            type = type,
                            isDefault = true,
                            systemKey = Category.SYSTEM_KEY_DEBT
                        )
                    )
                )
            }
        }
    }

    /** The category entries of held money are logged under, so they never land in Food or Paycheck. */
    private fun seedHeldCategories(db: SQLiteDatabase) {
        TransactionType.entries.forEach { type ->
            val exists = db.rawQuery(
                "SELECT 1 FROM categories WHERE system_key = ? AND type = ? LIMIT 1",
                arrayOf(Category.SYSTEM_KEY_HELD, type.name)
            ).use { it.moveToFirst() }
            if (!exists) {
                db.insert(
                    "categories", null, categoryValues(
                        Category(
                            name = "Managed Funds",
                            emoji = MANAGED_EMOJI,
                            colorHex = 0xFF158AB1L,
                            type = type,
                            isDefault = true,
                            systemKey = Category.SYSTEM_KEY_HELD
                        )
                    )
                )
            }
        }
    }

    private fun categoryValues(cat: Category) = ContentValues().apply {
        put("name", cat.name.trim())
        put("emoji", cat.emoji)
        put("color_hex", cat.colorHex)
        put("type", cat.type.name)
        put("is_default", if (cat.isDefault) 1 else 0)
        if (cat.systemKey != null) put("system_key", cat.systemKey) else putNull("system_key")
    }

    /** Runs [block] inside one SQLite transaction (all-or-nothing). */
    inline fun <T> inTransaction(block: SQLiteDatabase.() -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val result = db.block()
            db.setTransactionSuccessful()
            return result
        } finally {
            db.endTransaction()
        }
    }

    // ---------------------------------------------------------------- categories

    fun getAllCategories(): List<Category> {
        val list = mutableListOf<Category>()
        readableDatabase.rawQuery(
            "SELECT id, name, emoji, color_hex, type, is_default, system_key FROM categories ORDER BY id ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Category(
                        id = cursor.getLong(0),
                        name = cursor.getString(1),
                        emoji = cursor.getString(2),
                        colorHex = cursor.getLong(3),
                        type = runCatching { TransactionType.valueOf(cursor.getString(4)) }.getOrDefault(TransactionType.EXPENSE),
                        isDefault = cursor.getInt(5) == 1,
                        systemKey = cursor.getStringOrNull(6)
                    )
                )
            }
        }
        return list
    }

    fun insertCategory(category: Category): Long =
        writableDatabase.insert("categories", null, categoryValues(category))

    fun updateCategory(category: Category) {
        writableDatabase.update(
            "categories",
            categoryValues(category),
            "id = ? AND system_key IS NULL",
            arrayOf(category.id.toString())
        )
    }

    /** Deletes a category with its budget, first moving its entries to [moveToId] when there is one. */
    fun deleteCategory(categoryId: Long, moveToId: Long? = null) = inTransaction {
        if (moveToId != null) update("transactions", ContentValues().apply { put("category_id", moveToId) }, "category_id = ?", arrayOf(categoryId.toString()))
        delete("categories", "id = ? AND system_key IS NULL", arrayOf(categoryId.toString()))
        delete("budgets", "category_id = ?", arrayOf(categoryId.toString()))
        Unit
    }

    // -------------------------------------------------------------- transactions

    fun getAllTransactions(): List<Transaction> {
        val list = mutableListOf<Transaction>()
        readableDatabase.rawQuery(
            """
            SELECT id, amount, note, category_id, type, date_epoch_day, created_at_millis,
                   repeat_cycle, template_id, last_generated_epoch_day, account_id,
                   debt_id, debt_part, debt_pair, repeat_from
            FROM transactions
            ORDER BY date_epoch_day DESC, created_at_millis DESC, id DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) list.add(cursor.toTransaction())
        }
        return list
    }

    private fun Cursor.toTransaction() = Transaction(
        id = getLong(0),
        amount = getDouble(1),
        note = getString(2),
        categoryId = getLong(3),
        type = runCatching { TransactionType.valueOf(getString(4)) }.getOrDefault(TransactionType.EXPENSE),
        dateEpochDay = getLong(5),
        createdAtMillis = getLong(6),
        repeatCycle = runCatching { RepeatCycle.valueOf(getString(7)) }.getOrDefault(RepeatCycle.NONE),
        templateId = if (isNull(8)) null else getLong(8),
        lastGeneratedEpochDay = if (isNull(9)) null else getLong(9),
        accountId = if (isNull(10)) null else getLong(10),
        debtId = if (isNull(11)) null else getLong(11),
        debtPart = if (isNull(12)) null else runCatching { DebtPart.valueOf(getString(12)) }.getOrNull(),
        debtPair = if (isNull(13)) null else getLong(13),
        repeatFromEpochDay = if (isNull(14)) null else getLong(14)
    )

    private fun transactionValues(tx: Transaction, includeCreated: Boolean) = ContentValues().apply {
        put("amount", tx.amount)
        put("note", tx.note.trim())
        put("category_id", tx.categoryId)
        put("type", tx.type.name)
        put("date_epoch_day", tx.dateEpochDay)
        if (includeCreated) put("created_at_millis", tx.createdAtMillis)
        put("repeat_cycle", tx.repeatCycle.name)
        if (tx.templateId != null) put("template_id", tx.templateId) else putNull("template_id")
        if (tx.lastGeneratedEpochDay != null) put("last_generated_epoch_day", tx.lastGeneratedEpochDay)
        else putNull("last_generated_epoch_day")
        if (tx.accountId != null) put("account_id", tx.accountId) else putNull("account_id")
        put("debt_id", tx.debtId)
        put("debt_part", tx.debtPart?.name)
        put("debt_pair", tx.debtPair)
        put("repeat_from", tx.repeatFromEpochDay)
    }

    fun insertTransaction(tx: Transaction): Long =
        writableDatabase.insert("transactions", null, transactionValues(tx, includeCreated = true))

    fun insertTransactions(list: List<Transaction>) = inTransaction {
        list.forEach { insert("transactions", null, transactionValues(it, includeCreated = true)) }
    }

    /** Re-inserts a deleted row under its old id (Undo), with every column, its account included. */
    fun restoreTransaction(tx: Transaction) {
        writableDatabase.insert("transactions", null, transactionValues(tx, includeCreated = true).apply { put("id", tx.id) })
    }

    fun updateTransaction(tx: Transaction) {
        writableDatabase.update(
            "transactions",
            transactionValues(tx, includeCreated = false),
            "id = ?",
            arrayOf(tx.id.toString())
        )
    }

    fun deleteTransaction(txId: Long) {
        writableDatabase.delete("transactions", "id = ?", arrayOf(txId.toString()))
    }

    /**
     * Adds every charge and every repeating debt due up to [today] and advances each root's
     * `last_generated_epoch_day`, atomically. Safe to call from any process component
     * (app, widget, reminder) — the shared transaction prevents duplicate inserts.
     * Returns the number of entries and debts saved.
     */
    @Synchronized
    fun materializeDueRecurring(today: LocalDate = LocalDate.now()): Int {
        val todayEpoch = today.toEpochDay()
        val hasPending = readableDatabase.rawQuery(
            "SELECT 1 FROM transactions WHERE repeat_cycle != 'NONE' AND template_id IS NULL " +
                "AND date_epoch_day <= ? AND (last_generated_epoch_day IS NULL OR last_generated_epoch_day < ?) LIMIT 1",
            arrayOf(todayEpoch.toString(), todayEpoch.toString())
        ).use { it.moveToFirst() }
        val hasRepeatingDebt = readableDatabase.rawQuery("SELECT 1 FROM debts WHERE repeat_cycle IS NOT NULL LIMIT 1", null).use { it.moveToFirst() }
        if (!hasPending && (!hasRepeatingDebt || getAllDebts().none { d -> DebtLedger.nextRepeat(d)?.let { it <= today } == true })) return 0

        return inTransaction {
            val change = DebtLedger.repeatsDue(Ledger(getAllDebts(), getAllTransactions(), getAllTransfers(), getAllCategories(), getAllAccounts()), today)
            applyLedger(change)
            val cv = ContentValues().apply { put("last_generated_epoch_day", todayEpoch) }
            update(
                "transactions", cv,
                "repeat_cycle != 'NONE' AND template_id IS NULL AND date_epoch_day <= ? " +
                    "AND (last_generated_epoch_day IS NULL OR last_generated_epoch_day < ?)",
                arrayOf(todayEpoch.toString(), todayEpoch.toString())
            )
            change.transactions.size + change.debts.size
        }
    }

    // ------------------------------------------------------------------- budgets

    fun getAllBudgets(): List<Budget> {
        val list = mutableListOf<Budget>()
        readableDatabase.rawQuery(
            """
            SELECT id, category_id, limit_amount, period, cycle_anchor, cycle_day, custom_start, source
            FROM budgets
            ORDER BY CASE WHEN category_id IS NULL THEN 0 ELSE 1 END, id ASC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Budget(
                        id = cursor.getLong(0),
                        categoryId = if (cursor.isNull(1)) null else cursor.getLong(1),
                        limitAmount = cursor.getDouble(2),
                        period = runCatching { BudgetPeriod.valueOf(cursor.getString(3)) }.getOrDefault(BudgetPeriod.MONTHLY),
                        cycleAnchor = runCatching { BudgetCycleAnchor.valueOf(cursor.getString(4)) }.getOrDefault(BudgetCycleAnchor.STARTS_ON),
                        cycleDay = if (cursor.isNull(5)) null else cursor.getInt(5),
                        customStartEpochDay = if (cursor.isNull(6)) null else cursor.getLong(6),
                        source = Budget.sourceOf(cursor.getString(7)),
                        sourceAccountId = Budget.sourceAccountOf(cursor.getString(7))
                    )
                )
            }
        }
        return list
    }

    fun upsertBudget(budget: Budget) = inTransaction {
        // An edited budget keeps its row, even when its category changes; a new one replaces any
        // budget already set for the same category (one budget per category).
        val editedId: Long? = budget.id.takeIf { it != 0L }?.let { id ->
            rawQuery("SELECT id FROM budgets WHERE id = ?", arrayOf(id.toString())).use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        }
        val existingId: Long? = editedId ?: if (budget.categoryId == null) {
            rawQuery("SELECT id FROM budgets WHERE category_id IS NULL LIMIT 1", null).use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        } else {
            rawQuery(
                "SELECT id FROM budgets WHERE category_id = ? LIMIT 1",
                arrayOf(budget.categoryId.toString())
            ).use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        }

        val cv = ContentValues().apply {
            if (budget.categoryId != null) put("category_id", budget.categoryId) else putNull("category_id")
            put("limit_amount", budget.limitAmount)
            put("period", budget.period.name)
            put("cycle_anchor", budget.cycleAnchor.name)
            if (budget.cycleDay != null) put("cycle_day", budget.cycleDay) else putNull("cycle_day")
            if (budget.customStartEpochDay != null) put("custom_start", budget.customStartEpochDay) else putNull("custom_start")
            put("source", budget.sourceKey)
        }

        fun cycleOf(id: Long): List<String?>? =
            rawQuery("SELECT period, cycle_anchor, cycle_day, custom_start FROM budgets WHERE id = ?", arrayOf(id.toString())).use { c ->
                if (c.moveToFirst()) List(4) { c.getString(it) } else null
            }
        val before = existingId?.let(::cycleOf)

        if (existingId != null) {
            update("budgets", cv, "id = ?", arrayOf(existingId.toString()))
        } else {
            insert("budgets", null, cv)
        }

        // When the overall budget's cycle changes, category budgets that shared it follow; ones with their own keep it.
        if (budget.categoryId == null && before != null && cycleOf(existingId) != before) {
            val cascade = ContentValues().apply {
                put("period", budget.period.name)
                put("cycle_anchor", budget.cycleAnchor.name)
                if (budget.cycleDay != null) put("cycle_day", budget.cycleDay) else putNull("cycle_day")
                if (budget.customStartEpochDay != null) put("custom_start", budget.customStartEpochDay) else putNull("custom_start")
            }
            // IFNULL, as nothing equals NULL in SQL.
            update(
                "budgets", cascade,
                "category_id IS NOT NULL AND IFNULL(period, '') = ? AND IFNULL(cycle_anchor, '') = ? AND IFNULL(cycle_day, '') || '' = ? AND IFNULL(custom_start, '') || '' = ?",
                before.map { it.orEmpty() }.toTypedArray()
            )
        }
        Unit
    }

    fun deleteBudget(budgetId: Long) {
        writableDatabase.delete("budgets", "id = ?", arrayOf(budgetId.toString()))
    }

    // --------------------------------------------------------------------- debts

    fun getAllDebts(): List<Debt> {
        val list = mutableListOf<Debt>()
        readableDatabase.rawQuery(
            """
            SELECT id, person_name, note, emoji, color_hex, total_amount, paid_amount,
                   direction, created_epoch_day, due_epoch_day, is_settled, paid_before_settle,
                   managed_account_id, in_series, repeat_cycle, repeat_amount, repeat_from, repeat_due_from, repeat_count, repeat_left
            FROM debts
            ORDER BY is_settled ASC,
                     CASE WHEN due_epoch_day IS NULL THEN 1 ELSE 0 END ASC,
                     due_epoch_day ASC,
                     id DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Debt(
                        id = cursor.getLong(0),
                        personName = cursor.getString(1),
                        note = cursor.getString(2),
                        emoji = cursor.getString(3),
                        colorHex = cursor.getLong(4),
                        totalAmount = cursor.getDouble(5),
                        paidAmount = cursor.getDouble(6),
                        direction = runCatching { DebtDirection.valueOf(cursor.getString(7)) }.getOrDefault(DebtDirection.OWED_TO_ME),
                        createdEpochDay = cursor.getLong(8),
                        dueEpochDay = if (cursor.isNull(9)) null else cursor.getLong(9),
                        isSettled = cursor.getInt(10) == 1,
                        paidBeforeSettle = if (cursor.isNull(11)) null else cursor.getDouble(11),
                        managedAccountId = if (cursor.isNull(12)) null else cursor.getLong(12),
                        inSeries = cursor.getInt(13) != 0,
                        repeat = cursor.toDebtRepeat(14)
                    )
                )
            }
        }
        return list
    }

    /** A debt's repeat from the six columns from [at] on. */
    private fun Cursor.toDebtRepeat(at: Int): DebtRepeat? {
        val cycle = getStringOrNull(at)?.let { runCatching { RepeatCycle.valueOf(it) }.getOrNull() } ?: return null
        if (cycle == RepeatCycle.NONE || isNull(at + 1) || isNull(at + 2)) return null
        return DebtRepeat(
            cycle = cycle, amount = getDouble(at + 1), fromEpochDay = getLong(at + 2),
            dueFromEpochDay = if (isNull(at + 3)) null else getLong(at + 3),
            count = getInt(at + 4), left = if (isNull(at + 5)) null else getInt(at + 5)
        )
    }

    private fun debtValues(debt: Debt) = ContentValues().apply {
        put("person_name", debt.personName.trim())
        put("note", debt.note.trim())
        put("emoji", debt.emoji)
        put("color_hex", debt.colorHex)
        put("total_amount", debt.totalAmount)
        put("paid_amount", debt.paidAmount)
        put("direction", debt.direction.name)
        put("created_epoch_day", debt.createdEpochDay)
        if (debt.dueEpochDay != null) put("due_epoch_day", debt.dueEpochDay) else putNull("due_epoch_day")
        put("is_settled", if (debt.isSettled) 1 else 0)
        if (debt.paidBeforeSettle != null) put("paid_before_settle", debt.paidBeforeSettle) else putNull("paid_before_settle")
        if (debt.managedAccountId != null) put("managed_account_id", debt.managedAccountId) else putNull("managed_account_id")
        put("in_series", if (debt.inSeries) 1 else 0)
        put("repeat_cycle", debt.repeat?.cycle?.name)
        put("repeat_amount", debt.repeat?.amount)
        put("repeat_from", debt.repeat?.fromEpochDay)
        put("repeat_due_from", debt.repeat?.dueFromEpochDay)
        put("repeat_count", debt.repeat?.count)
        put("repeat_left", debt.repeat?.left)
    }

    /** Saves a debt and what is linked to it in one step: all of it, or none. */
    fun applyLedger(change: LedgerChange) = inTransaction {
        fun remove(table: String, ids: Set<Long>) = ids.forEach { delete(table, "id = ?", arrayOf(it.toString())) }
        fun save(table: String, id: Long, values: ContentValues): Long {
            if (id > 0L) values.put("id", id)
            val saved = insertWithOnConflict(table, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            check(saved != -1L) { "Could not save to $table" }
            return saved
        }
        remove("transactions", change.deletedTransactionIds)
        remove("transfers", change.deletedTransferIds)
        remove("debts", change.deletedDebtIds)
        // New debts get their id here, and what is linked to them follows.
        val newDebts = HashMap<Long, Long>()
        change.debts.forEach { d ->
            val id = save("debts", d.id, debtValues(d))
            if (d.id <= 0L) newDebts[if (d.id == 0L) LedgerChange.NEW_DEBT else d.id] = id
        }
        fun debtOf(id: Long?) = if (id != null && id < 0L) newDebts[id] else id
        change.transactions.forEach { t ->
            save("transactions", t.id, transactionValues(t.copy(debtId = debtOf(t.debtId)), includeCreated = true))
        }
        change.transfers.forEach { t -> save("transfers", t.id, transferValues(t.copy(debtId = debtOf(t.debtId)))) }
    }

    fun insertDebt(debt: Debt): Long = writableDatabase.insert("debts", null, debtValues(debt))

    fun updateDebt(debt: Debt) {
        writableDatabase.update("debts", debtValues(debt), "id = ?", arrayOf(debt.id.toString()))
    }

    fun deleteDebt(debtId: Long) {
        writableDatabase.delete("debts", "id = ?", arrayOf(debtId.toString()))
    }

    // ------------------------------------------------------------------ accounts

    fun getAllAccounts(): List<Account> {
        val list = mutableListOf<Account>()
        readableDatabase.rawQuery(
            "SELECT id, name, type, starting_balance, color_hex, last_digits, is_held, included FROM accounts ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Account(
                        id = c.getLong(0),
                        name = c.getString(1),
                        type = AccountType.fromKey(c.getString(2)),
                        balance = c.getDouble(3),
                        colorHex = c.getLong(4),
                        lastDigits = c.getString(5),
                        isHeld = c.getInt(6) != 0,
                        included = c.getInt(7) != 0
                    )
                )
            }
        }
        // Every read of the accounts passes here: entries on accounts left out stay out of budgets and insights.
        DimeAnalytics.hiddenAccountIds = list.filterNot { it.included }.mapTo(HashSet()) { it.id }
        return list
    }

    /** [Account.balance] is stored as the starting balance. */
    private fun accountValues(a: Account) = ContentValues().apply {
        put("name", a.name.trim())
        put("type", a.type.key)
        put("starting_balance", a.balance)
        put("color_hex", a.colorHex)
        put("last_digits", a.lastDigits)
        put("is_held", if (a.isHeld) 1 else 0)
        put("included", if (a.included) 1 else 0)
    }

    /** Saves an account, its [Account.balance] being the starting balance; returns its id. */
    fun upsertAccount(account: Account): Long {
        if (account.id == 0L) return writableDatabase.insertOrThrow("accounts", null, accountValues(account))
        writableDatabase.update("accounts", accountValues(account), "id = ?", arrayOf(account.id.toString()))
        return account.id
    }

    /**
     * Deletes an account. Budgets that drew on it alone go back to counting every account, in the same step:
     * otherwise they'd count nothing from then on and look on track forever.
     */
    fun deleteAccount(accountId: Long) = inTransaction {
        // The budget keeps the kind of money it drew on (cash, e-wallet), as budgets made before accounts did.
        val kind = rawQuery("SELECT type FROM accounts WHERE id = ?", arrayOf(accountId.toString()))
            .use { if (it.moveToFirst()) AccountType.fromKey(it.getString(0)).source?.name else null } ?: "CASH"
        delete("accounts", "id = ?", arrayOf(accountId.toString()))
        update("budgets", ContentValues().apply { put("source", kind) }, "source = ?", arrayOf("ACCOUNT:$accountId"))
        update("debts", ContentValues().apply { putNull("managed_account_id") }, "managed_account_id = ?", arrayOf(accountId.toString()))
        Unit
    }

    /** Adds [delta] to an account's starting balance, in whole cents. Runs inside the caller's transaction. */
    private fun SQLiteDatabase.shiftStartingBalance(accountId: Long, delta: Double) {
        val current = rawQuery("SELECT starting_balance FROM accounts WHERE id = ?", arrayOf(accountId.toString()))
            .use { if (it.moveToFirst()) it.getDouble(0) else null } ?: return
        update(
            "accounts",
            ContentValues().apply { put("starting_balance", DimeAnalytics.roundToCents(current + delta)) },
            "id = ?",
            arrayOf(accountId.toString())
        )
    }

    /** The first launch's setup in one step: the accounts, then the overall budget across all of them. */
    fun saveStartingSetup(accounts: List<Account>, budget: Budget?): List<Long> = inTransaction {
        val ids = accounts.map { insertOrThrow("accounts", null, accountValues(it.copy(id = 0L))) }
        if (budget != null) upsertBudget(budget.copy(sourceAccountId = null))
        ids
    }

    // --------------------------------------------------------------------- goals

    fun getAllGoals(): List<Goal> {
        val list = mutableListOf<Goal>()
        readableDatabase.rawQuery(
            """
            SELECT id, name, emoji, color_hex, target_amount, saved_amount, due_epoch_day, last_account_id
            FROM goals ORDER BY id ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Goal(
                        id = c.getLong(0),
                        name = c.getString(1),
                        emoji = c.getString(2),
                        colorHex = c.getLong(3),
                        targetAmount = c.getDouble(4),
                        savedAmount = c.getDouble(5),
                        dueEpochDay = if (c.isNull(6)) null else c.getLong(6),
                        lastAccountId = if (c.isNull(7)) null else c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    private fun goalValues(g: Goal) = ContentValues().apply {
        put("name", g.name.trim())
        put("emoji", g.emoji)
        put("color_hex", g.colorHex)
        put("target_amount", g.targetAmount)
        put("saved_amount", g.savedAmount)
        if (g.dueEpochDay != null) put("due_epoch_day", g.dueEpochDay) else putNull("due_epoch_day")
        if (g.lastAccountId != null) put("last_account_id", g.lastAccountId) else putNull("last_account_id")
    }

    /**
     * Saves a goal and records any change in "already saved" in its history. When [accountId] is
     * provided, the delta is also taken from (or returned to) that account in the same transaction.
     */
    fun upsertGoal(goal: Goal, accountId: Long? = null): Long = inTransaction {
        val before = if (goal.id == 0L) 0.0 else savedInGoal(goal.id) ?: return@inTransaction goal.id
        val change = DimeAnalytics.roundToCents(goal.savedAmount - before)
        val savedGoal = if (change != 0.0 && accountId != null) goal.copy(lastAccountId = accountId) else goal
        val id = if (savedGoal.id == 0L) insertOrThrow("goals", null, goalValues(savedGoal)) else {
            update("goals", goalValues(savedGoal), "id = ?", arrayOf(savedGoal.id.toString()))
            savedGoal.id
        }
        if (change != 0.0) {
            insertOrThrow(
                "goal_moves", null,
                goalMoveValues(GoalMove(0L, id, accountId, change, LocalDate.now().toEpochDay(), System.currentTimeMillis()))
            )
            if (accountId != null) shiftStartingBalance(accountId, -change)
        }
        id
    }

    private fun SQLiteDatabase.savedInGoal(goalId: Long): Double? =
        rawQuery("SELECT saved_amount FROM goals WHERE id = ?", arrayOf(goalId.toString()))
            .use { if (it.moveToFirst()) it.getDouble(0) else null }

    /**
     * Puts money into a goal (a positive [amount]) or takes it out (negative; never more than it holds), taking it
     * from or putting it back into [accountId] in the same step. With no account, only the goal changes.
     * Returns what moved.
     */
    fun moveGoalMoney(goalId: Long, amount: Double, accountId: Long?): Double = inTransaction {
        val saved = savedInGoal(goalId) ?: return@inTransaction 0.0
        val moved = DimeAnalytics.goalMoneyMove(saved, amount)
        if (moved == 0.0) return@inTransaction 0.0
        update(
            "goals",
            ContentValues().apply {
                put("saved_amount", DimeAnalytics.roundToCents(saved + moved))
                if (accountId != null) put("last_account_id", accountId)
            },
            "id = ?",
            arrayOf(goalId.toString())
        )
        insertOrThrow(
            "goal_moves", null,
            goalMoveValues(GoalMove(0L, goalId, accountId, moved, LocalDate.now().toEpochDay(), System.currentTimeMillis()))
        )
        if (accountId != null) shiftStartingBalance(accountId, -moved)
        moved
    }

    /** Deletes a goal and, in the same step, puts what it holds back into [returnToAccountId] (none: nowhere). */
    fun deleteGoal(goalId: Long, returnToAccountId: Long?) = inTransaction {
        val saved = savedInGoal(goalId) ?: return@inTransaction
        delete("goals", "id = ?", arrayOf(goalId.toString()))
        delete("goal_moves", "goal_id = ?", arrayOf(goalId.toString()))
        if (returnToAccountId != null && saved > 0.0) shiftStartingBalance(returnToAccountId, saved)
        Unit
    }

    /** Every goal's history, newest first. */
    fun getAllGoalMoves(): List<GoalMove> {
        val list = mutableListOf<GoalMove>()
        readableDatabase.rawQuery(
            "SELECT id, goal_id, account_id, amount, date_epoch_day, created_at_millis FROM goal_moves ORDER BY id DESC", null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    GoalMove(
                        id = c.getLong(0),
                        goalId = c.getLong(1),
                        accountId = if (c.isNull(2)) null else c.getLong(2),
                        amount = c.getDouble(3),
                        dateEpochDay = c.getLong(4),
                        createdAtMillis = c.getLong(5)
                    )
                )
            }
        }
        return list
    }

    private fun goalMoveValues(m: GoalMove) = ContentValues().apply {
        put("goal_id", m.goalId)
        if (m.accountId != null) put("account_id", m.accountId) else putNull("account_id")
        put("amount", m.amount)
        put("date_epoch_day", m.dateEpochDay)
        put("created_at_millis", m.createdAtMillis)
    }

    // ----------------------------------------------------------------- transfers

    fun getAllTransfers(): List<Transfer> {
        val list = mutableListOf<Transfer>()
        readableDatabase.rawQuery(
            """
            SELECT id, from_account_id, to_account_id, amount, date_epoch_day, created_at_millis, debt_id
            FROM transfers
            ORDER BY date_epoch_day DESC, created_at_millis DESC, id DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Transfer(
                        id = c.getLong(0),
                        fromAccountId = c.getLong(1),
                        toAccountId = c.getLong(2),
                        amount = c.getDouble(3),
                        dateEpochDay = c.getLong(4),
                        createdAtMillis = c.getLong(5),
                        debtId = if (c.isNull(6)) null else c.getLong(6)
                    )
                )
            }
        }
        return list
    }

    private fun transferValues(t: Transfer) = ContentValues().apply {
        put("from_account_id", t.fromAccountId)
        put("to_account_id", t.toAccountId)
        put("amount", t.amount)
        put("date_epoch_day", t.dateEpochDay)
        put("created_at_millis", t.createdAtMillis)
        put("debt_id", t.debtId)
    }

    /** Saves a transfer in one step; one with an id (an undone delete) comes back under that id. Returns its id. */
    fun insertTransfer(t: Transfer): Long =
        writableDatabase.insertOrThrow("transfers", null, transferValues(t).apply { if (t.id != 0L) put("id", t.id) })

    fun deleteTransfer(transferId: Long) {
        writableDatabase.delete("transfers", "id = ?", arrayOf(transferId.toString()))
    }

    // ---------------------------------------------------------------- bulk ops

    /** Deletes all user data, including custom categories (built-ins are re-seeded). */
    fun clearAllUserData() = inTransaction {
        delete("transactions", null, null)
        delete("budgets", null, null)
        delete("debts", null, null)
        delete("categories", "system_key IS NULL", null)
        delete("transfers", null, null)
        delete("accounts", null, null)
        delete("goals", null, null)
        delete("goal_moves", null, null)
        seedDefaultCategories(this)
        seedDebtCategories(this)
        seedHeldCategories(this)
        Unit
    }

    /**
     * Replaces the whole database with a backup snapshot, atomically. IDs are preserved so
     * category/template references in the snapshot stay valid.
     */
    fun replaceAll(
        categories: List<Category>,
        transactions: List<Transaction>,
        budgets: List<Budget>,
        debts: List<Debt>,
        accounts: List<Account>? = null,
        goals: List<Goal>? = null,
        transfers: List<Transfer>? = null,
        goalMoves: List<GoalMove>? = null
    ) = inTransaction {
        delete("transactions", null, null)
        delete("budgets", null, null)
        delete("debts", null, null)
        delete("categories", null, null)
        categories.forEach { cat ->
            insertOrThrow("categories", null, categoryValues(cat).apply { put("id", cat.id) })
        }
        transactions.forEach { tx ->
            insertOrThrow("transactions", null, transactionValues(tx, includeCreated = true).apply { put("id", tx.id) })
        }
        budgets.forEach { b ->
            insertOrThrow("budgets", null, ContentValues().apply {
                put("id", b.id)
                if (b.categoryId != null) put("category_id", b.categoryId) else putNull("category_id")
                put("limit_amount", b.limitAmount)
                put("period", b.period.name)
                put("cycle_anchor", b.cycleAnchor.name)
                if (b.cycleDay != null) put("cycle_day", b.cycleDay) else putNull("cycle_day")
                if (b.customStartEpochDay != null) put("custom_start", b.customStartEpochDay) else putNull("custom_start")
                put("source", b.sourceKey)
            })
        }
        debts.forEach { d -> insertOrThrow("debts", null, debtValues(d).apply { put("id", d.id) }) }
        // Accounts and transfers go together: the backup's starting balances are what its transfers move from.
        // A backup from before accounts existed (none in it) leaves the current ones as they are; goals likewise.
        if (accounts != null) {
            delete("transfers", null, null)
            delete("accounts", null, null)
            accounts.forEach { a -> insertOrThrow("accounts", null, accountValues(a).apply { put("id", a.id) }) }
            transfers.orEmpty().forEach { t -> insertOrThrow("transfers", null, transferValues(t).apply { put("id", t.id) }) }
        }
        if (goals != null) {
            delete("goals", null, null)
            delete("goal_moves", null, null)
            goals.forEach { g -> insertOrThrow("goals", null, goalValues(g).apply { put("id", g.id) }) }
            goalMoves.orEmpty().forEach { m -> insertOrThrow("goal_moves", null, goalMoveValues(m).apply { put("id", m.id) }) }
        }
        seedDebtCategories(this)
        seedHeldCategories(this)
        keepAccountIdsUnique(this)
        Unit
    }

    private fun Cursor.getStringOrNull(index: Int): String? = if (isNull(index)) null else getString(index)

    companion object {
        private const val DB_NAME = "dime_tracker.db"
        private const val DB_VERSION = 17
        private const val MANAGED_EMOJI = "🗂️"

        @Volatile
        private var instance: DimeDatabase? = null

        fun get(context: Context): DimeDatabase =
            instance ?: synchronized(this) {
                instance ?: DimeDatabase(context.applicationContext).also { instance = it }
            }

        fun defaultCategories(): List<Category> = listOf(
            Category(name = "Food", emoji = "🍔", colorHex = 0xFFFE724EL, type = TransactionType.EXPENSE, isDefault = true),
            Category(name = "Transport", emoji = "🚌", colorHex = 0xFF279AF4L, type = TransactionType.EXPENSE, isDefault = true),
            Category(name = "Groceries", emoji = "🛒", colorHex = 0xFF3BB19FL, type = TransactionType.EXPENSE, isDefault = true),
            Category(name = "Coffee", emoji = "☕", colorHex = 0xFFFDBC3BL, type = TransactionType.EXPENSE, isDefault = true),
            Category(name = "Shopping", emoji = "🛍️", colorHex = 0xFFFF78A3L, type = TransactionType.EXPENSE, isDefault = true),
            Category(name = "Bills", emoji = "⚡", colorHex = 0xFFFE6663L, type = TransactionType.EXPENSE, isDefault = true),
            Category(name = "Entertainment", emoji = "🎬", colorHex = 0xFFD364FEL, type = TransactionType.EXPENSE, isDefault = true),
            Category(name = "Subscriptions", emoji = "📱", colorHex = 0xFF6A7CF9L, type = TransactionType.EXPENSE, isDefault = true),
            Category(name = "Health", emoji = "💊", colorHex = 0xFF6BB2AAL, type = TransactionType.EXPENSE, isDefault = true),
            Category(name = "Home", emoji = "🏠", colorHex = 0xFF158AB1L, type = TransactionType.EXPENSE, isDefault = true),

            Category(name = "Paycheck", emoji = "💼", colorHex = 0xFF3BB19FL, type = TransactionType.INCOME, isDefault = true),
            Category(name = "Freelance", emoji = "💻", colorHex = 0xFF279AF4L, type = TransactionType.INCOME, isDefault = true),
            Category(name = "Allowance", emoji = "🎁", colorHex = 0xFFFDBC3BL, type = TransactionType.INCOME, isDefault = true),
            Category(name = "Investments", emoji = "📈", colorHex = 0xFF6A7CF9L, type = TransactionType.INCOME, isDefault = true)
        )
    }
}
