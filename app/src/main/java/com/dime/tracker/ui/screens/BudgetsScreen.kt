package com.dime.tracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll


import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme

import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text

import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.BudgetCycleAnchor
import com.dime.tracker.model.BudgetPeriod
import com.dime.tracker.model.BudgetStatus
import com.dime.tracker.model.Category
import com.dime.tracker.model.CurrencyOption
import com.dime.tracker.model.Debt
import com.dime.tracker.model.DebtDirection
import com.dime.tracker.model.DebtSummary
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.DimeColorPalette
import com.dime.tracker.model.TransactionType
import com.dime.tracker.ui.components.CategoryEmojiTile
import com.dime.tracker.ui.components.DimeBudgetMeter
import com.dime.tracker.ui.components.DimeChoicePill
import com.dime.tracker.ui.components.DimeDualAmountText
import com.dime.tracker.ui.components.DimeEmptyState
import com.dime.tracker.ui.components.DimeGlassCircleButton
import com.dime.tracker.ui.components.DimeInsightsCard
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.dime.DimeAlertDialog
import com.dime.tracker.ui.dime.DimeDatePicker
import com.dime.tracker.ui.dime.DimeDatePickerDialog
import com.dime.tracker.ui.dime.DimeTextButton
import com.dime.tracker.ui.dime.glassTint
import com.dime.tracker.ui.dime.DimeSwitch
import androidx.compose.foundation.shape.RoundedCornerShape
import com.dime.tracker.ui.theme.BaryaTheme
import android.widget.Toast
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

private enum class PlanSection(val label: String) {
    BUDGETS("Budgets"),
    DEBTS("Debts"),
    GOALS("Goals")
}

private enum class DebtFilter(val label: String) {
    OWED_TO_ME("They Owe Me"),
    I_OWE("I Owe"),
    SETTLED("Settled")
}

