package com.dime.tracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.data.Account
import com.dime.tracker.data.Goal
import com.dime.tracker.data.GoalMove
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.ui.components.DimeBudgetMeter
import com.dime.tracker.ui.components.DimeInsightsCard
import com.dime.tracker.ui.dime.DimeAlertDialog
import com.dime.tracker.ui.dime.DimeDatePicker
import com.dime.tracker.ui.dime.DimeDatePickerDialog
import com.dime.tracker.ui.dime.DimeTextButton
import com.dime.tracker.ui.dime.glassTint
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.theme.BaryaTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val GOAL_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private val GOAL_EMOJIS = listOf("🎯", "✈️", "🏠", "🚗", "💻", "📱", "🎓", "💍", "🏖️", "🛟")

/** Plan's Goals: savings goals in Dime's cards, each with a progress bar and an Add money action. */
@Composable
internal fun GoalsContent(
    goals: List<Goal>,
    settings: AppSettings,
    bottomPadding: androidx.compose.ui.unit.Dp,
    newGoalSignal: Int,
    /** The signal was acted on; else coming back to Goals would open the form again. */
    onConsumeNewGoalSignal: () -> Unit,
    /** Every goal's history, newest first. */
    moves: List<GoalMove> = emptyList(),
    onSave: (Goal, Long?) -> Unit,
    /** Deletes a goal, putting what it holds back into the account (null: into none). */
    onDelete: (goalId: Long, returnToAccountId: Long?) -> Unit,
    accounts: List<Account> = emptyList(),
    /** Into a goal (positive) or out of it (negative), from or into the account (null: none), in one step. */
    onMoveMoney: (goalId: Long, amount: Double, accountId: Long?) -> Unit = { _, _, _ -> },
    today: LocalDate = LocalDate.now(),
) {
    var editing by remember { mutableStateOf<Goal?>(null) }
    var contributing by remember { mutableStateOf<Goal?>(null) }
    var takingOut by remember { mutableStateOf(false) }
    LaunchedEffect(newGoalSignal) { 
        if (newGoalSignal > 0) {
            editing = Goal(name = "", targetAmount = 0.0)
            onConsumeNewGoalSignal()
        }
    }

    if (goals.isEmpty()) {
        com.dime.tracker.ui.components.EmptyPage(
            iconRes = R.drawable.ic_sf_plus,
            title = "No savings goals yet",
            actionLabel = "New Goal",
            onAction = { editing = Goal(name = "", targetAmount = 0.0) }
        )
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = com.dime.tracker.ui.dime.LocalHeaderInset.current, bottom = bottomPadding),
            modifier = Modifier.fillMaxSize()
        ) {
            items(goals, key = { it.id }, contentType = { "goal_card" }) { goal ->
                Box(Modifier.animateItem()) {
                    GoalCard(
                        goal, settings, today,
                        onClick = { editing = goal },
                        onAdd = { takingOut = false; contributing = goal },
                        onTakeOut = { takingOut = true; contributing = goal }
                    )
                }
            }
        }
    }

    editing?.let { goal ->
        GoalEditor(
            goal, settings, accounts,
            remember(moves, goal.id) { moves.filter { it.goalId == goal.id } },
            onDismiss = { editing = null },
            onSave = { savedGoal, accountId -> onSave(savedGoal, accountId); editing = null },
            onDelete = if (goal.id != 0L) ({ returnTo -> onDelete(goal.id, returnTo); editing = null }) else null
        )
    }
    contributing?.let { goal ->
        // The goal as it is now, in case it changed while the dialog was open.
        val current = goals.firstOrNull { it.id == goal.id } ?: goal
        GoalContribution(current, settings, accounts, startTakingOut = takingOut, onDismiss = { contributing = null }) { amount, accountId ->
            // The goal and the account change together, in one step; taking out never goes below zero.
            onMoveMoney(current.id, amount, accountId)
            contributing = null
        }
    }
}

