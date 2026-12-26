package com.dime.tracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.R
import com.dime.tracker.data.Account
import com.dime.tracker.data.AccountType
import com.dime.tracker.data.Goal
import com.dime.tracker.data.GoalMove
import com.dime.tracker.data.Transfer
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Category
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.MoneySource
import com.dime.tracker.model.Transaction
import com.dime.tracker.ui.components.DimeInsightsCard
import com.dime.tracker.ui.dime.DateRow
import com.dime.tracker.ui.dime.DimeAlertDialog
import com.dime.tracker.ui.dime.DimeCalendar
import com.dime.tracker.ui.dime.DimeDatePickerDialog
import com.dime.tracker.ui.dime.DimeSheet
import com.dime.tracker.ui.dime.DimeTextButton
import com.dime.tracker.ui.dime.DimeTextField
import com.dime.tracker.ui.dime.GlassIconButton
import com.dime.tracker.ui.dime.DropdownRow
import com.dime.tracker.ui.dime.PopoverIcon
import com.dime.tracker.ui.dime.GlassPopoverRow
import com.dime.tracker.ui.dime.LocalMoneyFormat
import com.dime.tracker.ui.dime.SheetHeader
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.theme.BaryaTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TRANSFER_DAY = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)
private val TRANSFER_YEAR_DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
/** Transfers listed before "Show all". */
private const val RECENT_TRANSFERS = 5

/** Accounts shown on Budgets' card before the rest are counted as "+N". */
private const val CARD_ACCOUNTS = 2

/**
 * Budgets' small accounts card: the total, a shortcut to move money, and the first accounts. Tapping it opens
 * [AccountsSheet] with everything else.
 */
@Composable
internal fun AccountsCard(
    accounts: List<Account>, settings: AppSettings, onOpen: () -> Unit, onNewAccount: () -> Unit, onMoveMoney: () -> Unit,
) {
    // The eye leaves an account out of the total; held money is shown apart from the user's own.
    val counted = remember(accounts) { accounts.filter { it.included } }
    val accountsTotal = remember(counted) { counted.sumOf { it.balance } }
    val heldTotal = remember(counted) { counted.filter { it.isHeld }.sumOf { it.balance } }
    val hiddenCount = accounts.size - counted.size
    val colors = BaryaTheme.colors
    fun money(v: Double) = DimeAnalytics.formatCurrency(v, settings.currency)
    if (accounts.isEmpty()) {
        DimeInsightsCard(onClick = onNewAccount, padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(44.dp).background(colors.primaryText.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) { Text("👛", style = appFont(20)) }
                Column(Modifier.weight(1f)) {
                    Text("Add an account", style = appFont(17, FontWeight.Medium), color = colors.primaryText, maxLines = 1)
                    Text("Cash, cards and e-wallets", style = appFont(15), color = colors.subtitleText, maxLines = 1)
                }
                Icon(painterResource(R.drawable.ic_sf_plus), null, tint = colors.subtitleText, modifier = Modifier.size(16.dp))
            }
        }
        return
    }
    DimeInsightsCard(onClick = onOpen, padding = PaddingValues(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Accounts", style = appFont(15, FontWeight.SemiBold), color = colors.subtitleText, maxLines = 1)
                    Icon(painterResource(R.drawable.ic_sf_chevron_right), null, tint = colors.subtitleText, modifier = Modifier.size(6.dp, 10.dp))
                }
                com.dime.tracker.ui.components.DimeDualAmountText(DimeAnalytics.splitCurrency(accountsTotal, settings.currency), appFont(28, FontWeight.SemiBold))
                val parts = buildList {
                    if (kotlin.math.abs(heldTotal) > 0.005) add("${money(heldTotal)} managed for others")
                    if (hiddenCount > 0) add(if (hiddenCount == 1) "1 account excluded" else "$hiddenCount accounts excluded")
                }
                if (parts.isNotEmpty()) Text(
                    parts.joinToString(" · "),
                    style = appFont(14, FontWeight.Medium),
                    color = colors.subtitleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (accounts.size > 1) GlassIconButton(R.drawable.ic_sf_arrow_left_arrow_right, "Move Money", onMoveMoney, iconSize = 18.dp)
            // With one account the total is its balance, so its name is enough.
            else accounts.first().let {
                Text(
                    "${it.type.emoji} ${it.name}",
                    style = appFont(15, FontWeight.Medium),
                    color = colors.subtitleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp).widthIn(max = 160.dp)
                )
            }
        }
        if (accounts.size > 1) Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 12.dp, end = 4.dp).height(IntrinsicSize.Min)
        ) {
            val chip = Modifier.background(colors.primaryText.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            accounts.take(CARD_ACCOUNTS).forEach { a ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f).fillMaxHeight().then(chip).padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(a.type.emoji, style = appFont(17))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = appFont(13, FontWeight.Medium), color = colors.subtitleText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            money(a.balance),
                            style = appFont(15, FontWeight.SemiBold),
                            color = if (a.balance < 0) colors.alertRed else colors.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            // Enlarged text shrinks to fit rather than hiding part of the balance.
                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 15.sp, stepSize = 0.5.sp)
                        )
                    }
                }
            }
            if (accounts.size > CARD_ACCOUNTS) Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxHeight().then(chip).padding(horizontal = 12.dp)
            ) { Text("+${accounts.size - CARD_ACCOUNTS}", style = appFont(15, FontWeight.SemiBold), color = colors.subtitleText, maxLines = 1) }
        }
    }
}

