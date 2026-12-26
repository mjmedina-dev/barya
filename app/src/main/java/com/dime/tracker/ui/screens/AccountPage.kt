package com.dime.tracker.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.R
import com.dime.tracker.data.Account
import com.dime.tracker.data.Goal
import com.dime.tracker.data.GoalMove
import com.dime.tracker.data.Transfer
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Category
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.DimeColorPalette
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.ui.components.DimeDualAmountText
import com.dime.tracker.ui.dime.AmountField
import com.dime.tracker.ui.dime.CategoryIcon
import com.dime.tracker.ui.dime.DayHeader
import com.dime.tracker.ui.dime.DimeAlertDialog
import com.dime.tracker.ui.dime.DimeSheet
import com.dime.tracker.ui.dime.DimeTextButton
import com.dime.tracker.ui.dime.FormNote
import com.dime.tracker.ui.dime.FormSpacing
import com.dime.tracker.ui.dime.GlassIconButton
import com.dime.tracker.ui.dime.SwitchRow
import com.dime.tracker.ui.dime.TransactionRow
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.theme.BaryaTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val COMING_DAY = DateTimeFormatter.ofPattern("d MMM", Locale.US)

/** An entry's amount as its account sees it. */
private val Transaction.flow: Double get() = if (type == TransactionType.INCOME) amount else -amount

/** Something that moved an account's money. [amount] is seen from the account: in is positive, out is negative. */
internal sealed class AccountEvent(val epochDay: Long, val atMillis: Long, val amount: Double) {
    abstract val key: String

    class Entry(val tx: Transaction) : AccountEvent(tx.dateEpochDay, tx.createdAtMillis, tx.flow) {
        override val key get() = "tx_${tx.id}"
    }

    class Moved(val transfer: Transfer, val into: Boolean) :
        AccountEvent(transfer.dateEpochDay, transfer.createdAtMillis, if (into) transfer.amount else -transfer.amount) {
        override val key get() = "${if (into) "in" else "out"}_${transfer.id}"
    }

    /** What goes into a goal leaves the account. */
    class Saved(val move: GoalMove) : AccountEvent(move.dateEpochDay, move.createdAtMillis, -move.amount) {
        override val key get() = "goal_${move.id}"
    }
}

/** A day of an account's history, and what came in on it less what went out. */
internal class AccountDay(val epochDay: Long, val events: List<AccountEvent>) {
    val net: Double = DimeAnalytics.roundToCents(events.sumOf { it.amount })
}

/** Everything that has moved an account's money up to [today], by day, newest first. */
internal fun accountHistory(
    accountId: Long, transactions: List<Transaction>, transfers: List<Transfer>, goalMoves: List<GoalMove>, today: LocalDate,
): List<AccountDay> {
    val last = today.toEpochDay()
    return buildList {
        transactions.forEach { if (it.accountId == accountId) add(AccountEvent.Entry(it)) }
        transfers.forEach {
            if (it.fromAccountId == accountId) add(AccountEvent.Moved(it, into = false))
            if (it.toAccountId == accountId) add(AccountEvent.Moved(it, into = true))
        }
        goalMoves.forEach { if (it.accountId == accountId) add(AccountEvent.Saved(it)) }
    }
        .filter { it.epochDay <= last }
        .sortedWith(compareByDescending<AccountEvent> { it.epochDay }.thenByDescending { it.atMillis })
        .groupBy { it.epochDay }
        .map { (day, events) -> AccountDay(day, events) }
}

/**
 * One account: its balance, matching that with the real one, and everything that moved its money. A day shows what it
 * came to, not the balance after it: deleting a goal erases its moves but not what they did to the account, so a
 * balance counted back from today could be wrong.
 */
