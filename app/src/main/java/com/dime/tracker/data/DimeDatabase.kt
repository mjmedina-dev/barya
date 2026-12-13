package com.dime.tracker.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetCycleAnchor
import com.dime.tracker.model.BudgetPeriod
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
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
                last_generated_epoch_day INTEGER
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
                cycle_day INTEGER
            )
            """.trimIndent()
        )

        createDebtsTable(db)
        seedDefaultCategories(db)
        seedDebtCategories(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createDebtsTable(db)
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE budgets ADD COLUMN cycle_anchor TEXT NOT NULL DEFAULT 'STARTS_ON'")
            db.execSQL("ALTER TABLE budgets ADD COLUMN cycle_day INTEGER")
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

    fun deleteCategory(categoryId: Long) = inTransaction {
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
                   repeat_cycle, template_id, last_generated_epoch_day
            FROM transactions
            ORDER BY date_epoch_day DESC, created_at_millis DESC, id DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) list.add(cursor.toTransaction())
        }
        return list
    }

    fun getTransaction(id: Long): Transaction? =
        readableDatabase.rawQuery(
            """
            SELECT id, amount, note, category_id, type, date_epoch_day, created_at_millis,
                   repeat_cycle, template_id, last_generated_epoch_day
            FROM transactions WHERE id = ?
            """.trimIndent(),
            arrayOf(id.toString())
        ).use { if (it.moveToFirst()) it.toTransaction() else null }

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
        lastGeneratedEpochDay = if (isNull(9)) null else getLong(9)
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
    }

    fun insertTransaction(tx: Transaction): Long =
        writableDatabase.insert("transactions", null, transactionValues(tx, includeCreated = true))

    fun insertTransactions(list: List<Transaction>) = inTransaction {
        list.forEach { insert("transactions", null, transactionValues(it, includeCreated = true)) }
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
     * Inserts every recurring instance due up to [today] and advances each root's
     * `last_generated_epoch_day`, atomically. Safe to call from any process component
     * (app, widget, reminder) — the shared transaction prevents duplicate inserts.
     * Returns the number of rows inserted.
     */
    @Synchronized
    fun materializeDueRecurring(today: LocalDate = LocalDate.now()): Int {
        val todayEpoch = today.toEpochDay()
        val hasPending = readableDatabase.rawQuery(
            "SELECT 1 FROM transactions WHERE repeat_cycle != 'NONE' AND template_id IS NULL " +
                "AND date_epoch_day <= ? AND (last_generated_epoch_day IS NULL OR last_generated_epoch_day < ?) LIMIT 1",
            arrayOf(todayEpoch.toString(), todayEpoch.toString())
        ).use { it.moveToFirst() }
        if (!hasPending) return 0

        return inTransaction {
            val all = getAllTransactions()
            val due = DimeAnalytics.findDueRecurringInstances(all, today)
            due.forEach { insert("transactions", null, transactionValues(it, includeCreated = true)) }
            val cv = ContentValues().apply { put("last_generated_epoch_day", todayEpoch) }
            update(
                "transactions", cv,
                "repeat_cycle != 'NONE' AND template_id IS NULL AND date_epoch_day <= ? " +
                    "AND (last_generated_epoch_day IS NULL OR last_generated_epoch_day < ?)",
                arrayOf(todayEpoch.toString(), todayEpoch.toString())
            )
            due.size
        }
    }

    // ------------------------------------------------------------------- budgets

    fun getAllBudgets(): List<Budget> {
        val list = mutableListOf<Budget>()
        readableDatabase.rawQuery(
            """
            SELECT id, category_id, limit_amount, period, cycle_anchor, cycle_day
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
                        cycleDay = if (cursor.isNull(5)) null else cursor.getInt(5)
                    )
                )
            }
        }
        return list
    }

    fun upsertBudget(budget: Budget) = inTransaction {
        val existingId: Long? = if (budget.categoryId == null) {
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
        }

        if (existingId != null) {
            update("budgets", cv, "id = ?", arrayOf(existingId.toString()))
        } else {
            insert("budgets", null, cv)
        }

        // Keep category budgets aligned when the overall budget's cycle changes
        if (budget.categoryId == null) {
            val cascade = ContentValues().apply {
                put("period", budget.period.name)
                put("cycle_anchor", budget.cycleAnchor.name)
                if (budget.cycleDay != null) put("cycle_day", budget.cycleDay) else putNull("cycle_day")
            }
            update("budgets", cascade, "category_id IS NOT NULL", null)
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
                   direction, created_epoch_day, due_epoch_day, is_settled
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
                        isSettled = cursor.getInt(10) == 1
                    )
                )
            }
        }
        return list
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
    }

    fun insertDebt(debt: Debt): Long = writableDatabase.insert("debts", null, debtValues(debt))

    fun updateDebt(debt: Debt) {
        writableDatabase.update("debts", debtValues(debt), "id = ?", arrayOf(debt.id.toString()))
    }

    fun deleteDebt(debtId: Long) {
        writableDatabase.delete("debts", "id = ?", arrayOf(debtId.toString()))
    }

    // ---------------------------------------------------------------- bulk ops

    /** Deletes all user data, including custom categories (built-ins are re-seeded). */
    fun clearAllUserData() = inTransaction {
        delete("transactions", null, null)
        delete("budgets", null, null)
        delete("debts", null, null)
        delete("categories", "is_default = 0", null)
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
        debts: List<Debt>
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
            })
        }
        debts.forEach { d -> insertOrThrow("debts", null, debtValues(d).apply { put("id", d.id) }) }
        seedDebtCategories(this)
        Unit
    }

    private fun Cursor.getStringOrNull(index: Int): String? = if (isNull(index)) null else getString(index)

    companion object {
        private const val DB_NAME = "dime_tracker.db"
        private const val DB_VERSION = 4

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