/** Every account (tap one for its [AccountPage]), adding one, moving money, and the transfers made so far. */
@Composable
internal fun AccountsSheet(
    accounts: List<Account>,
    transfers: List<Transfer>,
    settings: AppSettings,
    /** Set aside in goals, which the balances no longer hold. */
    savedInGoals: Double,
    /** They Owe Me minus I Owe; included in Net Worth. */
    netDebtPosition: Double = 0.0,
    onDismiss: () -> Unit,
    onEdit: (Account) -> Unit,
    onMoveMoney: () -> Unit,
    onUndoTransfer: (Transfer) -> Unit,
    /** The eye on a row: counts the account in the total, budgets and insights, or leaves it out. */
    onToggleIncluded: (Account) -> Unit = {},
    transactions: List<Transaction> = emptyList(),
    categoriesById: Map<Long, Category> = emptyMap(),
    goals: List<Goal> = emptyList(),
    goalMoves: List<GoalMove> = emptyList(),
    today: LocalDate = LocalDate.now(),
    onEditTransaction: (Transaction) -> Unit = {},
    /** The real balance, and whether to log the difference as an entry. */
    onMatchBalance: (Account, Double, Boolean) -> Unit = { _, _, _ -> },
) {
    val accountsTotal = remember(accounts) { accounts.filter { it.included }.sumOf { it.balance } }
    val heldForOthers = remember(accounts) { accounts.filter { it.isHeld && it.included }.sumOf { it.balance } }
    val colors = BaryaTheme.colors
    var undoing by remember { mutableStateOf<Transfer?>(null) }
    var allTransfers by remember { mutableStateOf(false) }
    // By id, so the open page follows changes to its account, and closes when it's deleted.
    var openId by remember { mutableStateOf<Long?>(null) }
    fun money(v: Double) = DimeAnalytics.formatCurrency(v, settings.currency)
    val accountsById = remember(accounts) { accounts.associateBy { it.id } }
    // A transfer outlives an account deleted since; it still counts for the other account.
    fun accountName(id: Long) = accountsById[id]?.name ?: "Deleted account"
    val card = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(colors.primaryText.copy(alpha = 0.05f))

    DimeSheet(onDismiss) { dismiss ->
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)) {
            SheetHeader("Accounts", onClose = dismiss, trailing = {
                GlassIconButton(R.drawable.ic_sf_plus, "New Account", { onEdit(Account(name = "")) }, iconSize = 18.dp)
            })
            Column(
                verticalArrangement = com.dime.tracker.ui.dime.FormSpacing,
                modifier = Modifier
                    .padding(top = 16.dp)
                    .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.65f).dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Total Balance", style = appFont(15, FontWeight.SemiBold), color = colors.subtitleText)
                    com.dime.tracker.ui.components.DimeDualAmountText(DimeAnalytics.splitCurrency(accountsTotal, settings.currency), appFont(34, FontWeight.SemiBold))
                }
                // Net Worth and what goes into it, one line each, amounts lined up on the right.
                val parts = buildList {
                    if (kotlin.math.abs(heldForOthers) > 0.005) add("Managed funds" to -heldForOthers)
                    if (savedInGoals > 0.005) add("In goals" to savedInGoals)
                    if (kotlin.math.abs(netDebtPosition) > 0.005) add("Net debts" to netDebtPosition)
                }
                if (parts.isNotEmpty()) {
                    val netWorth = accountsTotal + parts.sumOf { it.second }
                    Column(card.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        @Composable
                        fun Line(label: String, value: Double, strong: Boolean, signed: Boolean) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    label,
                                    style = appFont(if (strong) 17 else 15, if (strong) FontWeight.SemiBold else FontWeight.Medium),
                                    color = if (strong) colors.primaryText else colors.subtitleText,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    if (signed) DimeAnalytics.formatCurrency(value, settings.currency, signed = true) else money(value),
                                    style = appFont(if (strong) 17 else 15, if (strong) FontWeight.SemiBold else FontWeight.Medium),
                                    color = when {
                                        strong -> colors.primaryText
                                        value < 0 -> colors.alertRed
                                        else -> colors.subtitleText
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                        Line("Net Worth", netWorth, strong = true, signed = false)
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.primaryText.copy(alpha = 0.1f)))
                        Line("Accounts", accountsTotal, strong = false, signed = false)
                        parts.forEach { (label, value) -> Line(label, value, strong = false, signed = true) }
                    }
                }
                if (accounts.isNotEmpty()) Column(card.padding(vertical = 6.dp)) {
                    accounts.forEachIndexed { i, account ->
                        AccountRow(account, ::money, onToggleIncluded = { onToggleIncluded(account) }) { openId = account.id }
                        if (i < accounts.lastIndex) {
                            Box(Modifier.padding(start = 72.dp).fillMaxWidth().height(0.5.dp).background(colors.primaryText.copy(alpha = 0.1f)))
                        }
                    }
                }
                if (accounts.size > 1) DimeTextButton(onClick = onMoveMoney) { Text("Move Money") }
                if (transfers.isNotEmpty()) Column(card.padding(top = 16.dp, bottom = 8.dp)) {
                    Text(
                        "Transfers",
                        style = appFont(15, FontWeight.SemiBold),
                        color = colors.subtitleText,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    val shown = if (allTransfers) transfers else transfers.take(RECENT_TRANSFERS)
                    shown.forEachIndexed { i, t ->
                        TransferRow(t, accountName(t.fromAccountId), accountName(t.toAccountId), today, ::money) { undoing = t }
                        if (i < shown.lastIndex) {
                            Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(colors.primaryText.copy(alpha = 0.1f)))
                        }
                    }
                    if (transfers.size > RECENT_TRANSFERS) {
                        DimeTextButton(
                            onClick = { allTransfers = !allTransfers },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        ) { Text(if (allTransfers) "Show less" else "Show all ${transfers.size}") }
                    }
                }
            }
        }
    }

    accounts.firstOrNull { it.id == openId }?.let { account ->
        AccountPage(
            account, accounts, transactions, transfers, goals, goalMoves, categoriesById, settings, today,
            onDismiss = { openId = null },
            onEdit = { onEdit(account) },
            onMoveMoney = onMoveMoney,
            onEditTransaction = onEditTransaction,
            onOpenTransfer = { undoing = it },
            onMatchBalance = { real, log -> onMatchBalance(account, real, log) }
        )
    }

    undoing?.let { t ->
        UndoTransferDialog(t, accounts, ::money, onDismiss = { undoing = null }) { onUndoTransfer(t); undoing = null }
    }
}