private val DEBT_SHORT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.US)
@Composable
fun BudgetsScreen(
    overallBudgetStatus: BudgetStatus?,
    categoryBudgetStatuses: List<BudgetStatus>,
    expenseCategories: List<Category>,
    debts: List<Debt>,
    debtSummary: DebtSummary,
    settings: AppSettings,
    onSaveBudget: (Budget) -> Unit,
    onDeleteBudget: (Long) -> Unit,
    onSaveDebt: (Debt, Boolean, Long?) -> Unit,
    onRecordDebtPayment: (Debt, Double, Boolean, Long?) -> Unit,
    onReopenDebt: (Debt) -> Unit,
    onDeleteDebt: (Long, Boolean) -> Unit,
    goals: List<com.dime.tracker.data.Goal> = emptyList(),
    goalMoves: List<com.dime.tracker.data.GoalMove> = emptyList(),
    onSaveGoal: (com.dime.tracker.data.Goal, Long?) -> Unit = { _, _ -> },
    /** Deletes a goal, putting what it holds back into the account (null: none). */
    onDeleteGoal: (goalId: Long, returnToAccountId: Long?) -> Unit = { _, _ -> },
    /** Into a goal (positive) or out of it (negative), from or into the account (null: none). */
    onMoveGoalMoney: (goalId: Long, amount: Double, accountId: Long?) -> Unit = { _, _, _ -> },
    accounts: List<com.dime.tracker.data.Account> = emptyList(),
    onSaveAccount: (com.dime.tracker.data.Account) -> Unit = {},
    onDeleteAccount: (Long) -> Unit = {},
    transfers: List<com.dime.tracker.data.Transfer> = emptyList(),
    onMoveMoney: (fromAccountId: Long, toAccountId: Long, amount: Double) -> Unit = { _, _, _ -> },
    onUndoTransfer: (com.dime.tracker.data.Transfer) -> Unit = {},
    openNewBudgetSignal: Int = 0,
    onConsumeNewBudgetSignal: () -> Unit = {},
    onCreateCategory: (Category, (Long) -> Unit) -> Unit = { _, _ -> },
    today: LocalDate = LocalDate.now(),
    modifier: Modifier = Modifier
) = androidx.compose.runtime.CompositionLocalProvider(LocalPlanAccounts provides accounts) {
    var activeSection by rememberSaveable { mutableStateOf(PlanSection.BUDGETS) }
    var debtFilter by rememberSaveable { mutableStateOf(DebtFilter.OWED_TO_ME) }
    var newGoalSignal by remember { mutableIntStateOf(0) }
    var showAccounts by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<com.dime.tracker.data.Account?>(null) }
    var movingMoney by remember { mutableStateOf(false) }

    var editingBudget by remember { mutableStateOf<Budget?>(null) }
    var showBudgetDialog by remember { mutableStateOf(false) }

    var editingDebt by remember { mutableStateOf<Debt?>(null) }
    var showDebtEditor by remember { mutableStateOf(false) }

    var paymentTargetDebt by remember { mutableStateOf<Debt?>(null) }
    // Asked about before it's reopened.
    var reopening by remember { mutableStateOf<Debt?>(null) }
    var paymentPrefillFull by remember { mutableStateOf(false) }

    val currency = settings.currency
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val todayEpoch = today.toEpochDay()
    val context = LocalContext.current

    val allBudgets = remember(overallBudgetStatus, categoryBudgetStatuses) {
        listOfNotNull(overallBudgetStatus?.budget) + categoryBudgetStatuses.map { it.budget }
    }

    val tileRows = remember(categoryBudgetStatuses) {
        categoryBudgetStatuses.chunked(2)
    }

    val existingPeople = remember(debts) {
        debts.map { it.personName.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.US) }
            .take(8)
    }

    val filteredDebts = remember(debts, debtFilter) {
        when (debtFilter) {
            DebtFilter.OWED_TO_ME -> debts.filter { it.direction == DebtDirection.OWED_TO_ME && !it.isSettled && it.remainingAmount > 0.005 }
            DebtFilter.I_OWE -> debts.filter { it.direction == DebtDirection.I_OWE && !it.isSettled && it.remainingAmount > 0.005 }
            DebtFilter.SETTLED -> debts.filter { it.isSettled || it.remainingAmount <= 0.005 }
        }
    }

    fun openNewBudget() {
        val existingCatIds = categoryBudgetStatuses.mapNotNull { it.budget.categoryId }.toSet()
        val defaultCatId = if (overallBudgetStatus == null) {
            null
        } else {
            expenseCategories.firstOrNull { it.id !in existingCatIds }?.id
        }
        if (overallBudgetStatus != null && defaultCatId == null) {
            Toast.makeText(
                context,
                "Every category already has a budget. Edit one instead.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val inherited = overallBudgetStatus?.budget
        editingBudget = Budget(
            categoryId = defaultCatId,
            limitAmount = 0.0,
            period = inherited?.period ?: BudgetPeriod.MONTHLY,
            cycleAnchor = inherited?.cycleAnchor ?: BudgetCycleAnchor.STARTS_ON,
            cycleDay = inherited?.cycleDay
        )
        showBudgetDialog = true
    }

    LaunchedEffect(openNewBudgetSignal) {
        if (openNewBudgetSignal > 0) {
            activeSection = PlanSection.BUDGETS
            openNewBudget()
            onConsumeNewBudgetSignal()
        }
    }

    fun openNewDebt(defaultDirection: DebtDirection = DebtDirection.OWED_TO_ME) {
        editingDebt = Debt(
            personName = "",
            note = "",
            emoji = if (defaultDirection == DebtDirection.OWED_TO_ME) "🤝" else "💳",
            colorHex = if (defaultDirection == DebtDirection.OWED_TO_ME) {
                DimeColorPalette.categoryColors[21] // Emerald Mint
            } else {
                DimeColorPalette.categoryColors[1] // Coral Orange
            },
            totalAmount = 0.0,
            paidAmount = 0.0,
            direction = defaultDirection,
            createdEpochDay = LocalDate.now().toEpochDay(),
            dueEpochDay = null,
            isSettled = false
        )
        showDebtEditor = true
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BaryaTheme.colors.primaryBackground)
    ) {
        // Budgets, Debts and Goals, and adding one
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.dime.tracker.ui.dime.GlassSegmentedPicker(
                activeSection, PlanSection.entries.map { it to it.label }, { activeSection = it },
                modifier = Modifier.weight(1f, fill = false).padding(end = 12.dp), segmentPadding = 14.dp
            )

            DimeGlassCircleButton(
                iconRes = R.drawable.ic_plus,
                contentDescription = when (activeSection) { PlanSection.BUDGETS -> "New budget"; PlanSection.DEBTS -> "New debt"; PlanSection.GOALS -> "New goal" },
                onClick = {
                    if (activeSection == PlanSection.BUDGETS) {
                        openNewBudget()
                    } else if (activeSection == PlanSection.GOALS) {
                        newGoalSignal++
                    } else {
                        val defaultDir = if (debtFilter == DebtFilter.I_OWE) {
                            DebtDirection.I_OWE
                        } else {
                            DebtDirection.OWED_TO_ME
                        }
                        openNewDebt(defaultDir)
                    }
                }
            )
        }

        androidx.compose.animation.Crossfade(targetState = activeSection, animationSpec = androidx.compose.animation.core.tween(220), label = "planSection") { shownSection ->
        if (shownSection == PlanSection.GOALS) {
            GoalsContent(
                goals = goals,
                settings = settings,
                bottomPadding = com.dime.tracker.ui.dime.tabBarClearance(),
                newGoalSignal = newGoalSignal,
                onConsumeNewGoalSignal = { newGoalSignal = 0 },
                moves = goalMoves,
                onSave = onSaveGoal,
                onDelete = onDeleteGoal,
                accounts = accounts,
                onMoveMoney = onMoveGoalMoney
            )
        } else if (shownSection == PlanSection.BUDGETS) {
            BudgetsContent(
                overallBudgetStatus = overallBudgetStatus,
                categoryBudgetStatuses = categoryBudgetStatuses,
                tileRows = tileRows,
                settings = settings,
                navBottom = navBottom,
                accounts = accounts,
                onOpenAccounts = { showAccounts = true },
                onNewAccount = { editingAccount = com.dime.tracker.data.Account(name = "") },
                onMoveMoney = { movingMoney = true },
                onOpenNewBudget = ::openNewBudget,
                onEditBudget = { budget ->
                    editingBudget = budget
                    showBudgetDialog = true
                }
            )
        } else {
            DebtsContent(
                allDebts = debts,
                filteredDebts = filteredDebts,
                debtSummary = debtSummary,
                selectedFilter = debtFilter,
                onSelectFilter = { debtFilter = it },
                settings = settings,
                todayEpoch = todayEpoch,
                navBottom = navBottom,
                onOpenNewDebt = ::openNewDebt,
                onEditDebt = { debt ->
                    editingDebt = debt
                    showDebtEditor = true
                },
                onRecordPayment = { debt, full ->
                    paymentTargetDebt = debt
                    paymentPrefillFull = full
                },
                onReopenDebt = { reopening = it }
            )
        }
        }
    }

    if (showAccounts) {
        AccountsSheet(
            accounts = accounts,
            transfers = transfers,
            settings = settings,
            savedInGoals = goals.sumOf { it.savedAmount },
            netDebtPosition = debtSummary.netPosition,
            onDismiss = { showAccounts = false },
            onEdit = { editingAccount = it },
            onMoveMoney = { movingMoney = true },
            onUndoTransfer = onUndoTransfer
        )
    }

    // After the sheet, so they open over it.
    if (movingMoney) {
        TransferDialog(
            accounts,
            currency.symbol,
            money = { DimeAnalytics.formatCurrency(it, currency) },
            onDismiss = { movingMoney = false }
        ) { from, to, amount ->
            onMoveMoney(from.id, to.id, amount)
            movingMoney = false
            // Back to the page, where the confirmation and its Undo show.
            showAccounts = false
        }
    }

    editingAccount?.let { account ->
        AccountEditor(
            initial = account,
            currencySymbol = currency.symbol,
            customTypes = accounts.map { it.type }.filter { it.source == null },
            onDismiss = { editingAccount = null },
            onSave = { onSaveAccount(it); editingAccount = null },
            onDelete = if (account.id != 0L) ({ onDeleteAccount(account.id); editingAccount = null }) else null
        )
    }

    if (showBudgetDialog && editingBudget != null) {
        BudgetEditorDialog(
            initial = editingBudget!!,
            expenseCategories = expenseCategories,
            existingBudgets = allBudgets,
            currencySymbol = currency.symbol,
            startWeekOnMonday = settings.startWeekOnMonday,
            onCreateCategory = onCreateCategory,
            onDismiss = { showBudgetDialog = false },
            onSave = { updated ->
                onSaveBudget(updated)
                showBudgetDialog = false
            },
            onDelete = if (editingBudget!!.id != 0L) {
                {
                    onDeleteBudget(editingBudget!!.id)
                    showBudgetDialog = false
                }
            } else null
        )
    }

    if (showDebtEditor && editingDebt != null) {
        DebtEditorDialog(
            initial = editingDebt!!,
            existingPeople = existingPeople,
            currencySymbol = currency.symbol,
            onDismiss = { showDebtEditor = false },
            onSave = { updated, alsoLog, accountId ->
                onSaveDebt(updated, alsoLog, accountId)
                showDebtEditor = false
            },
            onDelete = if (editingDebt!!.id != 0L) {
                { removeLinked ->
                    onDeleteDebt(editingDebt!!.id, removeLinked)
                    showDebtEditor = false
                }
            } else null
        )
    }

    reopening?.let { debt ->
        DimeAlertDialog(
            onDismissRequest = { reopening = null },
            title = { Text("Reopen This Debt?") },
            text = { Text("The payment that settled it is undone. If it was logged, its entry is removed too.") },
            dismissButton = { DimeTextButton(onClick = { reopening = null }) { Text("Cancel") } },
            confirmButton = { DimeTextButton(onClick = { reopening = null; onReopenDebt(debt) }) { Text("Reopen") } }
        )
    }

    if (paymentTargetDebt != null) {
        RecordDebtPaymentDialog(
            debt = paymentTargetDebt!!,
            prefillFull = paymentPrefillFull,
            currency = currency,
            onDismiss = { paymentTargetDebt = null },
            onConfirm = { amount, alsoLog, accountId ->
                val target = paymentTargetDebt
                paymentTargetDebt = null
                if (target != null) {
                    onRecordDebtPayment(target, amount, alsoLog, accountId)
                }
            }
        )
    }
}