@Composable
internal fun AccountPage(
    account: Account,
    accounts: List<Account>,
    transactions: List<Transaction>,
    transfers: List<Transfer>,
    goals: List<Goal>,
    goalMoves: List<GoalMove>,
    categoriesById: Map<Long, Category>,
    settings: AppSettings,
    today: LocalDate,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onMoveMoney: () -> Unit,
    onEditTransaction: (Transaction) -> Unit,
    onOpenTransfer: (Transfer) -> Unit,
    /** The real balance, and whether to log the difference as an entry. */
    onMatchBalance: (Double, Boolean) -> Unit,
) {
    val colors = BaryaTheme.colors
    var matching by remember { mutableStateOf(false) }
    val days = remember(account.id, transactions, transfers, goalMoves, today) {
        accountHistory(account.id, transactions, transfers, goalMoves, today)
    }
    // Not in the balance yet, so they stay apart, as in the Log.
    val coming = remember(account.id, transactions, today, settings.showUpcomingLogs) {
        if (settings.showUpcomingLogs) DimeAnalytics.buildUpcomingPreviewList(transactions, today).filter { it.accountId == account.id } else emptyList()
    }
    val goalsById = remember(goals) { goals.associateBy { it.id } }
    val accountNames = remember(accounts) { accounts.associate { it.id to it.name } }
    fun signed(v: Double) = DimeAnalytics.formatCurrency(v, settings.currency, signed = true)
    val comingTotal = remember(coming, settings.currency) { signed(coming.sumOf { it.flow }) }

    DimeSheet(onDismiss) { dismiss ->
        Column(Modifier.padding(top = 20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
            ) {
                GlassIconButton(R.drawable.ic_sf_xmark, "Close", dismiss)
                Text(
                    "${account.type.emoji} ${account.name}",
                    style = appFont(20, FontWeight.SemiBold).copy(textAlign = TextAlign.Center),
                    color = colors.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                GlassIconButton(R.drawable.ic_sf_pencil, "Edit Account", onEdit, iconSize = 18.dp)
            }
            // Rows and day headers add 10 of their own at the sides, as in the Log.
            LazyColumn(contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 16.dp, bottom = 16.dp)) {
                item(key = "balance", contentType = "balance") {
                    Column(Modifier.padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val overdrawn = DimeAnalytics.roundToCents(account.balance) < 0.0
                            Text("Balance", style = appFont(15, FontWeight.SemiBold), color = colors.subtitleText)
                            DimeDualAmountText(
                                DimeAnalytics.splitCurrency(account.balance, settings.currency), appFont(34, FontWeight.SemiBold),
                                symbolColor = if (overdrawn) colors.alertRed else colors.subtitleText,
                                digitColor = if (overdrawn) colors.alertRed else colors.primaryText
                            )
                            Text(account.details(), style = appFont(15), color = colors.subtitleText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PageAction("Match Balance") { matching = true }
                            if (accounts.size > 1) PageAction("Move Money", onMoveMoney)
                        }
                    }
                }
                if (coming.isNotEmpty()) {
                    dayHeading("coming", "UPCOMING", comingTotal)
                    items(coming, key = { "coming_${it.templateId ?: it.id}_${it.dateEpochDay}" }, contentType = { "row" }) { tx ->
                        // A repeating entry's next date isn't an entry yet: the one it repeats from is opened.
                        EntryRow(tx, categoriesById, ::signed, coming = true) { onEditTransaction(transactions.firstOrNull { it.id == tx.id } ?: tx) }
                    }
                }
                days.forEach { day ->
                    item(key = "day_${day.epochDay}", contentType = "day") {
                        val title = remember(day.epochDay, today) { dayLabel(day.epochDay, today).uppercase(Locale.US) }
                        val total = remember(day.net, settings.currency) { signed(day.net) }
                        DayHeader(title, total, Modifier.padding(start = 10.dp, end = 10.dp, top = 20.dp).semantics(mergeDescendants = true) { heading() })
                    }
                    items(day.events, key = { it.key }, contentType = { "row" }) { event ->
                        when (event) {
                            is AccountEvent.Entry -> EntryRow(event.tx, categoriesById, ::signed) { onEditTransaction(event.tx) }
                            is AccountEvent.Moved -> {
                                val otherId = if (event.into) event.transfer.fromAccountId else event.transfer.toAccountId
                                val otherName = accountNames[otherId] ?: "Deleted account"
                                TransactionRow(
                                    title = if (event.into) "From $otherName" else "To $otherName",
                                    subtitle = "Transfer",
                                    amount = signed(event.amount),
                                    amountColor = colors.subtitleText,
                                    icon = { CategoryIcon(category = null, income = false, transfer = true) },
                                    onClick = { onOpenTransfer(event.transfer) }
                                )
                            }
                            is AccountEvent.Saved -> GoalRow(event, goalsById[event.move.goalId], signed(event.amount))
                        }
                    }
                }
                if (days.isEmpty() && coming.isEmpty()) item(key = "empty", contentType = "empty") {
                    Text(
                        "No activity yet",
                        style = appFont(17, FontWeight.Medium).copy(textAlign = TextAlign.Center),
                        color = colors.subtitleText,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp)
                    )
                }
            }
        }
    }

    if (matching) MatchBalanceDialog(account, categoriesById, settings, onDismiss = { matching = false }) { real, log ->
        onMatchBalance(real, log)
        matching = false
    }
}

/** One of the page's buttons, sharing the row; its label shrinks rather than being cut on a narrow phone. */
@Composable
private fun RowScope.PageAction(label: String, onClick: () -> Unit) =
    DimeTextButton(onClick = onClick, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp)) {
        Text(label, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 17.sp))
    }

