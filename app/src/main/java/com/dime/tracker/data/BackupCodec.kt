package com.dime.tracker.data

import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetCycleAnchor
import com.dime.tracker.model.BudgetPeriod
import com.dime.tracker.model.Category
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DebtPart
import com.dime.tracker.model.DebtRepeat
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import org.json.JSONArray
import org.json.JSONObject

/**
 * Full-fidelity JSON backup. Contains every table plus display settings.
 * Security settings (PIN, biometric) are intentionally NOT included.
 *
 * Format 2 adds transfers between accounts. Older versions of the app refuse it rather than restore balances
 * without the transfers that lead to them; format 1 backups still restore here.
 *
 * Format 3 marks accounts that hold someone else's money or are left out of the totals. Older versions refuse it
 * rather than count money kept for someone else as the user's own money.
 *
 * Format 4 has debts that repeat, or budgets and entries that go by two days a month, which older versions would lose or
 * restore as monthly. A backup without any of them is still written as format 3.
 */
object BackupCodec {
    private const val FORMAT = "barya-backup"
    private const val VERSION = 4

    /** [accounts], [goals] and [transfers] are null when a backup has none of them (made before they existed). */
    data class Snapshot(
        val categories: List<Category>,
        val transactions: List<Transaction>,
        val budgets: List<Budget>,
        val debts: List<Debt>,
        val settings: AppSettings?,
        val accounts: List<Account>? = null,
        val goals: List<Goal>? = null,
        val transfers: List<Transfer>? = null,
        val goalMoves: List<GoalMove>? = null
    )

    private fun versionFor(snapshot: Snapshot): Int = if (
        snapshot.debts.any { it.repeat != null } || snapshot.budgets.any { it.period == BudgetPeriod.TWICE_MONTHLY } ||
        snapshot.transactions.any { it.repeatCycle == RepeatCycle.TWICE_MONTHLY }
    ) VERSION else 3

    fun encode(snapshot: Snapshot, exportedAtMillis: Long = System.currentTimeMillis()): String {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", versionFor(snapshot))
            .put("exportedAt", exportedAtMillis)
            .put("categories", JSONArray().apply {
                snapshot.categories.forEach { c ->
                    put(JSONObject()
                        .put("id", c.id).put("name", c.name).put("emoji", c.emoji)
                        .put("colorHex", c.colorHex).put("type", c.type.name)
                        .put("isDefault", c.isDefault).putOpt("systemKey", c.systemKey))
                }
            })
            .put("transactions", JSONArray().apply {
                snapshot.transactions.forEach { t ->
                    put(JSONObject()
                        .put("id", t.id).put("amount", t.amount).put("note", t.note)
                        .put("categoryId", t.categoryId).put("type", t.type.name)
                        .put("date", t.dateEpochDay).put("createdAt", t.createdAtMillis)
                        .put("repeat", t.repeatCycle.name)
                        .putOpt("templateId", t.templateId).putOpt("accountId", t.accountId)
                        .putOpt("lastGenerated", t.lastGeneratedEpochDay)
                        .putOpt("debtId", t.debtId).putOpt("debtPart", t.debtPart?.name).putOpt("debtPair", t.debtPair)
                        .putOpt("repeatFrom", t.repeatFromEpochDay))
                }
            })
            .put("budgets", JSONArray().apply {
                snapshot.budgets.forEach { b ->
                    put(JSONObject()
                        .put("id", b.id).putOpt("categoryId", b.categoryId)
                        .put("limit", b.limitAmount).put("period", b.period.name)
                        .put("anchor", b.cycleAnchor.name).putOpt("cycleDay", b.cycleDay)
                        .putOpt("customStart", b.customStartEpochDay).put("source", b.sourceKey))
                }
            })
            .put("debts", JSONArray().apply {
                snapshot.debts.forEach { d ->
                    put(JSONObject()
                        .put("id", d.id).put("person", d.personName).put("note", d.note)
                        .put("emoji", d.emoji).put("colorHex", d.colorHex)
                        .put("total", d.totalAmount).put("paid", d.paidAmount)
                        .put("direction", d.direction.name).put("created", d.createdEpochDay)
                        .putOpt("due", d.dueEpochDay).put("settled", d.isSettled)
                        .putOpt("paidBeforeSettle", d.paidBeforeSettle).putOpt("managedAccount", d.managedAccountId)
                        .putOpt("inSeries", true.takeIf { d.inSeries })
                        .putOpt("repeat", d.repeat?.let { r ->
                            JSONObject()
                                .put("cycle", r.cycle.name).put("amount", r.amount).put("from", r.fromEpochDay)
                                .putOpt("dueFrom", r.dueFromEpochDay).put("count", r.count).putOpt("left", r.left)
                        }))
                }
            })
        snapshot.accounts?.let { list ->
            root.put("accounts", JSONArray().apply { list.forEach { put(AccountsAndGoalsJson.toJson(it)) } })
        }
        snapshot.goals?.let { list ->
            root.put("goals", JSONArray().apply { list.forEach { put(AccountsAndGoalsJson.toJson(it)) } })
        }
        snapshot.transfers?.let { list ->
            root.put("transfers", JSONArray().apply {
                list.forEach { t ->
                    put(JSONObject()
                        .put("id", t.id).put("from", t.fromAccountId).put("to", t.toAccountId)
                        .put("amount", t.amount).put("date", t.dateEpochDay).put("createdAt", t.createdAtMillis)
                        .putOpt("debtId", t.debtId))
                }
            })
        }
        snapshot.goalMoves?.let { list ->
            root.put("goalMoves", JSONArray().apply {
                list.forEach { m ->
                    put(JSONObject()
                        .put("id", m.id).put("goal", m.goalId).putOpt("account", m.accountId)
                        .put("amount", m.amount).put("date", m.dateEpochDay).put("createdAt", m.createdAtMillis))
                }
            })
        }
        snapshot.settings?.let { s ->
            root.put("settings", JSONObject()
                .put("currencyCode", s.currencyCode)
                .put("startWeekOnMonday", s.startWeekOnMonday)
                .put("incomeTracking", s.incomeTracking)
                .put("incomeAddsToBudget", s.incomeAddsToBudget))
        }
        return root.toString(2)
    }