@Composable
private fun BudgetsContent(
    overallBudgetStatus: BudgetStatus?,
    categoryBudgetStatuses: List<BudgetStatus>,
    tileRows: List<List<BudgetStatus>>,
    settings: AppSettings,
    navBottom: androidx.compose.ui.unit.Dp,
    accounts: List<com.dime.tracker.data.Account>,
    onOpenAccounts: () -> Unit,
    onNewAccount: () -> Unit,
    onMoveMoney: () -> Unit,
    onOpenNewBudget: () -> Unit,
    onEditBudget: (Budget) -> Unit
) {
    val currency = settings.currency

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = com.dime.tracker.ui.dime.tabBarClearance()
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "accounts", contentType = "accounts") {
            // Twice the space between budgets, so the accounts read as their own group.
            Box(Modifier.padding(bottom = 12.dp)) {
                AccountsCard(accounts, settings, onOpen = onOpenAccounts, onNewAccount = onNewAccount, onMoveMoney = onMoveMoney)
            }
        }

        if (overallBudgetStatus == null && categoryBudgetStatuses.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    DimeEmptyState(
                        iconRes = R.drawable.ic_dime_budget,
                        title = stringResource(R.string.budgets_empty_title),
                        actionLabel = "Create Budget",
                        onAction = onOpenNewBudget
                    )
                }
            }
        }

        if (overallBudgetStatus != null) {
            item(key = "overall_budget", contentType = "overall_budget") {
                val diffParts = DimeAnalytics.splitCurrency(
                    amount = abs(overallBudgetStatus.remaining),
                    currency = currency
                )
                val meterColor = if (overallBudgetStatus.isOverBudget) {
                    BaryaTheme.colors.budgetRed
                } else {
                    BaryaTheme.colors.darkBackground
                }

                DimeInsightsCard(
                    onClick = { onEditBudget(overallBudgetStatus.budget) },
                    padding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Overall",
                            style = appFont(17, FontWeight.SemiBold),
                            color = BaryaTheme.colors.primaryText,
                            modifier = Modifier.semantics { heading() }
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (overallBudgetStatus.daysRemainingInPeriod == 1) "Last day" else "${overallBudgetStatus.daysRemainingInPeriod} days left",
                                style = appFont(15, FontWeight.Medium),
                                color = BaryaTheme.colors.subtitleText
                            )
                            if (overallBudgetStatus.isOverBudget) {
                                BudgetOverBadge()
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DimeDualAmountText(
                            parts = diffParts,
                            style = appFont(34, FontWeight.SemiBold),
                            digitColor = if (overallBudgetStatus.isOverBudget) {
                                BaryaTheme.colors.budgetRed
                            } else {
                                BaryaTheme.colors.primaryText
                            }
                        )
                        Text(
                            text = if (overallBudgetStatus.isOverBudget) "over" else "left",
                            style = appFont(17, FontWeight.Medium),
                            color = BaryaTheme.colors.subtitleText,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    DimeBudgetMeter(
                        progressRatio = overallBudgetStatus.progressRatio,
                        fillColor = meterColor,
                        elapsedRatio = overallBudgetStatus.elapsedPeriodRatio,
                        height = 14.dp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    val safeStr = DimeAnalytics.formatCurrency(
                        overallBudgetStatus.dailySafeAllowance,
                        currency
                    )
                    val spentStr = DimeAnalytics.formatCurrency(
                        overallBudgetStatus.spent,
                        currency
                    )
                    val limitStr = DimeAnalytics.formatCurrency(
                        overallBudgetStatus.limit,
                        currency
                    )
                    Text("$spentStr spent of $limitStr", style = appFont(15, FontWeight.Medium), color = BaryaTheme.colors.subtitleText)
                    // On the last day, what's left is the day's.
                    if (!overallBudgetStatus.isOverBudget && overallBudgetStatus.daysRemainingInPeriod > 1) Text(
                        "$safeStr a day for ${overallBudgetStatus.daysRemainingInPeriod} days",
                        style = appFont(15, FontWeight.Medium),
                        color = BaryaTheme.colors.subtitleText,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }

        items(
            count = tileRows.size,
            key = { idx -> "row_${tileRows[idx].joinToString("_") { it.budget.id.toString() }}" },
            contentType = { "budget_row" }
        ) { rowIndex ->
            val pair = tileRows[rowIndex]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { status ->
                    BudgetCategoryTile(
                        status = status,
                        settings = settings,
                        onClick = { onEditBudget(status.budget) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DebtsContent(
    allDebts: List<Debt>,
    filteredDebts: List<Debt>,
    debtSummary: DebtSummary,
    selectedFilter: DebtFilter,
    onSelectFilter: (DebtFilter) -> Unit,
    settings: AppSettings,
    todayEpoch: Long,
    navBottom: androidx.compose.ui.unit.Dp,
    onOpenNewDebt: (DebtDirection) -> Unit,
    onEditDebt: (Debt) -> Unit,
    onRecordPayment: (Debt, Boolean) -> Unit,
    onReopenDebt: (Debt) -> Unit
) {
    val currency = settings.currency

    if (allDebts.isEmpty()) {
        com.dime.tracker.ui.components.PlanEmptyBox {
            DimeEmptyState(
                iconRes = R.drawable.ic_sf_debt,
                title = stringResource(R.string.debts_empty_title),
                actionLabel = "They Owe Me",
                onAction = { onOpenNewDebt(DebtDirection.OWED_TO_ME) },
                secondaryActionLabel = "I Owe",
                onSecondaryAction = { onOpenNewDebt(DebtDirection.I_OWE) }
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = com.dime.tracker.ui.dime.tabBarClearance()
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "debt_summary_card", contentType = "debt_summary") {
            val netParts = DimeAnalytics.splitCurrency(
                amount = debtSummary.netPosition,
                currency = currency,
                signed = abs(debtSummary.netPosition) > 0.005
            )
            val netDigitColor = when {
                debtSummary.netPosition > 0.005 -> BaryaTheme.colors.incomeGreen
                debtSummary.netPosition < -0.005 -> BaryaTheme.colors.alertRed
                else -> BaryaTheme.colors.primaryText
            }

            DimeInsightsCard(padding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Net Debt Position",
                        style = appFont(15, FontWeight.Medium),
                        color = BaryaTheme.colors.subtitleText,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = "${debtSummary.activeCount} active",
                        style = appFont(15, FontWeight.Medium),
                        color = BaryaTheme.colors.subtitleText
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                DimeDualAmountText(
                    parts = netParts,
                    style = appFont(34, FontWeight.SemiBold),
                    digitColor = netDigitColor
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BaryaTheme.colors.glassTint,
                        border = if (selectedFilter == DebtFilter.OWED_TO_ME) androidx.compose.foundation.BorderStroke(1.5.dp, BaryaTheme.colors.primaryText.copy(alpha = 0.6f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button) { onSelectFilter(DebtFilter.OWED_TO_ME) }
                            .semantics { selected = selectedFilter == DebtFilter.OWED_TO_ME }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                            Text(
                                text = "They Owe Me",
                                style = appFont(15, FontWeight.Medium),
                                color = BaryaTheme.colors.subtitleText
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = DimeAnalytics.formatCurrency(
                                    amount = debtSummary.totalOwedToMe,
                                    currency = currency
                                ),
                                style = appFont(17, FontWeight.SemiBold),
                                color = BaryaTheme.colors.incomeGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BaryaTheme.colors.glassTint,
                        border = if (selectedFilter == DebtFilter.I_OWE) androidx.compose.foundation.BorderStroke(1.5.dp, BaryaTheme.colors.primaryText.copy(alpha = 0.6f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button) { onSelectFilter(DebtFilter.I_OWE) }
                            .semantics { selected = selectedFilter == DebtFilter.I_OWE }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                            Text(
                                text = "I Owe",
                                style = appFont(15, FontWeight.Medium),
                                color = BaryaTheme.colors.subtitleText
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = DimeAnalytics.formatCurrency(
                                    amount = debtSummary.totalIOwe,
                                    currency = currency
                                ),
                                style = appFont(17, FontWeight.SemiBold),
                                color = BaryaTheme.colors.alertRed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // The boxes above choose whose debts are listed; the settled ones are a tap away.
        val showsSettled = selectedFilter == DebtFilter.SETTLED
        if (showsSettled || debtSummary.settledCount > 0) item(key = "debt_settled_link", contentType = "debt_settled_link") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(selectedFilter.label, style = appFont(15, FontWeight.SemiBold), color = BaryaTheme.colors.subtitleText)
                Text(
                    if (showsSettled) "Show active" else "Settled (${debtSummary.settledCount})",
                    style = appFont(15, FontWeight.SemiBold),
                    color = BaryaTheme.colors.primaryText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button) { onSelectFilter(if (showsSettled) DebtFilter.OWED_TO_ME else DebtFilter.SETTLED) }
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                )
            }
        }

        if (filteredDebts.isEmpty()) {
            item(key = "debt_filter_empty", contentType = "empty") {
                val emptyMsg = when (selectedFilter) {
                    DebtFilter.OWED_TO_ME -> "Nobody owes you right now"
                    DebtFilter.I_OWE -> "You don't owe anyone right now"
                    DebtFilter.SETTLED -> "No settled debts yet"
                }
                DimeEmptyState(
                    iconRes = R.drawable.ic_sf_debt,
                    title = emptyMsg,
                    actionLabel = if (selectedFilter != DebtFilter.SETTLED) {
                        if (selectedFilter == DebtFilter.I_OWE) "Log What I Owe" else "Log Debt"
                    } else null,
                    onAction = if (selectedFilter != DebtFilter.SETTLED) {
                        {
                            val dir = if (selectedFilter == DebtFilter.I_OWE) {
                                DebtDirection.I_OWE
                            } else {
                                DebtDirection.OWED_TO_ME
                            }
                            onOpenNewDebt(dir)
                        }
                    } else null
                )
            }
        } else {
            items(
                items = filteredDebts,
                key = { "debt_${it.id}" },
                contentType = { "debt_card" }
            ) { debt ->
                Box(Modifier.animateItem()) {
                DebtItemCard(
                    debt = debt,
                    settings = settings,
                    todayEpoch = todayEpoch,
                    onClick = { onEditDebt(debt) },
                    onRecordPayment = { onRecordPayment(debt, false) },
                    onSettleFull = { onRecordPayment(debt, true) },
                    onReopen = { onReopenDebt(debt) }
                )
                }
            }
        }
    }
}

@Composable
private fun DebtItemCard(
    debt: Debt,
    settings: AppSettings,
    todayEpoch: Long,
    onClick: () -> Unit,
    onRecordPayment: () -> Unit,
    onSettleFull: () -> Unit,
    onReopen: () -> Unit
) {
    val currency = settings.currency
    val isOwedToMe = debt.direction == DebtDirection.OWED_TO_ME
    val accentColor = if (isOwedToMe) BaryaTheme.colors.incomeGreen else BaryaTheme.colors.alertRed
    val overdue = debt.isOverdue(todayEpoch)

    val dueText = remember(debt.dueEpochDay, debt.isSettled, todayEpoch) {
        val due = debt.dueEpochDay ?: return@remember null
        val formatted = LocalDate.ofEpochDay(due).format(DEBT_SHORT_DATE_FMT)
        when {
            debt.isSettled -> "Due $formatted"
            due < todayEpoch -> "Overdue · $formatted"
            due == todayEpoch -> "Due Today"
            else -> "Due $formatted"
        }
    }

    DimeInsightsCard(
        onClick = onClick,
        padding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CategoryEmojiTile(
                emoji = debt.emoji,
                colorHex = debt.colorHex,
                size = 44.dp
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = debt.personName,
                        style = appFont(17, FontWeight.SemiBold),
                        color = BaryaTheme.colors.primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.extraSmall)
                            .background(accentColor.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = debt.direction.badgeLabel,
                            style = appFont(13, FontWeight.SemiBold),
                            color = accentColor
                        )
                    }
                }

                val subtitleParts = buildList {
                    if (debt.note.isNotBlank()) add(debt.note)
                    if (dueText != null) add(dueText)
                }
                if (subtitleParts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitleParts.joinToString(" · "),
                        style = appFont(15, FontWeight.Medium),
                        color = if (overdue) BaryaTheme.colors.alertRed else BaryaTheme.colors.subtitleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(horizontalAlignment = Alignment.End) {
                if (debt.isSettled || debt.remainingAmount <= 0.005) {
                    Text(
                        text = "Settled",
                        style = appFont(17, FontWeight.SemiBold),
                        color = BaryaTheme.colors.incomeGreen
                    )
                    Text(
                        text = DimeAnalytics.formatCurrency(debt.totalAmount, currency),
                        style = appFont(15, FontWeight.Medium),
                        color = BaryaTheme.colors.subtitleText
                    )
                } else {
                    Text(
                        text = DimeAnalytics.formatCurrency(debt.remainingAmount, currency),
                        style = appFont(17, FontWeight.SemiBold),
                        color = accentColor
                    )
                    Text(
                        text = "of ${DimeAnalytics.formatCurrency(debt.totalAmount, currency)}",
                        style = appFont(15, FontWeight.Medium),
                        color = BaryaTheme.colors.subtitleText
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        DimeBudgetMeter(
            progressRatio = debt.progressRatio,
            fillColor = if (debt.isSettled) BaryaTheme.colors.incomeGreen else Color(debt.colorHex),
            elapsedRatio = null,
            height = 14.dp
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val paidStr = DimeAnalytics.formatCurrency(
                amount = if (debt.isSettled) debt.totalAmount else debt.paidAmount,
                currency = currency
            )
            Text(
                text = if (debt.isSettled) {
                    "Paid in full"
                } else if (debt.paidAmount > 0.005) {
                    "$paidStr paid so far"
                } else {
                    "No payments yet"
                },
                style = appFont(15, FontWeight.Medium),
                color = BaryaTheme.colors.subtitleText,
                maxLines = 2,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (debt.isSettled || debt.remainingAmount <= 0.005) {
                    CardChip("Reopen", BaryaTheme.colors.glassTint, BaryaTheme.colors.primaryText, onReopen)
                } else {
                    CardChip("Pay Part", BaryaTheme.colors.glassTint, BaryaTheme.colors.primaryText, onRecordPayment)
                    CardChip("Settle", BaryaTheme.colors.darkBackground, BaryaTheme.colors.lightIcon, onSettleFull)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DebtEditorDialog(
    initial: Debt,
    existingPeople: List<String>,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (Debt, Boolean, Long?) -> Unit,
    onDelete: ((Boolean) -> Unit)?
) {
    val colors = BaryaTheme.colors
    val isNew = initial.id == 0L

    var direction by remember(initial) { mutableStateOf(initial.direction) }
    var personName by remember(initial) { mutableStateOf(initial.personName) }
    var note by remember(initial) { mutableStateOf(initial.note) }
    var emoji by remember(initial) { mutableStateOf(initial.emoji) }
    var colorHex by remember(initial) { mutableLongStateOf(initial.colorHex) }
    var dueEpochDay by remember(initial) { mutableStateOf(initial.dueEpochDay) }
    var totalAmountText by remember(initial) {
        mutableStateOf(
            if (initial.totalAmount <= 0.0) "" else DimeAnalytics.amountInputText(initial.totalAmount)
        )
    }
    var paidAmountText by remember(initial) {
        mutableStateOf(
            if (initial.paidAmount <= 0.0) "" else DimeAnalytics.amountInputText(initial.paidAmount)
        )
    }
    var alsoLogTransaction by remember { mutableStateOf(false) }
    val debtAccounts = LocalPlanAccounts.current
    var accountId by remember { mutableStateOf(debtAccounts.firstOrNull()?.id) }
    var showDueDatePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val parsedTotal = DimeAnalytics.parseAmountInput(totalAmountText) ?: 0.0
    val parsedPaid = (DimeAnalytics.parseAmountInput(paidAmountText) ?: 0.0).coerceIn(0.0, parsedTotal.coerceAtLeast(0.0))
    val paidDelta = if (isNew) 0.0 else DimeAnalytics.roundToCents(parsedPaid - initial.paidAmount)
    val selectedAccount = debtAccounts.firstOrNull { it.id == accountId }
    val lendingOverdraft = isNew && direction == DebtDirection.OWED_TO_ME &&
        selectedAccount != null && selectedAccount.type.source != com.dime.tracker.model.MoneySource.CREDIT_CARD &&
        parsedTotal > selectedAccount.balance + 0.005
    val canSave = personName.trim().isNotEmpty() && parsedTotal > 0.0

    DimeAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.primaryBackground,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = if (isNew) "Log Debt" else "Edit Debt",
                color = colors.primaryText
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = com.dime.tracker.ui.dime.FormSpacing
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    com.dime.tracker.ui.dime.GlassSegmentedPicker(direction, DebtDirection.entries.map { it to it.label }, { direction = it })
                }

                com.dime.tracker.ui.dime.AmountField("Total Amount", totalAmountText, currencySymbol, { totalAmountText = it })

                com.dime.tracker.ui.dime.FormCard {
                    com.dime.tracker.ui.dime.TextRow(
                        if (direction == DebtDirection.OWED_TO_ME) "Who Owes You" else "Who You Owe",
                        personName, { if (it.length <= 50) personName = it }, "Name"
                    )
                    if (isNew && existingPeople.isNotEmpty() && existingPeople.none { it.equals(personName, ignoreCase = true) }) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            existingPeople.forEach { person -> DimeChoicePill(label = person, isSelected = false, onClick = { personName = person }) }
                        }
                    }
                    com.dime.tracker.ui.dime.FormDivider()
                    com.dime.tracker.ui.dime.TextRow(
                        "What For", note, { if (it.length <= 80) note = it }, "Optional",
                        keyboardOptions = KeyboardOptions(imeAction = if (isNew) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Next)
                    )
                    if (!isNew) {
                        com.dime.tracker.ui.dime.FormDivider()
                        com.dime.tracker.ui.dime.TextRow(
                            "Already Paid ($currencySymbol)", paidAmountText, { if (DimeAnalytics.isAmountInput(it)) paidAmountText = it }, "0",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                        )
                    }
                }

                com.dime.tracker.ui.dime.FormCard {
                    if (isNew && debtAccounts.isNotEmpty()) {
                        DebtAccountPicker(if (direction == DebtDirection.OWED_TO_ME) "Lent From" else "Received Into", debtAccounts, accountId) { accountId = it }
                        com.dime.tracker.ui.dime.FormDivider()
                    } else if (!isNew && debtAccounts.isNotEmpty() && kotlin.math.abs(paidDelta) > 0.005) {
                        val label = when {
                            paidDelta > 0.0 && direction == DebtDirection.OWED_TO_ME -> "Received Into"
                            paidDelta > 0.0 -> "Paid From"
                            direction == DebtDirection.OWED_TO_ME -> "Take Back From"
                            else -> "Put Back Into"
                        }
                        DebtAccountPicker(label, debtAccounts, accountId) { accountId = it }
                        com.dime.tracker.ui.dime.FormDivider()
                    }
                    com.dime.tracker.ui.dime.DateRow("Due Date", dueEpochDay?.let(LocalDate::ofEpochDay), onClick = { showDueDatePicker = true }, onClear = { dueEpochDay = null })
                    com.dime.tracker.ui.dime.FormDivider()
                    com.dime.tracker.ui.dime.EmojiRow(emoji, DimeColorPalette.debtEmojis) { emoji = it }
                }
                if (lendingOverdraft) {
                    com.dime.tracker.ui.dime.FormNote(
                        "This will bring ${selectedAccount?.name.orEmpty()} below ${currencySymbol}0.",
                        error = true
                    )
                }

                if (isNew && debtAccounts.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.primaryText.copy(alpha = 0.06f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { alsoLogTransaction = !alsoLogTransaction }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Also log in Transactions",
                                    style = appFont(15, FontWeight.SemiBold),
                                    color = colors.primaryText
                                )
                                Text(
                                    text = if (direction == DebtDirection.OWED_TO_ME) {
                                        "Records cash lent out as an Expense"
                                    } else {
                                        "Records cash borrowed as Income"
                                    },
                                    style = appFont(15, FontWeight.Medium),
                                    color = colors.subtitleText
                                )
                            }
                            DimeSwitch(
                                checked = alsoLogTransaction,
                                onCheckedChange = { alsoLogTransaction = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = colors.switchGreen
                                )
                            )
                        }
                    }
                }

                if (onDelete != null) {
                    DimeTextButton(onClick = { confirmDelete = true }) { Text("Delete Debt", color = colors.alertRed) }
                }
            }
        },
        confirmButton = {
            DimeTextButton(
                enabled = canSave,
                onClick = {
                    val isNowSettled = !isNew && (parsedTotal - parsedPaid) <= 0.005
                    onSave(
                        initial.copy(
                            personName = personName.trim(),
                            note = note.trim(),
                            emoji = emoji,
                            colorHex = colorHex,
                            totalAmount = parsedTotal,
                            paidAmount = if (isNew) 0.0 else if (isNowSettled) parsedTotal else parsedPaid,
                            direction = direction,
                            dueEpochDay = dueEpochDay,
                            isSettled = isNowSettled,
                            // Settled here: reopening goes back to what was paid before this edit settled it.
                            paidBeforeSettle = when {
                                !isNowSettled -> null
                                initial.isSettled -> initial.paidBeforeSettle
                                else -> initial.paidAmount
                            }
                        ),
                        alsoLogTransaction || (isNew && accountId != null) || (!isNew && kotlin.math.abs(paidDelta) > 0.005 && accountId != null),
                        accountId
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            DimeTextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.primaryText)
            }
        }
    )

    if (confirmDelete && onDelete != null) {
        var removeLinked by remember { mutableStateOf(!initial.isSettled) }
        com.dime.tracker.ui.dime.DeleteDialog(
            title = "Delete Debt?",
            message = "This can't be undone.",
            onDismiss = { confirmDelete = false },
            onDelete = { onDelete(removeLinked) },
            extra = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.primaryText.copy(alpha = 0.06f))
                        .clickable { removeLinked = !removeLinked }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        "Also undo linked Log entries & account changes",
                        style = appFont(15, FontWeight.Medium),
                        color = colors.primaryText,
                        modifier = Modifier.weight(1f).padding(end = 12.dp)
                    )
                    DimeSwitch(
                        checked = removeLinked,
                        onCheckedChange = { removeLinked = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = colors.switchGreen
                        )
                    )
                }
            }
        )
    }

    if (showDueDatePicker) {
        val baseEpoch = dueEpochDay ?: LocalDate.now().plusDays(7).toEpochDay()
        val initialMillis = LocalDate.ofEpochDay(baseEpoch)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DimeDatePickerDialog(
            onDismissRequest = { showDueDatePicker = false },
            confirmButton = {
                DimeTextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            dueEpochDay = picked.toEpochDay()
                        }
                        showDueDatePicker = false
                    }
                ) {
                    Text("Select")
                }
            },
            dismissButton = {
                DimeTextButton(onClick = { showDueDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DimeDatePicker(state = pickerState)
        }
    }
}

@Composable
private fun RecordDebtPaymentDialog(
    debt: Debt,
    prefillFull: Boolean,
    currency: CurrencyOption,
    onDismiss: () -> Unit,
    onConfirm: (Double, Boolean, Long?) -> Unit
) {
    val debtAccounts = LocalPlanAccounts.current
    var accountId by remember { mutableStateOf(debtAccounts.firstOrNull()?.id) }
    val colors = BaryaTheme.colors
    val remaining = debt.remainingAmount

    var amountText by remember(debt, prefillFull) {
        mutableStateOf(if (prefillFull) DimeAnalytics.amountInputText(remaining) else "")
    }
    var alsoLogTransaction by remember { mutableStateOf(false) }

    val parsed = DimeAnalytics.parseAmountInput(amountText) ?: 0.0
    val valid = parsed > 0.0

    DimeAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.primaryBackground,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = if (prefillFull) "Settle Debt" else "Record Payment",
                color = colors.primaryText
            )
        },
        text = {
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                val remFormatted = DimeAnalytics.formatCurrency(remaining, currency)
                Text(
                    text = "${debt.personName} · $remFormatted remaining",
                    style = appFont(15, FontWeight.Medium).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                    color = colors.subtitleText,
                    modifier = Modifier.fillMaxWidth()
                )

                com.dime.tracker.ui.dime.AmountField("Payment Amount", amountText, currency.symbol, { amountText = it })

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    val half = kotlin.math.round(remaining * 50.0) / 100.0
                    if (half > 0.0) {
                        DimeChoicePill(
                            label = "50%",
                            isSelected = abs(parsed - half) < 0.01,
                            onClick = { amountText = DimeAnalytics.amountInputText(half) }
                        )
                    }
                    DimeChoicePill(
                        label = "Full ($remFormatted)",
                        isSelected = abs(parsed - remaining) < 0.01,
                        onClick = { amountText = DimeAnalytics.amountInputText(remaining) }
                    )
                }

                if (debtAccounts.isNotEmpty()) DebtAccountPicker(if (debt.direction == DebtDirection.OWED_TO_ME) "Received Into" else "Paid From", debtAccounts, accountId) { accountId = it }
                else Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.primaryText.copy(alpha = 0.06f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { alsoLogTransaction = !alsoLogTransaction }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Also log in Transactions",
                                style = appFont(15, FontWeight.SemiBold),
                                color = colors.primaryText
                            )
                            Text(
                                text = if (debt.direction == DebtDirection.OWED_TO_ME) {
                                    "Logs repayment received as Income"
                                } else {
                                    "Logs your debt repayment as Expense"
                                },
                                style = appFont(15, FontWeight.Medium),
                                color = colors.subtitleText
                            )
                        }
                        DimeSwitch(
                            checked = alsoLogTransaction,
                            onCheckedChange = { alsoLogTransaction = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = colors.switchGreen
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            DimeTextButton(
                enabled = valid,
                onClick = { onConfirm(parsed.coerceAtMost(remaining), alsoLogTransaction || accountId != null, accountId) }
            ) {
                Text(if (parsed >= remaining - 0.005) "Mark Settled" else "Record")
            }
        },
        dismissButton = {
            DimeTextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.primaryText)
            }
        }
    )
}

@Composable
private fun BudgetCategoryTile(
    status: BudgetStatus,
    settings: AppSettings,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cat = status.category
    val catColor = Color(cat?.colorHex ?: DimeColorPalette.categoryColors.first())
    val meterColor = if (status.isOverBudget) BaryaTheme.colors.budgetRed else catColor
    val diffParts = DimeAnalytics.splitCurrency(
        amount = abs(status.remaining),
        currency = settings.currency
    )
    val limitStr = DimeAnalytics.formatCurrency(
        amount = status.limit,
        currency = settings.currency
    )

    DimeInsightsCard(
        modifier = modifier.semantics(mergeDescendants = true) {},
        onClick = onClick,
        padding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = cat?.emoji ?: "📌",
                style = appFont(17, FontWeight.Medium)
            )
            Text(
                text = cat?.name ?: "Category",
                style = appFont(17, FontWeight.SemiBold),
                color = BaryaTheme.colors.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (status.isOverBudget) {
                BudgetOverBadge()
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        DimeDualAmountText(
            parts = diffParts,
            style = appFont(28, FontWeight.SemiBold),
            digitColor = if (status.isOverBudget) BaryaTheme.colors.budgetRed else BaryaTheme.colors.primaryText
        )

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = if (status.isOverBudget) "over $limitStr" else "left of $limitStr",
            style = appFont(15, FontWeight.Medium),
            color = BaryaTheme.colors.subtitleText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(12.dp))

        DimeBudgetMeter(
            progressRatio = status.progressRatio,
            fillColor = meterColor,
            elapsedRatio = status.elapsedPeriodRatio,
            height = 14.dp
        )

    }
}

@Composable
private fun BudgetOverBadge() {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(BaryaTheme.colors.budgetRed.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "!",
            style = appFont(13, FontWeight.SemiBold),
            color = BaryaTheme.colors.budgetRed
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BudgetEditorDialog(
    initial: Budget,
    expenseCategories: List<Category>,
    existingBudgets: List<Budget>,
    currencySymbol: String,
    startWeekOnMonday: Boolean,
    onCreateCategory: (Category, (Long) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (Budget) -> Unit,
    onDelete: (() -> Unit)?
) {
    val colors = BaryaTheme.colors
    var selectedCategoryId by remember(initial) { mutableStateOf(initial.categoryId) }
    var period by remember(initial) { mutableStateOf(initial.period) }
    var cycleAnchor by remember(initial) { mutableStateOf(initial.cycleAnchor) }
    var source by remember(initial) { mutableStateOf(initial.source) }
    val planAccounts = LocalPlanAccounts.current
    var sourceAccountId by remember(initial) { mutableStateOf(initial.sourceAccountId?.takeIf { id -> planAccounts.any { it.id == id } }) }
    var confirmDelete by remember { mutableStateOf(false) }
    var newCategory by remember { mutableStateOf(false) }

    val takenCategoryIds = remember(existingBudgets, initial.id) {
        existingBudgets
            .filter { it.id != initial.id }
            .mapNotNull { it.categoryId }
            .toSet()
    }
    val hasOverallBudget = remember(existingBudgets, initial.id) {
        existingBudgets.any { it.id != initial.id && it.categoryId == null }
    }
    val categoryConflict = (selectedCategoryId == null && hasOverallBudget) ||
        (selectedCategoryId != null && selectedCategoryId in takenCategoryIds)
    var takenCategoryHint by remember { mutableStateOf(false) }

    val defaultWeeklyStart = if (startWeekOnMonday) DayOfWeek.MONDAY.value else DayOfWeek.SUNDAY.value
    val defaultWeeklyEnd = if (startWeekOnMonday) DayOfWeek.SUNDAY.value else DayOfWeek.SATURDAY.value

    var weeklyDay by remember(initial, startWeekOnMonday) {
        val initWeek = if (initial.period == BudgetPeriod.WEEKLY && initial.cycleDay != null) {
            initial.cycleDay.coerceIn(1, 7)
        } else if (initial.cycleAnchor == BudgetCycleAnchor.ENDS_ON) {
            defaultWeeklyEnd
        } else {
            defaultWeeklyStart
        }
        androidx.compose.runtime.mutableIntStateOf(initWeek)
    }

    var monthlyDay by remember(initial) {
        val initMonth = if (initial.period == BudgetPeriod.MONTHLY && initial.cycleDay != null) {
            initial.cycleDay.coerceIn(1, 31)
        } else if (initial.cycleAnchor == BudgetCycleAnchor.ENDS_ON) {
            31
        } else {
            1
        }
        androidx.compose.runtime.mutableIntStateOf(initMonth)
    }

    var amountText by remember(initial) {
        mutableStateOf(
            if (initial.id == 0L) {
                ""
            } else {
                DimeAnalytics.amountInputText(initial.limitAmount)
            }
        )
    }

    val today = remember { LocalDate.now() }
    var customStart by remember(initial) {
        mutableStateOf(
            if (initial.period == BudgetPeriod.CUSTOM && initial.customStartEpochDay != null) {
                LocalDate.ofEpochDay(initial.customStartEpochDay)
            } else {
                today
            }
        )
    }
    var customEnd by remember(initial) {
        val days = if (initial.period == BudgetPeriod.CUSTOM) (initial.cycleDay ?: 30) else 30
        mutableStateOf(customStart.plusDays(days.coerceAtLeast(1).toLong() - 1))
    }
    /** 0 = picking the custom start date, 1 = the end date, null = no picker open. */
    var pickingCustomDate by remember { mutableStateOf<Int?>(null) }
    val customLengthDays = (ChronoUnit.DAYS.between(customStart, customEnd) + 1).toInt().coerceAtLeast(1)

    val activeCycleDay = when (period) {
        BudgetPeriod.WEEKLY -> weeklyDay
        BudgetPeriod.MONTHLY -> monthlyDay
        BudgetPeriod.CUSTOM -> customLengthDays
        BudgetPeriod.DAILY, BudgetPeriod.YEARLY -> null
    }
    val previewCycle = remember(period, cycleAnchor, activeCycleDay, today, startWeekOnMonday, customStart) {
        DimeAnalytics.budgetCycleRange(
            period = period,
            cycleAnchor = cycleAnchor,
            cycleDay = activeCycleDay,
            referenceDate = today,
            startWeekOnMonday = startWeekOnMonday,
            customStartEpochDay = customStart.toEpochDay()
        )
    }
    val previewRangeLabel = remember(previewCycle) {
        DimeAnalytics.formatCycleRange(previewCycle.first, previewCycle.second)
    }
    val previewDaysLeft = remember(previewCycle, today) {
        max(1, ChronoUnit.DAYS.between(today, previewCycle.second).toInt() + 1)
    }

    val orderedWeekdays = remember(startWeekOnMonday) {
        if (startWeekOnMonday) {
            DayOfWeek.entries
        } else {
            listOf(
                DayOfWeek.SUNDAY,
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
                DayOfWeek.SATURDAY
            )
        }
    }

    val parsedAmount = DimeAnalytics.parseAmountInput(amountText) ?: 0.0
    val canSave = parsedAmount > 0.0 && !categoryConflict

    pickingCustomDate?.let { which ->
        val current = if (which == 0) customStart else customEnd
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = current.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DimeDatePickerDialog(
            onDismissRequest = { pickingCustomDate = null },
            confirmButton = {
                DimeTextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        if (which == 0) {
                            // Keep the same length when moving the start date.
                            val length = ChronoUnit.DAYS.between(customStart, customEnd)
                            customStart = picked
                            customEnd = picked.plusDays(length)
                        } else {
                            customEnd = if (picked.isBefore(customStart)) customStart else picked
                        }
                    }
                    pickingCustomDate = null
                }) { Text("Select") }
            },
            dismissButton = {
                DimeTextButton(onClick = { pickingCustomDate = null }) { Text("Cancel") }
            }
        ) {
            DimeDatePicker(state = pickerState, startWeekOnMonday = startWeekOnMonday)
        }
    }

    DimeAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.primaryBackground,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = if (initial.id == 0L) "New Budget" else "Edit Budget",
                color = colors.primaryText
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = com.dime.tracker.ui.dime.FormSpacing
            ) {
                com.dime.tracker.ui.dime.AmountField(
                    "Budget Limit", amountText, currencySymbol, { amountText = it },
                    error = "Enter an amount greater than 0".takeIf { amountText.isNotEmpty() && parsedAmount <= 0.0 },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                )

                val pickedCategory = expenseCategories.firstOrNull { it.id == selectedCategoryId }
                com.dime.tracker.ui.dime.FormCard {
                    com.dime.tracker.ui.dime.DropdownRow("Category", pickedCategory?.let { "${it.emoji} ${it.name}" } ?: "Overall") { close ->
                        com.dime.tracker.ui.dime.GlassPopoverRow("Overall", selected = selectedCategoryId == null, onClick = {
                            close()
                            takenCategoryHint = hasOverallBudget
                            if (!hasOverallBudget) selectedCategoryId = null
                        })
                        expenseCategories.filter { it.type == TransactionType.EXPENSE }.forEach { cat ->
                            com.dime.tracker.ui.dime.GlassPopoverRow("${cat.emoji} ${cat.name}", selected = selectedCategoryId == cat.id, onClick = {
                                close()
                                takenCategoryHint = cat.id in takenCategoryIds
                                if (!takenCategoryHint) selectedCategoryId = cat.id
                            })
                        }
                        com.dime.tracker.ui.dime.GlassPopoverRow(
                            "New Category",
                            onClick = { close(); newCategory = true },
                            icon = { com.dime.tracker.ui.dime.PopoverIcon(R.drawable.ic_sf_plus) }
                        )
                    }
                    if (planAccounts.isNotEmpty()) {
                        com.dime.tracker.ui.dime.FormDivider()
                        com.dime.tracker.ui.dime.AccountDropdown(
                            "Account", planAccounts, sourceAccountId, none = "All Accounts"
                        ) { sourceAccountId = it }
                    }
                }
                if (categoryConflict || takenCategoryHint) com.dime.tracker.ui.dime.FormNote("A budget already exists for that selection. Edit it instead.", error = true)

                val cycles = period == BudgetPeriod.WEEKLY || period == BudgetPeriod.MONTHLY
                com.dime.tracker.ui.dime.FormCard {
                    com.dime.tracker.ui.dime.DropdownRow("Time Frame", period.label) { close ->
                        BudgetPeriod.entries.forEach { p ->
                            com.dime.tracker.ui.dime.GlassPopoverRow(p.label, selected = p == period, onClick = { close(); period = p })
                        }
                    }
                    if (cycles) {
                        com.dime.tracker.ui.dime.FormDivider()
                        com.dime.tracker.ui.dime.DropdownRow("Cycle", cycleAnchor.label) { close ->
                            BudgetCycleAnchor.entries.forEach { a ->
                                com.dime.tracker.ui.dime.GlassPopoverRow(a.label, selected = a == cycleAnchor, onClick = { close(); cycleAnchor = a })
                            }
                        }
                        com.dime.tracker.ui.dime.FormDivider()
                    }
                    if (period == BudgetPeriod.WEEKLY) {
                        fun name(day: DayOfWeek) = day.getDisplayName(JavaTextStyle.FULL, Locale.US)
                        com.dime.tracker.ui.dime.DropdownRow("Day", name(DayOfWeek.of(weeklyDay.coerceIn(1, 7)))) { close ->
                            orderedWeekdays.forEach { d ->
                                com.dime.tracker.ui.dime.GlassPopoverRow(name(d), selected = d.value == weeklyDay, onClick = { close(); weeklyDay = d.value })
                            }
                        }
                    } else if (period == BudgetPeriod.MONTHLY) {
                        com.dime.tracker.ui.dime.DropdownRow("Day", "The ${DimeAnalytics.formatOrdinalDay(monthlyDay)}") { close ->
                            com.dime.tracker.ui.dime.MonthDayGrid(monthlyDay) { close(); monthlyDay = it }
                        }
                    } else if (period == BudgetPeriod.CUSTOM) {
                        com.dime.tracker.ui.dime.FormDivider()
                        com.dime.tracker.ui.dime.DateRow("Start", customStart, onClick = { pickingCustomDate = 0 })
                        com.dime.tracker.ui.dime.FormDivider()
                        com.dime.tracker.ui.dime.DateRow("End", customEnd, onClick = { pickingCustomDate = 1 })
                    }
                }
                com.dime.tracker.ui.dime.FormNote(
                    buildString {
                        append("Now: $previewRangeLabel · $previewDaysLeft ${if (previewDaysLeft == 1) "day" else "days"} left.")
                        if (period == BudgetPeriod.CUSTOM) append(" Then a new $customLengthDays-day cycle starts.")
                        if (period == BudgetPeriod.MONTHLY && monthlyDay >= 29) append(" Shorter months use their last day.")
                        if (cycles && cycleAnchor != initial.cycleAnchor) append(" Changing the cycle changes which dates count.")
                    }
                )

                if (onDelete != null) {
                    DimeTextButton(onClick = { confirmDelete = true }) { Text("Delete Budget", color = colors.alertRed) }
                }
            }
        },
        confirmButton = {
            DimeTextButton(
                enabled = canSave,
                onClick = {
                    onSave(
                        initial.copy(
                            source = planAccounts.firstOrNull { it.id == sourceAccountId }?.type?.source ?: source,
                            sourceAccountId = sourceAccountId,
                            categoryId = selectedCategoryId,
                            limitAmount = parsedAmount,
                            period = period,
                            cycleAnchor = cycleAnchor,
                            cycleDay = activeCycleDay,
                            customStartEpochDay = if (period == BudgetPeriod.CUSTOM) {
                                customStart.toEpochDay()
                            } else null
                        )
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            DimeTextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.primaryText)
            }
        }
    )

    if (confirmDelete && onDelete != null) {
        com.dime.tracker.ui.dime.DeleteDialog("Delete Budget?", "This can't be undone.", onDismiss = { confirmDelete = false }, onDelete = onDelete)
    }

    if (newCategory) NewCategoryDialog(
        initialType = TransactionType.EXPENSE,
        onDismiss = { newCategory = false },
        onSave = { created ->
            newCategory = false
            onCreateCategory(created) { id ->
                // Budgets are for spending, so an income category made here isn't picked.
                if (created.type == TransactionType.EXPENSE) {
                    takenCategoryHint = false
                    selectedCategoryId = id
                }
            }
        }
    )
}

/** The user's accounts, for showing and picking where a budget's money comes from. */
internal val LocalPlanAccounts = androidx.compose.runtime.staticCompositionLocalOf<List<com.dime.tracker.data.Account>> { emptyList() }

/**
 * A debt or goal card's action ("Settle", "Add Money"): a small pill that still takes a full 48dp touch target,
 * kept clear of its neighbours.
 */
@Composable
internal fun CardChip(label: String, background: Color, content: Color, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = background,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Text(
            text = label,
            style = appFont(15, FontWeight.SemiBold),
            color = content,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

/**
 * Which account a debt's money leaves or lands in; picking one logs it there. "Don't Log" records only the
 * debt, for money that moved before the accounts' balances were set (logging it would count it twice).
 */
@Composable
private fun DebtAccountPicker(label: String, accounts: List<com.dime.tracker.data.Account>, selected: Long?, onSelect: (Long?) -> Unit) {
    com.dime.tracker.ui.dime.AccountDropdown(label, accounts, selected, none = "Don't Log", onSelect = onSelect)
}
