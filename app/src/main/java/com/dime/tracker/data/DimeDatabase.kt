package com.dime.tracker.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetPeriod
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType

class DimeDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        // Enable Write-Ahead Logging for ultra-fast non-blocking SQLite writes on high-FPS devices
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
                is_default INTEGER NOT NULL DEFAULT 0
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
                template_id INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_tx_date ON transactions(date_epoch_day DESC)")

        db.execSQL(
            """
            CREATE TABLE budgets (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                category_id INTEGER,
                limit_amount REAL NOT NULL,
                period TEXT NOT NULL DEFAULT 'MONTHLY'
            )
            """.trimIndent()
        )

        createDebtsTable(db)
        seedDefaultCategories(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createDebtsTable(db)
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
        val defaults = listOf(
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

        defaults.forEach { cat ->
            val cv = ContentValues().apply {
                put("name", cat.name)
                put("emoji", cat.emoji)
                put("color_hex", cat.colorHex)
                put("type", cat.type.name)
                put("is_default", if (cat.isDefault) 1 else 0)
            }
            db.insert("categories", null, cv)
        }
    }

    fun getAllCategories(): List<Category> {
        val list = mutableListOf<Category>()
        readableDatabase.rawQuery(
            "SELECT id, name, emoji, color_hex, type, is_default FROM categories ORDER BY id ASC",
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
                        isDefault = cursor.getInt(5) == 1
                    )
                )
            }
        }
        return list
    }

    fun insertCategory(category: Category): Long {
        val cv = ContentValues().apply {
            put("name", category.name.trim())
            put("emoji", category.emoji)
            put("color_hex", category.colorHex)
            put("type", category.type.name)
            put("is_default", if (category.isDefault) 1 else 0)
        }
        return writableDatabase.insert("categories", null, cv)
    }

    fun deleteCategory(categoryId: Long) {
        writableDatabase.delete("categories", "id = ?", arrayOf(categoryId.toString()))
        writableDatabase.delete("budgets", "category_id = ?", arrayOf(categoryId.toString()))
    }

    fun getAllTransactions(): List<Transaction> {
        val list = mutableListOf<Transaction>()
        readableDatabase.rawQuery(
            """
            SELECT id, amount, note, category_id, type, date_epoch_day, created_at_millis, repeat_cycle, template_id
            FROM transactions
            ORDER BY date_epoch_day DESC, created_at_millis DESC, id DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Transaction(
                        id = cursor.getLong(0),
                        amount = cursor.getDouble(1),
                        note = cursor.getString(2),
                        categoryId = cursor.getLong(3),
                        type = runCatching { TransactionType.valueOf(cursor.getString(4)) }.getOrDefault(TransactionType.EXPENSE),
                        dateEpochDay = cursor.getLong(5),
                        createdAtMillis = cursor.getLong(6),
                        repeatCycle = runCatching { RepeatCycle.valueOf(cursor.getString(7)) }.getOrDefault(RepeatCycle.NONE),
                        templateId = if (cursor.isNull(8)) null else cursor.getLong(8)
                    )
                )
            }
        }
        return list
    }

    fun insertTransaction(tx: Transaction): Long {
        val cv = ContentValues().apply {
            put("amount", tx.amount)
            put("note", tx.note.trim())
            put("category_id", tx.categoryId)
            put("type", tx.type.name)
            put("date_epoch_day", tx.dateEpochDay)
            put("created_at_millis", tx.createdAtMillis)
            put("repeat_cycle", tx.repeatCycle.name)
            if (tx.templateId != null) put("template_id", tx.templateId) else putNull("template_id")
        }
        return writableDatabase.insert("transactions", null, cv)
    }

    fun updateTransaction(tx: Transaction) {
        val cv = ContentValues().apply {
            put("amount", tx.amount)
            put("note", tx.note.trim())
            put("category_id", tx.categoryId)
            put("type", tx.type.name)
            put("date_epoch_day", tx.dateEpochDay)
            put("repeat_cycle", tx.repeatCycle.name)
            if (tx.templateId != null) put("template_id", tx.templateId) else putNull("template_id")
        }
        writableDatabase.update("transactions", cv, "id = ?", arrayOf(tx.id.toString()))
    }

    fun deleteTransaction(txId: Long) {
        writableDatabase.delete("transactions", "id = ?", arrayOf(txId.toString()))
    }

    fun getAllBudgets(): List<Budget> {
        val list = mutableListOf<Budget>()
        readableDatabase.rawQuery(
            "SELECT id, category_id, limit_amount, period FROM budgets ORDER BY CASE WHEN category_id IS NULL THEN 0 ELSE 1 END, id ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Budget(
                        id = cursor.getLong(0),
                        categoryId = if (cursor.isNull(1)) null else cursor.getLong(1),
                        limitAmount = cursor.getDouble(2),
                        period = runCatching { BudgetPeriod.valueOf(cursor.getString(3)) }.getOrDefault(BudgetPeriod.MONTHLY)
                    )
                )
            }
        }
        return list
    }

    fun upsertBudget(budget: Budget) {
        val db = writableDatabase
        val existingId: Long? = if (budget.categoryId == null) {
            db.rawQuery("SELECT id FROM budgets WHERE category_id IS NULL LIMIT 1", null).use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        } else {
            db.rawQuery(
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
        }

        if (existingId != null) {
            db.update("budgets", cv, "id = ?", arrayOf(existingId.toString()))
        } else {
            db.insert("budgets", null, cv)
        }
    }

    fun deleteBudget(budgetId: Long) {
        writableDatabase.delete("budgets", "id = ?", arrayOf(budgetId.toString()))
    }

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

    fun insertDebt(debt: Debt): Long {
        val cv = ContentValues().apply {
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
        return writableDatabase.insert("debts", null, cv)
    }

    fun updateDebt(debt: Debt) {
        val cv = ContentValues().apply {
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
        writableDatabase.update("debts", cv, "id = ?", arrayOf(debt.id.toString()))
    }

    fun deleteDebt(debtId: Long) {
        writableDatabase.delete("debts", "id = ?", arrayOf(debtId.toString()))
    }

    fun clearAllUserData() {
        val db = writableDatabase
        db.delete("transactions", null, null)
        db.delete("budgets", null, null)
        db.delete("debts", null, null)
    }

    companion object {
        private const val DB_NAME = "dime_tracker.db"
        private const val DB_VERSION = 2
    }
}
