package com.dime.tracker.data

import android.content.Context
import androidx.compose.runtime.Immutable
import com.dime.tracker.model.MoneySource
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** What kind of account it is: one of the built-in [source]s, or one the user made (null). */
@Immutable
data class AccountType(val label: String, val emoji: String, val source: MoneySource? = null) {
    /** How it's stored, in the database and in backups. */
    val key: String get() = source?.name ?: "$CUSTOM|$emoji|$label"

    companion object {
        private const val CUSTOM = "CUSTOM"
        val builtIn: List<AccountType> = MoneySource.entries.map { AccountType(it.label, it.emoji, it) }
        val CASH: AccountType = builtIn.first { it.source == MoneySource.CASH }

        fun fromKey(key: String?): AccountType {
            val parts = key.orEmpty().split("|", limit = 3)
            if (parts.size == 3 && parts[0] == CUSTOM && parts[2].isNotBlank()) return AccountType(parts[2], parts[1])
            return builtIn.firstOrNull { it.source?.name == key } ?: CASH
        }
    }
}

/** Somewhere money is kept: a wallet, a card, a bank account, an e-wallet. */
@Immutable
data class Account(
    val id: Long = 0L,
    val name: String,
    val type: AccountType = AccountType.CASH,
    /**
     * In the database, the balance the account started with. The view model's accounts carry the balance as it
     * stands now: that, plus income into the account, minus spending out of it, plus and minus transfers.
     */
    val balance: Double = 0.0,
    val colorHex: Long = 0xFF279AF4L,
    /** Last four digits of a card or account number, if the user wants them shown. */
    val lastDigits: String = "",
    /** Money the user keeps for someone else (a group fund, collections, a client's money): never the user's own. */
    val isHeld: Boolean = false,
    /** Counted in the accounts total and in budgets and insights; the eye on the account switches it. */
    val included: Boolean = true,
)

/** A savings goal: what it's for, how much it needs, and how much is put aside so far. */
@Immutable
data class Goal(
    val id: Long = 0L,
    val name: String,
    val emoji: String = "🎯",
    val colorHex: Long = 0xFF279AF4L,
    val targetAmount: Double,
    val savedAmount: Double = 0.0,
    val dueEpochDay: Long? = null,
    /** The account money last moved between and this goal; offered first when the goal is deleted. */
    val lastAccountId: Long? = null,
) {
    val progress: Float get() = if (targetAmount <= 0.0) 0f else (savedAmount / targetAmount).toFloat().coerceIn(0f, 1f)
    val remaining: Double get() = (targetAmount - savedAmount).coerceAtLeast(0.0)
    val isReached: Boolean get() = savedAmount >= targetAmount - 0.005
}

/** Money put into a goal (a positive [amount]) or taken out (negative), and the account it moved from or into, if any. */
@Immutable
data class GoalMove(
    val id: Long = 0L,
    val goalId: Long,
    val accountId: Long?,
    val amount: Double,
    val dateEpochDay: Long,
    val createdAtMillis: Long,
)

/**
 * Money moved from one of the user's accounts to another (cash into GCash, bank to cash). Neither spending nor
 * income, so it is kept apart from entries; each account's balance counts it, and deleting it moves the money back.
 */
@Immutable
data class Transfer(
    val id: Long = 0L,
    val fromAccountId: Long,
    val toAccountId: Long,
    val amount: Double,
    val dateEpochDay: Long = LocalDate.now().toEpochDay(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    /** The debt this money was borrowed under; null for any other transfer. */
    val debtId: Long? = null,
)

/**
 * Accounts and goals as JSON: the shape earlier versions kept in their own preferences files, and the shape
 * backups use, so backups from either version restore.
 */
internal object AccountsAndGoalsJson {
    fun account(o: JSONObject): Account? = runCatching {
        Account(
            id = o.getLong("id"),
            name = o.optString("name"),
            type = AccountType.fromKey(o.optString("type")),
            balance = o.optDouble("balance", 0.0).takeIf { it.isFinite() } ?: 0.0,
            colorHex = o.optLong("color", 0xFF279AF4L),
            lastDigits = o.optString("digits", ""),
            isHeld = o.optBoolean("held", false),
            included = o.optBoolean("included", true),
        )
    }.getOrNull()

    fun goal(o: JSONObject): Goal? = runCatching {
        Goal(
            id = o.getLong("id"),
            name = o.optString("name"),
            emoji = o.optString("emoji", "🎯"),
            colorHex = o.optLong("color", 0xFF279AF4L),
            targetAmount = o.optDouble("target", 0.0).takeIf { it.isFinite() } ?: 0.0,
            savedAmount = o.optDouble("saved", 0.0).takeIf { it.isFinite() } ?: 0.0,
            dueEpochDay = if (o.has("due") && !o.isNull("due")) o.getLong("due") else null,
            lastAccountId = if (o.has("lastAccount") && !o.isNull("lastAccount")) o.getLong("lastAccount") else null,
        )
    }.getOrNull()

    fun toJson(a: Account): JSONObject = JSONObject()
        .put("id", a.id).put("name", a.name).put("type", a.type.key)
        .put("balance", a.balance).put("color", a.colorHex).put("digits", a.lastDigits)
        .put("held", a.isHeld).put("included", a.included)

    fun toJson(g: Goal): JSONObject = JSONObject()
        .put("id", g.id).put("name", g.name).put("emoji", g.emoji).put("color", g.colorHex)
        .put("target", g.targetAmount).put("saved", g.savedAmount)
        .putOpt("due", g.dueEpochDay).putOpt("lastAccount", g.lastAccountId)

    fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { array.optJSONObject(it) }
}

/**
 * Where earlier versions kept accounts and goals: their own preferences files. The database reads them once,
 * when it moves them into its own tables. The files are left as they were (a copy, in case), and "Erase all data"
 * clears them.
 */
internal object LegacyAccountsAndGoals {
    private const val ACCOUNTS_FILE = "barya_accounts"
    private const val GOALS_FILE = "barya_goals"

    class Contents(val accounts: List<Account>, val goals: List<Goal>, val nextAccountId: Long)

    fun read(context: Context): Contents {
        val accountPrefs = context.getSharedPreferences(ACCOUNTS_FILE, Context.MODE_PRIVATE)
        val goalPrefs = context.getSharedPreferences(GOALS_FILE, Context.MODE_PRIVATE)
        return Contents(
            accounts = array(accountPrefs.getString("accounts", null)).mapNotNull(AccountsAndGoalsJson::account),
            goals = array(goalPrefs.getString("goals", null)).mapNotNull(AccountsAndGoalsJson::goal),
            nextAccountId = runCatching { accountPrefs.getLong("next_id", 1L) }.getOrDefault(1L),
        )
    }

    fun clear(context: Context) {
        context.getSharedPreferences(ACCOUNTS_FILE, Context.MODE_PRIVATE).edit().clear().apply()
        context.getSharedPreferences(GOALS_FILE, Context.MODE_PRIVATE).edit().clear().apply()
    }

    private fun array(json: String?): List<JSONObject> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { AccountsAndGoalsJson.objects(JSONArray(json)) }.getOrDefault(emptyList())
    }
}