@Composable
internal fun AccountRow(account: Account, money: (Double) -> String, onToggleIncluded: (() -> Unit)? = null, onClick: () -> Unit) {
    val colors = BaryaTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .defaultMinSize(minHeight = 52.dp)
    ) {
        Box(
            Modifier.size(44.dp).background(colors.primaryText.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) { Text(account.type.emoji, style = appFont(20)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(account.name, style = appFont(17, FontWeight.Medium), color = colors.primaryText, maxLines = 1)
            Text(account.details(), style = appFont(15), color = colors.subtitleText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            money(account.balance),
            style = appFont(17, FontWeight.SemiBold),
            color = when {
                !account.included -> colors.subtitleText
                account.balance < 0 -> colors.alertRed
                else -> colors.primaryText
            },
            maxLines = 1
        )
        if (onToggleIncluded != null) androidx.compose.material3.IconButton(onClick = onToggleIncluded) {
            Icon(
                painterResource(if (account.included) R.drawable.ic_sf_eye else R.drawable.ic_sf_eye_slash),
                contentDescription = if (account.included) "Exclude from totals and budgets" else "Include in totals and budgets",
                tint = colors.subtitleText,
                modifier = Modifier.size(22.dp, 17.dp)
            )
        }
    }
}

/** Asks before undoing [transfer], which moves the money back. */
@Composable
internal fun UndoTransferDialog(transfer: Transfer, accounts: List<Account>, money: (Double) -> String, onDismiss: () -> Unit, onUndo: () -> Unit) {
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Undo Transfer?") },
        text = {
            Text("${money(transfer.amount)} goes back from ${accounts.nameOf(transfer.toAccountId)} to ${accounts.nameOf(transfer.fromAccountId)}, and the transfer is removed." +
                if (transfer.debtId != null) " The debt recorded with it and its payments are also removed." else "")
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            DimeTextButton(onClick = onUndo, colors = ButtonDefaults.textButtonColors(contentColor = BaryaTheme.colors.alertRed)) { Text("Undo") }
        }
    )
}

internal fun List<Account>.nameOf(id: Long): String = firstOrNull { it.id == id }?.name ?: "Deleted account"

/** What kind of account it is, and whether it's managed or left out of the totals. */
internal fun Account.details(): String = buildList {
    add(if (lastDigits.isNotBlank()) "${type.label} •••• $lastDigits" else type.label)
    if (isHeld) add("Managed")
    if (!included) add("Excluded")
}.joinToString(" · ")

/** "Today", "Yesterday", or the date, with its year when that isn't this one. */
internal fun dayLabel(epochDay: Long, today: LocalDate): String {
    val day = LocalDate.ofEpochDay(epochDay)
    return when (epochDay) {
        today.toEpochDay() -> "Today"
        today.toEpochDay() - 1L -> "Yesterday"
        else -> day.format(if (day.year == today.year) TRANSFER_DAY else TRANSFER_YEAR_DAY)
    }
}

/** One transfer in the history: from and to, the day, and how much. Tapping it offers to undo it. */
@Composable
private fun TransferRow(transfer: Transfer, fromName: String, toName: String, today: LocalDate, money: (Double) -> String, onClick: () -> Unit) {
    val colors = BaryaTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "Undo transfer", onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .defaultMinSize(minHeight = 48.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("$fromName → $toName", style = appFont(17, FontWeight.Medium), color = colors.primaryText, maxLines = 1)
            Text(dayLabel(transfer.dateEpochDay, today), style = appFont(15), color = colors.subtitleText, maxLines = 1)
        }
        Text(money(transfer.amount), style = appFont(17, FontWeight.SemiBold), color = colors.primaryText, maxLines = 1)
    }
}