    /** @throws IllegalArgumentException when the text is not a Barya backup. */
    fun decode(text: String): Snapshot {
        val root = runCatching { JSONObject(text) }.getOrElse {
            throw IllegalArgumentException("Not a valid backup file")
        }
        require(root.optString("format") == FORMAT) { "Not a Barya backup file" }
        require(root.optInt("version") in 1..VERSION) { "Backup was made by a newer Barya version" }

        fun JSONObject.optLongOrNull(key: String): Long? = if (has(key) && !isNull(key)) getLong(key) else null
        fun JSONObject.optIntOrNull(key: String): Int? = if (has(key) && !isNull(key)) getInt(key) else null
        fun JSONObject.optDoubleOrNull(key: String): Double? = if (has(key) && !isNull(key)) getDouble(key) else null
        fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

        return try {
            val categories = root.optJSONArray("categories")?.objects().orEmpty().map { o ->
                Category(
                    id = o.getLong("id"), name = o.getString("name"), emoji = o.getString("emoji"),
                    colorHex = o.getLong("colorHex"), type = TransactionType.valueOf(o.getString("type")),
                    isDefault = o.optBoolean("isDefault"),
                    systemKey = if (o.has("systemKey") && !o.isNull("systemKey")) o.getString("systemKey") else null
                )
            }
            require(categories.isNotEmpty()) { "Backup contains no categories" }
            val transactions = root.optJSONArray("transactions")?.objects().orEmpty().map { o ->
                val amount = o.getDouble("amount")
                require(amount.isFinite() && amount > 0.0) { "Invalid transaction amount in backup" }
                Transaction(
                    id = o.getLong("id"), amount = amount, note = o.optString("note"),
                    categoryId = o.getLong("categoryId"), type = TransactionType.valueOf(o.getString("type")),
                    dateEpochDay = o.getLong("date"), createdAtMillis = o.optLong("createdAt"),
                    repeatCycle = runCatching { RepeatCycle.valueOf(o.optString("repeat")) }.getOrDefault(RepeatCycle.NONE),
                    templateId = o.optLongOrNull("templateId"),
                    lastGeneratedEpochDay = o.optLongOrNull("lastGenerated"),
                    accountId = o.optLongOrNull("accountId"),
                    debtId = o.optLongOrNull("debtId"),
                    debtPart = runCatching { DebtPart.valueOf(o.optString("debtPart")) }.getOrNull(),
                    debtPair = o.optLongOrNull("debtPair"),
                    repeatFromEpochDay = o.optLongOrNull("repeatFrom")
                )
            }
            val budgets = root.optJSONArray("budgets")?.objects().orEmpty().map { o ->
                val limit = o.getDouble("limit")
                require(limit.isFinite() && limit > 0.0) { "Invalid budget limit in backup" }
                Budget(
                    id = o.getLong("id"), categoryId = o.optLongOrNull("categoryId"),
                    limitAmount = limit,
                    period = runCatching { BudgetPeriod.valueOf(o.optString("period")) }.getOrDefault(BudgetPeriod.MONTHLY),
                    cycleAnchor = runCatching { BudgetCycleAnchor.valueOf(o.optString("anchor")) }.getOrDefault(BudgetCycleAnchor.STARTS_ON),
                    cycleDay = o.optIntOrNull("cycleDay"),
                    customStartEpochDay = o.optLongOrNull("customStart"),
                    source = Budget.sourceOf(o.optString("source")),
                    sourceAccountId = Budget.sourceAccountOf(o.optString("source"))
                )
            }
            val debts = root.optJSONArray("debts")?.objects().orEmpty().map { o ->
                val total = o.getDouble("total")
                val paid = o.optDouble("paid", 0.0)
                require(total.isFinite() && total > 0.0 && paid.isFinite() && paid >= 0.0) { "Invalid debt amount in backup" }
                Debt(
                    id = o.getLong("id"), personName = o.getString("person"), note = o.optString("note"),
                    emoji = o.optString("emoji", "🤝"), colorHex = o.optLong("colorHex", 0xFF279AF4L),
                    totalAmount = total, paidAmount = paid,
                    direction = runCatching { DebtDirection.valueOf(o.optString("direction")) }.getOrDefault(DebtDirection.OWED_TO_ME),
                    createdEpochDay = o.getLong("created"), dueEpochDay = o.optLongOrNull("due"),
                    isSettled = o.optBoolean("settled"),
                    paidBeforeSettle = o.optDoubleOrNull("paidBeforeSettle")?.takeIf { it.isFinite() && it >= 0.0 },
                    managedAccountId = o.optLongOrNull("managedAccount"),
                    inSeries = o.optBoolean("inSeries"),
                    repeat = o.optJSONObject("repeat")?.let { r ->
                        val cycle = runCatching { RepeatCycle.valueOf(r.optString("cycle")) }.getOrDefault(RepeatCycle.NONE)
                        val amount = r.optDouble("amount")
                        if (cycle == RepeatCycle.NONE || !amount.isFinite() || amount <= 0.0 || !r.has("from") || r.isNull("from")) null
                        else DebtRepeat(
                            cycle, amount, r.getLong("from"), r.optLongOrNull("dueFrom"),
                            r.optInt("count").coerceAtLeast(0), r.optIntOrNull("left")?.takeIf { it > 0 }
                        )
                    }
                )
            }
            // Accounts and goals are in backups since 4.0; an item that can't be read is skipped, as it always was.
            val accounts = root.optJSONArray("accounts")?.let { AccountsAndGoalsJson.objects(it).mapNotNull(AccountsAndGoalsJson::account) }
            val goals = root.optJSONArray("goals")?.let { AccountsAndGoalsJson.objects(it).mapNotNull(AccountsAndGoalsJson::goal) }
            val transfers = root.optJSONArray("transfers")?.objects()?.map { o ->
                val amount = o.getDouble("amount")
                require(amount.isFinite() && amount > 0.0) { "Invalid transfer amount in backup" }
                Transfer(
                    id = o.getLong("id"), fromAccountId = o.getLong("from"), toAccountId = o.getLong("to"),
                    amount = amount, dateEpochDay = o.getLong("date"), createdAtMillis = o.optLong("createdAt"),
                    debtId = o.optLongOrNull("debtId")
                )
            }
            val goalMoves = root.optJSONArray("goalMoves")?.objects()?.map { o ->
                val amount = o.getDouble("amount")
                require(amount.isFinite()) { "Invalid goal amount in backup" }
                GoalMove(
                    id = o.getLong("id"), goalId = o.getLong("goal"), accountId = o.optLongOrNull("account"),
                    amount = amount, dateEpochDay = o.getLong("date"), createdAtMillis = o.optLong("createdAt")
                )
            }
            val settings = root.optJSONObject("settings")?.let { s ->
                AppSettings(
                    currencyCode = s.optString("currencyCode", "PHP"),
                    startWeekOnMonday = s.optBoolean("startWeekOnMonday", false),
                    incomeTracking = s.optBoolean("incomeTracking", true),
                    incomeAddsToBudget = s.optBoolean("incomeAddsToBudget", false)
                )
            }
            Snapshot(categories, transactions, budgets, debts, settings, accounts, goals, transfers, goalMoves)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (_: Exception) {
            throw IllegalArgumentException("Backup file is corrupted or incomplete")
        }
    }
}