/** What to put in, and how often, to reach [goal] by [due]; or that the day has passed. */
private fun goalPlan(goal: Goal, due: LocalDate, today: LocalDate, money: (Double) -> String): String {
    val by = due.format(GOAL_DATE)
    if (due.isBefore(today)) return "Past its target date, $by"
    val months = ChronoUnit.MONTHS.between(today, due)
    val weeks = ChronoUnit.WEEKS.between(today, due)
    // Rounded up, so the last one doesn't leave it a cent short.
    fun each(times: Long) = java.math.BigDecimal.valueOf(DimeAnalytics.roundToCents(goal.remaining))
        .divide(java.math.BigDecimal.valueOf(times), 2, java.math.RoundingMode.UP).toDouble()
    return when {
        months >= 1 -> "${money(each(months))} a month to reach it by $by"
        weeks >= 1 -> "${money(each(weeks))} a week to reach it by $by"
        else -> "${money(each(1))} more to reach it by $by"
    }
}

@Composable
private fun GoalCard(goal: Goal, settings: AppSettings, today: LocalDate, onClick: () -> Unit, onAdd: () -> Unit, onTakeOut: () -> Unit) {
    val colors = BaryaTheme.colors
    val accent = Color(goal.colorHex)
    fun money(v: Double) = DimeAnalytics.formatCurrency(v, settings.currency)
    DimeInsightsCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(44.dp).background(accent.copy(alpha = 0.25f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) { Text(goal.emoji, style = appFont(20)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(goal.name, style = appFont(17, FontWeight.SemiBold), color = colors.primaryText, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                val due = goal.dueEpochDay?.let(LocalDate::ofEpochDay)
                val sub = when {
                    goal.isReached -> "Goal reached 🎉"
                    due != null -> goalPlan(goal, due, today, ::money)
                    else -> "No target date"
                }
                Text(
                    sub, style = appFont(15, FontWeight.Medium), maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    color = if (!goal.isReached && due != null && due.isBefore(today)) colors.alertRed else colors.subtitleText
                )
            }
            Text("${(goal.progress * 100).toInt()}%", style = appFont(17, FontWeight.SemiBold), color = colors.subtitleText)
        }
        com.dime.tracker.ui.components.DimeDualAmountText(DimeAnalytics.splitCurrency(goal.savedAmount, settings.currency), appFont(28, FontWeight.SemiBold), Modifier.padding(top = 16.dp))
        Text("saved of ${money(goal.targetAmount)}", style = appFont(15, FontWeight.Medium), color = colors.subtitleText, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        DimeBudgetMeter(progressRatio = goal.progress, fillColor = accent, elapsedRatio = null, modifier = Modifier.padding(top = 12.dp))
        // A reached goal's money can still be taken out, e.g. back into an account to spend it.
        if (!goal.isReached || goal.savedAmount > 0.005) Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (goal.isReached) "Fully saved" else "${money(goal.remaining)} to go",
                style = appFont(15, FontWeight.Medium), color = colors.subtitleText, maxLines = 1, modifier = Modifier.weight(1f).padding(end = 12.dp)
            )
            if (goal.isReached) CardChip("Take Out", colors.glassTint, colors.primaryText, onTakeOut)
            else CardChip("Add Money", colors.darkBackground, colors.lightIcon, onAdd)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalEditor(
    initial: Goal,
    settings: AppSettings,
    accounts: List<Account>,
    moves: List<GoalMove>,
    onDismiss: () -> Unit,
    onSave: (Goal, Long?) -> Unit,
    /** Gets the account to put the goal's money back into (null: none). */
    onDelete: ((Long?) -> Unit)?,
) {
    // Goals are the user's own savings, so managed accounts are left out.
    val own = remember(accounts) { accounts.filter { !it.isHeld } }
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var emoji by remember(initial.id) { mutableStateOf(initial.emoji) }
    var color by remember(initial.id) { androidx.compose.runtime.mutableLongStateOf(initial.colorHex) }
    var target by remember(initial.id) { mutableStateOf(if (initial.targetAmount > 0) DimeAnalytics.amountInputText(initial.targetAmount) else "") }
    var saved by remember(initial.id) { mutableStateOf(if (initial.savedAmount > 0) DimeAnalytics.amountInputText(initial.savedAmount) else "") }
    var due by remember(initial.id) { mutableStateOf(initial.dueEpochDay) }
    var accountId by remember(initial.id) {
        mutableStateOf(
            if (initial.id == 0L) own.firstOrNull()?.id
            else initial.lastAccountId?.takeIf { id -> own.any { it.id == id } }
        )
    }
    var pickDate by remember(initial.id) { mutableStateOf(false) }
    var confirmDelete by remember(initial.id) { mutableStateOf(false) }
    val targetValue = DimeAnalytics.parseAmountInput(target) ?: 0.0
    val savedValue = DimeAnalytics.parseAmountInput(saved) ?: 0.0
    val savedDelta = DimeAnalytics.roundToCents(savedValue - initial.savedAmount)
    val selectedAccount = own.firstOrNull { it.id == accountId }
    val tooMuch = savedDelta > 0.0 && selectedAccount != null && savedDelta > selectedAccount.balance + 0.005
    val valid = name.isNotBlank() && targetValue > 0.0 && !tooMuch
    val symbol = settings.currency.symbol

    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "New Goal" else "Edit Goal") },
        text = {
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                com.dime.tracker.ui.dime.AmountField("Target Amount", target, symbol, { target = it })
                com.dime.tracker.ui.dime.FormCard {
                    com.dime.tracker.ui.dime.TextRow("Saving For", name, { name = it.take(40) }, "Name")
                    com.dime.tracker.ui.dime.FormDivider()
                    com.dime.tracker.ui.dime.TextRow(
                        "Already Saved ($symbol)", saved, { if (DimeAnalytics.isAmountInput(it)) saved = it }, "0",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                    )
                }
                if (own.isNotEmpty() && savedDelta != 0.0) {
                    com.dime.tracker.ui.dime.AccountDropdown(
                        if (savedDelta > 0.0) "Take From" else "Put Back Into",
                        own,
                        accountId,
                        noneDetail = "Goal only",
                        balance = { DimeAnalytics.formatCurrency(it, settings.currency) }
                    ) { accountId = it }
                    if (tooMuch) {
                        Text(
                            "Not enough in ${selectedAccount?.name.orEmpty()}",
                            style = appFont(15, FontWeight.Medium),
                            color = BaryaTheme.colors.alertRed
                        )
                    }
                }
                com.dime.tracker.ui.dime.FormCard {
                    com.dime.tracker.ui.dime.DateRow("Target Date", due?.let(LocalDate::ofEpochDay), onClick = { pickDate = true }, onClear = { due = null })
                    com.dime.tracker.ui.dime.FormDivider()
                    com.dime.tracker.ui.dime.EmojiRow(emoji, GOAL_EMOJIS) { emoji = it }
                }
                if (initial.id != 0L && moves.isNotEmpty()) GoalHistory(moves, accounts, settings)
                if (onDelete != null) {
                    DimeTextButton(onClick = { confirmDelete = true }) { Text("Delete Goal", color = BaryaTheme.colors.alertRed) }
                }
            }
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            DimeTextButton(enabled = valid, onClick = {
                onSave(
                    initial.copy(name = name.trim(), emoji = emoji, colorHex = color, targetAmount = targetValue, savedAmount = savedValue, dueEpochDay = due),
                    if (savedDelta != 0.0) selectedAccount?.id else null
                )
            }) { Text("Save") }
        }
    )

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (due ?: LocalDate.now().plusMonths(3).toEpochDay()) * 86_400_000L)
        DimeDatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                DimeTextButton(onClick = {
                    state.selectedDateMillis?.let { due = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                    pickDate = false
                }) { Text("Select") }
            },
            dismissButton = { DimeTextButton(onClick = { pickDate = false }) { Text("Cancel") } }
        ) { DimeDatePicker(state = state, startWeekOnMonday = settings.startWeekOnMonday) }
    }
    if (confirmDelete && onDelete != null) {
        // What the goal holds goes back where it came from: the account money last moved with, if it's still there.
        val holds = initial.savedAmount > 0.005 && own.isNotEmpty()
        var returnTo by remember { mutableStateOf(initial.lastAccountId?.takeIf { id -> own.any { it.id == id } }) }
        com.dime.tracker.ui.dime.DeleteDialog(
            title = "Delete Goal?",
            message = "This action cannot be undone.",
            onDismiss = { confirmDelete = false },
            onDelete = { onDelete(if (holds) returnTo else null) },
            extra = if (!holds) null else ({
                val exact = DimeAnalytics.formatCurrency(initial.savedAmount, settings.currency)
                Text("Put the $exact it holds back into:", style = appFont(15, FontWeight.Medium), color = BaryaTheme.colors.subtitleText)
                com.dime.tracker.ui.dime.AccountDropdown("Account", own, returnTo, noneDetail = "Not returned") { returnTo = it }
            })
        )
    }
}