@Composable
internal fun AccountEditor(
    initial: Account, currencySymbol: String, onDismiss: () -> Unit, onSave: (Account) -> Unit, onDelete: (() -> Unit)?,
    customTypes: List<AccountType> = emptyList(),
    /** Budgets that count this account alone; they count every account once it's deleted. */
    budgetsOnIt: Int = 0,
    /** What the user still owes this managed account. */
    owedToIt: Double = 0.0,
) {
    var isHeld by remember(initial.id) { mutableStateOf(initial.isHeld) }
    // A new held account starts left out of the totals and budgets; the user can count it.
    var included by remember(initial.id) { mutableStateOf(initial.included) }
    val colors = BaryaTheme.colors
    // A saved account's balance follows its entries, and Match Balance corrects it. Welcome's accounts aren't saved yet,
    // so theirs can still be typed here.
    val saved = LocalPlanAccounts.current.firstOrNull { it.id == initial.id }
    val amountText = LocalMoneyFormat.current ?: { v: Double -> money(v, currencySymbol) }
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var type by remember(initial.id) { mutableStateOf(initial.type) }
    var balance by remember(initial.id) { mutableStateOf(if (initial.id != 0L) DimeAnalytics.amountInputText(initial.balance) else "") }
    var digits by remember(initial.id) { mutableStateOf(initial.lastDigits) }
    var color by remember(initial.id) { androidx.compose.runtime.mutableLongStateOf(initial.colorHex) }
    var confirmDelete by remember(initial.id) { mutableStateOf(false) }
    var newType by remember(initial.id) { mutableStateOf(false) }
    val balanceValue = DimeAnalytics.parseAmountInput(balance)
    val valid = name.isNotBlank() && (balance.isEmpty() || balanceValue != null)
    val showsDigits = type.source in listOf(MoneySource.DEBIT_CARD, MoneySource.CREDIT_CARD, MoneySource.BANK)

    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "New Account" else "Edit Account") },
        text = {
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (saved == null) com.dime.tracker.ui.dime.AmountField(
                    "Balance", balance, currencySymbol, { balance = it }, allowNegative = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next)
                )
                com.dime.tracker.ui.dime.FormCard {
                    if (saved != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 56.dp)
                        ) {
                            Text("Balance", style = appFont(17, FontWeight.Medium), color = colors.subtitleText, maxLines = 1)
                            Text(
                                amountText(saved.balance),
                                style = appFont(17, FontWeight.SemiBold).copy(textAlign = TextAlign.End),
                                color = if (saved.balance < 0) colors.alertRed else colors.primaryText,
                                maxLines = 1,
                                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 17.sp),
                                modifier = Modifier.weight(1f).padding(start = 16.dp)
                            )
                        }
                        com.dime.tracker.ui.dime.FormDivider()
                    }
                    com.dime.tracker.ui.dime.TextRow(
                        "Name", name, { name = it.take(30) }, "Account name",
                        KeyboardOptions(imeAction = if (showsDigits) ImeAction.Next else ImeAction.Done)
                    )
                    com.dime.tracker.ui.dime.FormDivider()
                    AccountTypePicker(type, customTypes, onNew = { newType = true }) { type = it }
                    if (showsDigits) {
                        com.dime.tracker.ui.dime.FormDivider()
                        com.dime.tracker.ui.dime.TextRow(
                            "Last 4 Digits", digits, { v -> if (v.length <= 4 && v.all { it.isDigit() }) digits = v }, "Optional",
                            KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)
                        )
                    }
                }
                com.dime.tracker.ui.dime.FormCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            "Ownership", style = appFont(17), color = colors.primaryText, maxLines = 1,
                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 17.sp),
                            modifier = Modifier.weight(1f)
                        )
                        listOf(false to "Personal", true to "Managed").forEach { (held, label) ->
                            val on = isHeld == held
                            Box(
                                Modifier.clip(RoundedCornerShape(12.dp))
                                    .background(if (on) colors.darkBackground else colors.primaryText.copy(alpha = 0.08f))
                                    .clickable(role = Role.RadioButton) {
                                        if (isHeld != held && initial.id == 0L) included = !held
                                        isHeld = held
                                    }
                                    .padding(horizontal = 11.dp, vertical = 8.dp)
                            ) { Text(label, style = appFont(15, FontWeight.SemiBold), color = if (on) colors.lightIcon else colors.primaryText) }
                        }
                    }
                    com.dime.tracker.ui.dime.FormDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text("Include in Totals and Budgets", style = appFont(17), color = colors.primaryText, modifier = Modifier.weight(1f))
                        com.dime.tracker.ui.dime.DimeSwitch(checked = included, onCheckedChange = { included = it })
                    }
                }
                com.dime.tracker.ui.dime.FormNote(
                    when {
                        isHeld && !included -> "Funds managed on behalf of another party. Transactions appear in the Log but are excluded from totals, budgets and insights."
                        isHeld -> "Funds managed on behalf of another party, included in totals and budgets."
                        !included -> "Excluded from totals, budgets and insights. Transactions still appear in the Log."
                        else -> "Personal funds, included in totals and budgets."
                    }
                )
                if (isHeld && initial.isHeld && initial.id != 0L) {
                    com.dime.tracker.ui.dime.FormCard {
                        @Composable
                        fun Line(label: String, value: Double) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(label, style = appFont(15, FontWeight.Medium), color = colors.subtitleText, modifier = Modifier.weight(1f))
                                Text(amountText(value), style = appFont(15, FontWeight.Medium), color = colors.primaryText, maxLines = 1)
                            }
                        }
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Line("In this account", initial.balance)
                            Line("Owed by you", owedToIt)
                        }
                    }
                }
                if (onDelete != null) {
                    DimeTextButton(onClick = { confirmDelete = true }) { Text("Delete Account", color = colors.alertRed) }
                }
            }
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            DimeTextButton(enabled = valid, onClick = {
                onSave(initial.copy(name = name.trim(), type = type, balance = saved?.balance ?: balanceValue ?: 0.0, colorHex = color, lastDigits = if (showsDigits) digits else "", isHeld = isHeld, included = included))
            }) { Text("Save") }
        }
    )

    if (newType) NewAccountTypeDialog(onDismiss = { newType = false }) { type = it; newType = false }

    if (confirmDelete && onDelete != null) {
        val balanceWarning = if (kotlin.math.abs(initial.balance) > 0.005) {
            val formatted = "$currencySymbol${DimeAnalytics.groupThousands(DimeAnalytics.amountInputText(kotlin.math.abs(initial.balance)))}"
            val signedBalance = if (initial.balance < 0) "-$formatted" else formatted
            "${initial.name} still has a balance of $signedBalance. Consider moving the money out first. Deleting removes it from Accounts while keeping your past transactions and transfers."
        } else {
            "This only removes it from Accounts. Your transactions and transfers stay."
        }
        val budgetNote = when (budgetsOnIt) {
            0 -> ""
            1 -> " The budget that counts only ${initial.name} will count all accounts instead."
            else -> " The $budgetsOnIt budgets that count only ${initial.name} will count all accounts instead."
        }
        com.dime.tracker.ui.dime.DeleteDialog(
            title = "Delete Account?",
            message = balanceWarning + budgetNote +
                if (!initial.included) " Its past transactions will start counting in your totals and budgets." else "",
            onDismiss = { confirmDelete = false },
            onDelete = onDelete
        )
    }
}