private fun LazyListScope.dayHeading(key: String, title: String, total: String) = item(key = key, contentType = "day") {
    DayHeader(title, total, Modifier.padding(start = 10.dp, end = 10.dp, top = 20.dp).semantics(mergeDescendants = true) { heading() })
}

/** An entry as the Log shows it, always with its sign. */
@Composable
private fun EntryRow(
    tx: Transaction, categoriesById: Map<Long, Category>, signed: (Double) -> String, coming: Boolean = false, onClick: () -> Unit,
) {
    val category = categoriesById[tx.categoryId]
    val name = category?.name ?: "Other"
    val repeats = tx.repeatCycle != RepeatCycle.NONE || tx.templateId != null
    TransactionRow(
        title = tx.note.ifBlank { name },
        subtitle = when {
            coming -> "$name · ${tx.localDate.format(COMING_DAY)}"
            tx.note.isBlank() && repeats -> if (tx.templateId != null) "Recurring" else tx.repeatCycle.shortLabel
            else -> name
        },
        amount = signed(tx.flow),
        amountColor = when {
            category?.systemKey == Category.SYSTEM_KEY_HELD -> BaryaTheme.colors.subtitleText
            tx.type == TransactionType.INCOME -> BaryaTheme.colors.incomeGreen
            else -> BaryaTheme.colors.primaryText
        },
        icon = { CategoryIcon(category?.emoji ?: "📌", Color(category?.colorHex ?: DimeColorPalette.categoryColors.first()), future = coming) },
        onClick = onClick,
        future = coming,
        repeating = repeats
    )
}

/** Money put into a goal from the account, or taken out of it. It's changed in Goals, so nothing opens from here. */
@Composable
private fun GoalRow(event: AccountEvent.Saved, goal: Goal?, amount: String) {
    val name = goal?.name ?: "Goal"
    val title = if (event.amount < 0) "To $name" else "From $name"
    // Covered, so it doesn't answer a touch, and read out as text instead of as a button.
    Box(Modifier.clearAndSetSemantics { contentDescription = "$title, Goal, $amount" }) {
        TransactionRow(
            title = title,
            subtitle = "Goal",
            amount = amount,
            amountColor = BaryaTheme.colors.subtitleText,
            icon = { CategoryIcon(goal?.emoji ?: "🎯", Color(goal?.colorHex ?: DimeColorPalette.categoryColors.first())) },
            onClick = {}
        )
        Box(Modifier.matchParentSize().pointerInput(Unit) {})
    }
}

/**
 * Brings an account in line with what's really in it. The difference is logged, so missing money leaves a record,
 * unless the user only wants the balance corrected.
 */
@Composable
private fun MatchBalanceDialog(
    account: Account, categoriesById: Map<Long, Category>, settings: AppSettings, onDismiss: () -> Unit, onSave: (Double, Boolean) -> Unit,
) {
    var typed by remember { mutableStateOf("") }
    var log by remember { mutableStateOf(true) }
    fun money(v: Double) = DimeAnalytics.formatCurrency(v, settings.currency)
    val real = DimeAnalytics.parseAmountInput(typed)?.let(DimeAnalytics::roundToCents)
    val difference = real?.let { DimeAnalytics.roundToCents(it - account.balance) } ?: 0.0
    val less = difference < 0.0

    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Match Balance") },
        text = {
            Column(verticalArrangement = FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                AmountField(
                    "Real Balance", typed, settings.currency.symbol, { typed = it }, allowNegative = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done)
                )
                FormNote(
                    when {
                        real == null -> "Barya shows ${money(account.balance)}."
                        difference == 0.0 -> "This matches what Barya shows."
                        else -> "${money(abs(difference))} ${if (less) "less" else "more"} than Barya shows." + when {
                            !log -> ""
                            account.isHeld -> {
                                // Found by its key: the user may have renamed it.
                                val type = if (less) TransactionType.EXPENSE else TransactionType.INCOME
                                val managed = categoriesById.values.firstOrNull { it.systemKey == Category.SYSTEM_KEY_HELD && it.type == type }
                                " It will be logged under ${managed?.name ?: "Managed Funds"}."
                            }
                            less -> " It will be logged as spending."
                            else -> " It will be logged as income."
                        }
                    }
                )
                SwitchRow("Log the Difference", log, { log = it })
                if (!log) FormNote("The balance changes with no record.")
            }
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            DimeTextButton(enabled = difference != 0.0, onClick = { if (real != null) onSave(real, log) }) { Text("Save") }
        }
    )
}