/** Moves listed before "Show all". */
private const val RECENT_MOVES = 5

/** When money went into the goal or out of it, how much, and from or into which account. */
@Composable
private fun GoalHistory(moves: List<GoalMove>, accounts: List<Account>, settings: AppSettings) {
    val colors = BaryaTheme.colors
    var all by remember { mutableStateOf(false) }
    com.dime.tracker.ui.dime.FormCard {
        Text("History", style = appFont(15, FontWeight.SemiBold), color = colors.subtitleText, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
        (if (all) moves else moves.take(RECENT_MOVES)).forEach { m ->
            val added = m.amount > 0
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    val account = m.accountId?.let { accounts.nameOf(it) }
                    Text(
                        (if (added) "Added" else "Taken out") + when { account == null -> ""; added -> " from $account"; else -> " to $account" },
                        style = appFont(17, FontWeight.Medium), color = colors.primaryText, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Text(LocalDate.ofEpochDay(m.dateEpochDay).format(GOAL_DATE), style = appFont(15), color = colors.subtitleText, maxLines = 1)
                }
                Text(
                    DimeAnalytics.formatCurrency(m.amount, settings.currency, signed = added),
                    style = appFont(17, FontWeight.Medium), color = if (added) colors.incomeGreen else colors.primaryText, maxLines = 1
                )
            }
        }
        if (moves.size > RECENT_MOVES) DimeTextButton(onClick = { all = !all }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(if (all) "Show less" else "Show all ${moves.size}")
        } else Spacer(Modifier.height(6.dp))
    }
}