private fun money(value: Double, symbol: String): String =
    (if (value < -0.005) "-" else "") + symbol + DimeAnalytics.groupThousands(DimeAnalytics.amountInputText(kotlin.math.abs(value)))

/** The account's type: the built-in ones, the user's own, and making a new one. */
@Composable
private fun AccountTypePicker(selected: AccountType, customTypes: List<AccountType>, onNew: () -> Unit, onSelect: (AccountType) -> Unit) {
    val types = (AccountType.builtIn + customTypes + selected).distinct()
    // Upwards: the row sits near the bottom of the sheet.
    DropdownRow("Type", "${selected.emoji} ${selected.label}", above = true) { close ->
        types.forEach { t ->
            GlassPopoverRow(t.label, selected = t == selected, onClick = { close(); onSelect(t) }, icon = { Text(t.emoji, style = appFont(17)) })
        }
        GlassPopoverRow("New Type", onClick = { close(); onNew() }, icon = { PopoverIcon(R.drawable.ic_sf_plus) })
    }
}

private val TYPE_EMOJIS = listOf("👛", "💼", "💰", "🪙", "💎", "📈", "🏠", "🚗", "✈️", "🎓", "🎁", "🧾")

@Composable
private fun NewAccountTypeDialog(onDismiss: () -> Unit, onCreate: (AccountType) -> Unit) {
    val colors = BaryaTheme.colors
    var name by remember { mutableStateOf("") }
    var emoji by remember { mutableStateOf(TYPE_EMOJIS.first()) }
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Type") },
        text = {
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                DimeTextField(value = name, onValueChange = { name = it.take(20) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                com.dime.tracker.ui.dime.EmojiPicker(emoji, TYPE_EMOJIS, { emoji = it })
            }
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = { DimeTextButton(enabled = name.isNotBlank(), onClick = { onCreate(AccountType(name.trim(), emoji)) }) { Text("Save") } }
    )
}

/**
 * Moves money between two of the user's accounts (cash to GCash, bank to cash). Not spending or income, so it's
 * kept as a transfer rather than an entry in the Log.
 */
@Composable
internal fun TransferDialog(
    accounts: List<Account>,
    currencySymbol: String,
    money: (Double) -> String,
    onDismiss: () -> Unit,
    /** What the user still owes a managed account. */
    owedTo: (Long) -> Double = { 0.0 },
    startWeekOnMonday: Boolean = false,
    /** Whether to record what was moved as owed back to the managed account it left, and the day it moved. */
    onMove: (Account, Account, Double, Boolean, LocalDate) -> Unit,
) {
    var asDebt by remember { mutableStateOf(true) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    // The day marked in the open calendar; null while it's closed.
    var picking by remember { mutableStateOf<LocalDate?>(null) }
    val colors = BaryaTheme.colors
    var fromId by remember { mutableStateOf(accounts.firstOrNull()?.id) }
    var toId by remember { mutableStateOf(accounts.getOrNull(1)?.id) }
    var amount by remember { mutableStateOf("") }
    // Only reachable with two or more accounts; if one is deleted meanwhile, close instead of crashing.
    val from = accounts.firstOrNull { it.id == fromId } ?: run {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val to = accounts.firstOrNull { it.id == toId }
    val value = DimeAnalytics.parseAmountInput(amount) ?: 0.0
    val valid = to != null && to.id != from.id && value > 0.0
    val recordsDebt = from.isHeld && to != null && !to.isHeld && asDebt
    @Composable
    fun Picker(label: String, selected: Account?, onPick: (Long) -> Unit) {
        DropdownRow(label, selected?.let { "${it.type.emoji} ${it.name}" } ?: "Choose", above = true) { close ->
            accounts.forEach { a ->
                GlassPopoverRow(a.name, selected = a.id == selected?.id, detail = money(a.balance), onClick = { close(); onPick(a.id) }, icon = { Text(a.type.emoji, style = appFont(17)) })
            }
        }
    }
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move Money") },
        text = {
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                com.dime.tracker.ui.dime.AmountField(
                    "Amount", amount, currencySymbol, { amount = it },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done)
                )
                com.dime.tracker.ui.dime.FormCard {
                    Picker("From", from) { fromId = it; if (toId == it) toId = accounts.firstOrNull { a -> a.id != it }?.id }
                    com.dime.tracker.ui.dime.FormDivider()
                    Picker("To", to) { toId = it; if (fromId == it) accounts.firstOrNull { a -> a.id != it }?.let { a -> fromId = a.id } }
                    // A debt is recorded as of today.
                    if (!recordsDebt) {
                        com.dime.tracker.ui.dime.FormDivider()
                        DateRow("Date", date, onClick = { picking = date })
                    }
                }
                if (from.type.source != MoneySource.CREDIT_CARD && value > from.balance + 0.005) {
                    Text("This will bring ${from.name} below ${currencySymbol}0.", style = appFont(15, FontWeight.Medium), color = colors.alertRed)
                }
                if (from.isHeld && to != null && !to.isHeld) {
                    com.dime.tracker.ui.dime.FormCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text("Record as Debt", style = appFont(17), color = colors.primaryText, modifier = Modifier.weight(1f))
                            com.dime.tracker.ui.dime.DimeSwitch(checked = asDebt, onCheckedChange = { asDebt = it })
                        }
                    }
                    com.dime.tracker.ui.dime.FormNote(
                        if (asDebt) "This amount will be recorded as owed to ${from.name} under Debts › I Owe."
                        else "No debt will be recorded. ${from.name} will simply hold less."
                    )
                }
                if (to != null && to.isHeld && !from.isHeld && owedTo(to.id) > 0.005) com.dime.tracker.ui.dime.FormNote(
                    "This does not reduce what you owe ${to.name}. To repay a debt, record the payment under Debts."
                )
            }
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        // The button names the exact amount, so what will move is never in doubt.
        confirmButton = {
            DimeTextButton(enabled = valid, onClick = { if (to != null) onMove(from, to, value, recordsDebt, if (recordsDebt) LocalDate.now() else date) }) {
                Text(if (value > 0.0) "Move ${money(value)}" else "Move", maxLines = 1)
            }
        }
    )

    picking?.let { day ->
        DimeDatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = { DimeTextButton(onClick = { date = day; picking = null }) { Text("Select") } },
            dismissButton = { DimeTextButton(onClick = { picking = null }) { Text("Cancel") } }
        ) { DimeCalendar(day, day, onPick = { picking = it }, maxDate = LocalDate.now(), startWeekOnMonday = startWeekOnMonday) }
    }
}