/**
 * Adds money to a goal or takes it out, from or back into an account, or none ("No Account": only the goal changes,
 * for money that was put aside some other way).
 */
@Composable
private fun GoalContribution(
    goal: Goal,
    settings: AppSettings,
    accounts: List<Account>,
    startTakingOut: Boolean,
    onDismiss: () -> Unit,
    onMove: (amount: Double, accountId: Long?) -> Unit,
) {
    val own = remember(accounts) { accounts.filter { !it.isHeld } }
    var amount by remember(goal.id, startTakingOut) { mutableStateOf("") }
    var withdraw by remember(goal.id, startTakingOut) { mutableStateOf(startTakingOut) }
    // The account money last moved with, else the first.
    var accountId by remember(goal.id, startTakingOut) {
        mutableStateOf(goal.lastAccountId?.takeIf { id -> own.any { it.id == id } } ?: own.firstOrNull()?.id)
    }
    val account = own.firstOrNull { it.id == accountId }
    val value = DimeAnalytics.parseAmountInput(amount) ?: 0.0
    val tooMuch = !withdraw && account != null && value > account.balance + 0.005
    val moreThanSaved = withdraw && value > goal.savedAmount + 0.005
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${goal.emoji} ${goal.name}") },
        text = {
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    com.dime.tracker.ui.dime.GlassSegmentedPicker(withdraw, listOf(false to "Add", true to "Take Out"), { withdraw = it })
                }
                com.dime.tracker.ui.dime.AmountField(
                    "Amount", amount, settings.currency.symbol, { amount = it },
                    error = "This goal has only ${DimeAnalytics.formatCurrency(goal.savedAmount, settings.currency)} saved.".takeIf { moreThanSaved },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                )
                if (own.isNotEmpty()) {
                    com.dime.tracker.ui.dime.AccountDropdown(
                        if (withdraw) "Put Back Into" else "Take From", own, accountId, noneDetail = "Goal only",
                        balance = { DimeAnalytics.formatCurrency(it, settings.currency) }
                    ) { accountId = it }
                    if (tooMuch) Text("Not enough in ${account?.name.orEmpty()}", style = appFont(15, FontWeight.Medium), color = BaryaTheme.colors.alertRed)
                }
            }
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            DimeTextButton(enabled = value > 0.0 && !tooMuch && !moreThanSaved, onClick = { onMove(if (withdraw) -value else value, account?.id) }) {
                Text("Save")
            }
        }
    )
}

