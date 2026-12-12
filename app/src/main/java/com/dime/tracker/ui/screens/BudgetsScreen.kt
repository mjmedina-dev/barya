package com.dime.tracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.R
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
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
import com.dime.tracker.ui.theme.BaryaTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private enum class PlanSection(val label: String) {
    BUDGETS("Budgets"),
    DEBTS("Debts")
}

private enum class DebtFilter(val label: String) {
    ACTIVE("Active"),
    OWED_TO_ME("They Owe Me"),
    I_OWE("I Owe"),
    SETTLED("Settled")
}

private val DEBT_SHORT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val DEBT_FULL_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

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
    onSaveDebt: (Debt, Boolean) -> Unit,
    onRecordDebtPayment: (Debt, Double, Boolean) -> Unit,
    onReopenDebt: (Debt) -> Unit,
    onDeleteDebt: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeSection by rememberSaveable { mutableStateOf(PlanSection.BUDGETS) }
    var debtFilter by rememberSaveable { mutableStateOf(DebtFilter.ACTIVE) }

    var editingBudget by remember { mutableStateOf<Budget?>(null) }
    var showBudgetDialog by remember { mutableStateOf(false) }

    var editingDebt by remember { mutableStateOf<Debt?>(null) }
    var showDebtEditor by remember { mutableStateOf(false) }

    var paymentTargetDebt by remember { mutableStateOf<Debt?>(null) }
    var paymentPrefillFull by remember { mutableStateOf(false) }

    val currency = settings.currency
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val todayEpoch = remember { LocalDate.now().toEpochDay() }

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
            DebtFilter.ACTIVE -> debts.filter { !it.isSettled && it.remainingAmount > 0.005 }
            DebtFilter.OWED_TO_ME -> debts.filter { it.direction == DebtDirection.OWED_TO_ME }
            DebtFilter.I_OWE -> debts.filter { it.direction == DebtDirection.I_OWE }
            DebtFilter.SETTLED -> debts.filter { it.isSettled || it.remainingAmount <= 0.005 }
        }
    }

    fun openNewBudget() {
        val existingCatIds = categoryBudgetStatuses.mapNotNull { it.budget.categoryId }.toSet()
        val defaultCatId = if (overallBudgetStatus == null) {
            null
        } else {
            expenseCategories.firstOrNull { it.id !in existingCatIds }?.id
                ?: expenseCategories.firstOrNull()?.id
        }
        editingBudget = Budget(
            categoryId = defaultCatId,
            limitAmount = if (defaultCatId == null) 20000.0 else 5000.0,
            period = BudgetPeriod.MONTHLY
        )
        showBudgetDialog = true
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
        // 1:1 Dime Plan Header: Section Switcher (Budgets | Debts) + Quick Add (+)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = BaryaTheme.colors.secondaryBackground
            ) {
                Row(modifier = Modifier.padding(4.dp)) {
                    PlanSection.entries.forEach { section ->
                        val selected = activeSection == section
                        val labelText = if (section == PlanSection.DEBTS && debtSummary.activeCount > 0) {
                            "${section.label} · ${debtSummary.activeCount}"
                        } else {
                            section.label
                        }
                        Box(
                            modifier = Modifier
                                .semantics {
                                    this.selected = selected
                                    if (selected) heading()
                                }
                                .clip(CircleShape)
                                .background(
                                    if (selected) BaryaTheme.colors.primaryBackground
                                    else Color.Transparent
                                )
                                .clickable(role = Role.Tab) { activeSection = section }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = labelText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) BaryaTheme.colors.primaryText else BaryaTheme.colors.subtitleText
                            )
                        }
                    }
                }
            }

            DimeGlassCircleButton(
                iconRes = R.drawable.ic_plus,
                contentDescription = if (activeSection == PlanSection.BUDGETS) "New budget" else "New debt",
                onClick = {
                    if (activeSection == PlanSection.BUDGETS) {
                        openNewBudget()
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

        if (activeSection == PlanSection.BUDGETS) {
            BudgetsContent(
                overallBudgetStatus = overallBudgetStatus,
                categoryBudgetStatuses = categoryBudgetStatuses,
                tileRows = tileRows,
                settings = settings,
                navBottom = navBottom,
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
                onReopenDebt = onReopenDebt
            )
        }
    }

    if (showBudgetDialog && editingBudget != null) {
        BudgetEditorDialog(
            initial = editingBudget!!,
            expenseCategories = expenseCategories,
            currencySymbol = currency.symbol,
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
            onSave = { updated, alsoLog ->
                onSaveDebt(updated, alsoLog)
                showDebtEditor = false
            },
            onDelete = if (editingDebt!!.id != 0L) {
                {
                    onDeleteDebt(editingDebt!!.id)
                    showDebtEditor = false
                }
            } else null
        )
    }

    if (paymentTargetDebt != null) {
        RecordDebtPaymentDialog(
            debt = paymentTargetDebt!!,
            prefillFull = paymentPrefillFull,
            currency = currency,
            showCents = settings.showCents,
            onDismiss = { paymentTargetDebt = null },
            onConfirm = { amount, alsoLog ->
                val target = paymentTargetDebt
                paymentTargetDebt = null
                if (target != null) {
                    onRecordDebtPayment(target, amount, alsoLog)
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
    onOpenNewBudget: () -> Unit,
    onEditBudget: (Budget) -> Unit
) {
    val currency = settings.currency

    if (overallBudgetStatus == null && categoryBudgetStatuses.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = navBottom + 72.dp),
            contentAlignment = Alignment.Center
        ) {
            DimeEmptyState(
                iconRes = R.drawable.ic_dime_budget,
                title = stringResource(R.string.budgets_empty_title),
                actionLabel = "Create Budget",
                onAction = onOpenNewBudget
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
            bottom = navBottom + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (overallBudgetStatus != null) {
            item(key = "overall_budget", contentType = "overall_budget") {
                val diffParts = DimeAnalytics.splitCurrency(
                    amount = abs(overallBudgetStatus.remaining),
                    currency = currency,
                    showCents = settings.showCents,
                    smartOmitZeroCents = true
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
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = BaryaTheme.colors.primaryText,
                            modifier = Modifier.semantics { heading() }
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${overallBudgetStatus.daysRemainingInPeriod}d left · ${overallBudgetStatus.budget.period.label}",
                                style = MaterialTheme.typography.bodyMedium,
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
                            style = MaterialTheme.typography.displaySmall,
                            digitColor = if (overallBudgetStatus.isOverBudget) {
                                BaryaTheme.colors.budgetRed
                            } else {
                                BaryaTheme.colors.primaryText
                            }
                        )
                        Text(
                            text = if (overallBudgetStatus.isOverBudget) "over" else "left",
                            style = MaterialTheme.typography.bodyLarge,
                            color = BaryaTheme.colors.subtitleText,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    DimeBudgetMeter(
                        progressRatio = overallBudgetStatus.progressRatio,
                        fillColor = meterColor,
                        elapsedRatio = overallBudgetStatus.elapsedPeriodRatio,
                        height = 14.dp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    val safeStr = DimeAnalytics.formatCurrency(
                        overallBudgetStatus.dailySafeAllowance,
                        currency,
                        showCents = false
                    )
                    val spentStr = DimeAnalytics.formatCurrency(
                        overallBudgetStatus.spent,
                        currency,
                        settings.showCents
                    )
                    val limitStr = DimeAnalytics.formatCurrency(
                        overallBudgetStatus.limit,
                        currency,
                        showCents = false
                    )
                    Text(
                        text = if (overallBudgetStatus.isOverBudget) {
                            "$spentStr of $limitStr spent"
                        } else {
                            "$safeStr/day · $spentStr of $limitStr spent"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = BaryaTheme.colors.subtitleText
                    )
                }
            }
        }

        items(
            count = tileRows.size,
            key = { idx -> "row_$idx" },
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = navBottom + 72.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DimeEmptyState(
                    iconRes = R.drawable.ic_sf_debt,
                    title = stringResource(R.string.debts_empty_title)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = BaryaTheme.colors.darkBackground,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onOpenNewDebt(DebtDirection.OWED_TO_ME) }
                    ) {
                        Text(
                            text = "+ They Owe Me",
                            style = MaterialTheme.typography.labelLarge,
                            color = BaryaTheme.colors.lightIcon,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = BaryaTheme.colors.secondaryBackground,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onOpenNewDebt(DebtDirection.I_OWE) }
                    ) {
                        Text(
                            text = "+ I Owe",
                            style = MaterialTheme.typography.labelLarge,
                            color = BaryaTheme.colors.primaryText,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = navBottom + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "debt_summary_card", contentType = "debt_summary") {
            val netParts = DimeAnalytics.splitCurrency(
                amount = debtSummary.netPosition,
                currency = currency,
                showCents = settings.showCents,
                signed = abs(debtSummary.netPosition) > 0.005,
                smartOmitZeroCents = true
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
                        style = MaterialTheme.typography.labelLarge,
                        color = BaryaTheme.colors.subtitleText,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = "${debtSummary.activeCount} active · ${debtSummary.settledCount} settled",
                        style = MaterialTheme.typography.labelMedium,
                        color = BaryaTheme.colors.subtitleText
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                DimeDualAmountText(
                    parts = netParts,
                    style = MaterialTheme.typography.displaySmall,
                    digitColor = netDigitColor
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = BaryaTheme.colors.secondaryBackground,
                        modifier = Modifier
                            .weight(1f)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onSelectFilter(DebtFilter.OWED_TO_ME) }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = "They Owe Me",
                                style = MaterialTheme.typography.labelMedium,
                                color = BaryaTheme.colors.subtitleText
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = DimeAnalytics.formatCurrency(
                                    amount = debtSummary.totalOwedToMe,
                                    currency = currency,
                                    showCents = settings.showCents
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = BaryaTheme.colors.incomeGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = BaryaTheme.colors.secondaryBackground,
                        modifier = Modifier
                            .weight(1f)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onSelectFilter(DebtFilter.I_OWE) }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = "I Owe",
                                style = MaterialTheme.typography.labelMedium,
                                color = BaryaTheme.colors.subtitleText
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = DimeAnalytics.formatCurrency(
                                    amount = debtSummary.totalIOwe,
                                    currency = currency,
                                    showCents = settings.showCents
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = BaryaTheme.colors.alertRed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item(key = "debt_filter_row", contentType = "debt_filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DebtFilter.entries.forEach { filter ->
                    DimeChoicePill(
                        label = filter.label,
                        isSelected = selectedFilter == filter,
                        onClick = { onSelectFilter(filter) }
                    )
                }
            }
        }

        if (filteredDebts.isEmpty()) {
            item(key = "debt_filter_empty", contentType = "empty") {
                val emptyMsg = when (selectedFilter) {
                    DebtFilter.ACTIVE -> "No active debts right now"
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
        padding = PaddingValues(15.dp)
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
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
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
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (overdue) BaryaTheme.colors.alertRed else BaryaTheme.colors.subtitleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(horizontalAlignment = Alignment.End) {
                if (debt.isSettled || debt.remainingAmount <= 0.005) {
                    Text(
                        text = "Settled",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = BaryaTheme.colors.incomeGreen
                    )
                    Text(
                        text = DimeAnalytics.formatCurrency(debt.totalAmount, currency, settings.showCents),
                        style = MaterialTheme.typography.labelMedium,
                        color = BaryaTheme.colors.subtitleText
                    )
                } else {
                    Text(
                        text = DimeAnalytics.formatCurrency(debt.remainingAmount, currency, settings.showCents),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                    Text(
                        text = "of ${DimeAnalytics.formatCurrency(debt.totalAmount, currency, showCents = false)}",
                        style = MaterialTheme.typography.labelMedium,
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
            height = 9.dp
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val paidStr = DimeAnalytics.formatCurrency(
                amount = if (debt.isSettled) debt.totalAmount else debt.paidAmount,
                currency = currency,
                showCents = settings.showCents
            )
            Text(
                text = if (debt.isSettled) {
                    "Paid in full"
                } else if (debt.paidAmount > 0.005) {
                    "$paidStr paid so far"
                } else {
                    "No payments yet"
                },
                style = MaterialTheme.typography.labelMedium,
                color = BaryaTheme.colors.subtitleText
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (debt.isSettled || debt.remainingAmount <= 0.005) {
                    Surface(
                        shape = CircleShape,
                        color = BaryaTheme.colors.secondaryBackground,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onReopen)
                    ) {
                        Text(
                            text = "Reopen",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = BaryaTheme.colors.primaryText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    Surface(
                        shape = CircleShape,
                        color = BaryaTheme.colors.secondaryBackground,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onRecordPayment)
                    ) {
                        Text(
                            text = "Pay Part",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = BaryaTheme.colors.primaryText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = BaryaTheme.colors.darkBackground,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onSettleFull)
                    ) {
                        Text(
                            text = "Settle",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = BaryaTheme.colors.lightIcon,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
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
    onSave: (Debt, Boolean) -> Unit,
    onDelete: (() -> Unit)?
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
            if (initial.totalAmount <= 0.0) ""
            else if (initial.totalAmount % 1.0 == 0.0) initial.totalAmount.toLong().toString()
            else "%.2f".format(Locale.US, initial.totalAmount).trimEnd('0').trimEnd('.')
        )
    }
    var paidAmountText by remember(initial) {
        mutableStateOf(
            if (initial.paidAmount <= 0.0) ""
            else if (initial.paidAmount % 1.0 == 0.0) initial.paidAmount.toLong().toString()
            else "%.2f".format(Locale.US, initial.paidAmount).trimEnd('0').trimEnd('.')
        )
    }
    var alsoLogTransaction by remember { mutableStateOf(false) }
    var showDueDatePicker by remember { mutableStateOf(false) }

    val parsedTotal = totalAmountText.toDoubleOrNull() ?: 0.0
    val parsedPaid = (paidAmountText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, parsedTotal.coerceAtLeast(0.0))
    val canSave = personName.trim().isNotEmpty() && parsedTotal > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.primaryBackground,
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = if (isNew) "Log Debt" else "Edit Debt",
                color = colors.primaryText
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Two-way Direction Switcher: Other people's debt vs Your own debt
                Surface(
                    shape = CircleShape,
                    color = colors.secondaryBackground,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(4.dp)) {
                        DebtDirection.entries.forEach { candidate ->
                            val selected = direction == candidate
                            val selTint = if (candidate == DebtDirection.OWED_TO_ME) {
                                colors.incomeGreen
                            } else {
                                colors.alertRed
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (selected) colors.primaryBackground else Color.Transparent)
                                    .clickable { direction = candidate }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = candidate.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) selTint else colors.subtitleText
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = personName,
                    onValueChange = { if (it.length <= 50) personName = it },
                    label = {
                        Text(
                            if (direction == DebtDirection.OWED_TO_ME) "Who owes you?"
                            else "Who do you owe?"
                        )
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                if (existingPeople.isNotEmpty() && isNew) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        existingPeople.forEach { person ->
                            val active = personName.equals(person, ignoreCase = true)
                            DimeChoicePill(
                                label = person,
                                isSelected = active,
                                onClick = { personName = person }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = totalAmountText,
                    onValueChange = { next ->
                        if (next.isEmpty() || next.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            totalAmountText = next
                        }
                    },
                    label = { Text("Total Amount ($currencySymbol)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!isNew) {
                    OutlinedTextField(
                        value = paidAmountText,
                        onValueChange = { next ->
                            if (next.isEmpty() || next.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                paidAmountText = next
                            }
                        },
                        label = { Text("Already Paid ($currencySymbol)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 80) note = it },
                    label = { Text("What for? (Optional)") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                // Optional Due Date Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.secondaryBackground,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showDueDatePicker = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_calendar),
                                contentDescription = null,
                                tint = colors.primaryText,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = dueEpochDay?.let {
                                    "Due ${LocalDate.ofEpochDay(it).format(DEBT_FULL_DATE_FMT)}"
                                } ?: "Set Due Date (Optional)",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primaryText
                            )
                        }
                    }

                    if (dueEpochDay != null) {
                        DimeGlassCircleButton(
                            iconRes = R.drawable.ic_close,
                            contentDescription = "Clear due date",
                            size = 34.dp,
                            iconSize = 14.dp,
                            onClick = { dueEpochDay = null }
                        )
                    }
                }

                Text("Icon & Color", style = MaterialTheme.typography.labelLarge, color = colors.subtitleText)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DimeColorPalette.debtEmojis.forEach { candidate ->
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    if (emoji == candidate) colors.darkBackground
                                    else colors.secondaryBackground
                                )
                                .clickable { emoji = candidate },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = candidate, fontSize = 17.sp)
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DimeColorPalette.categoryColors.take(12).forEach { candidateColor ->
                        val selected = colorHex == candidateColor
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(candidateColor))
                                .then(
                                    if (selected) Modifier.border(2.5.dp, colors.primaryText, CircleShape)
                                    else Modifier
                                )
                                .clickable { colorHex = candidateColor }
                        )
                    }
                }

                if (isNew) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = colors.secondaryBackground,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { alsoLogTransaction = !alsoLogTransaction }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Also log in Transactions",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primaryText
                                )
                                Text(
                                    text = if (direction == DebtDirection.OWED_TO_ME) {
                                        "Records cash lent out as an Expense"
                                    } else {
                                        "Records cash borrowed as Income"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.subtitleText
                                )
                            }
                            Switch(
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
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.align(Alignment.Start)
                    ) {
                        Text("Delete Debt", color = colors.alertRed)
                    }
                }
            }
        },
        confirmButton = {
            Surface(
                shape = CircleShape,
                color = if (canSave) colors.darkBackground else colors.secondaryBackground,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(enabled = canSave) {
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
                                isSettled = isNowSettled
                            ),
                            alsoLogTransaction
                        )
                    }
            ) {
                Text(
                    text = "Save",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (canSave) colors.lightIcon else colors.subtitleText,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.subtitleText)
            }
        }
    )

    if (showDueDatePicker) {
        val baseEpoch = dueEpochDay ?: LocalDate.now().plusDays(7).toEpochDay()
        val initialMillis = LocalDate.ofEpochDay(baseEpoch)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DatePickerDialog(
            onDismissRequest = { showDueDatePicker = false },
            confirmButton = {
                TextButton(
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
                TextButton(onClick = { showDueDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun RecordDebtPaymentDialog(
    debt: Debt,
    prefillFull: Boolean,
    currency: CurrencyOption,
    showCents: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double, Boolean) -> Unit
) {
    val colors = BaryaTheme.colors
    val remaining = debt.remainingAmount

    fun formatInput(value: Double): String {
        return if (value % 1.0 == 0.0) value.toLong().toString()
        else "%.2f".format(Locale.US, value)
    }

    var amountText by remember(debt, prefillFull) {
        mutableStateOf(if (prefillFull) formatInput(remaining) else "")
    }
    var alsoLogTransaction by remember { mutableStateOf(false) }

    val parsed = amountText.toDoubleOrNull() ?: 0.0
    val valid = parsed > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.primaryBackground,
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = if (prefillFull) "Settle Debt" else "Record Payment",
                color = colors.primaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val remFormatted = DimeAnalytics.formatCurrency(remaining, currency, showCents)
                Text(
                    text = "${debt.personName} · $remFormatted remaining",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.subtitleText
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val half = kotlin.math.round(remaining * 50.0) / 100.0
                    if (half > 0.0) {
                        DimeChoicePill(
                            label = "50%",
                            isSelected = abs(parsed - half) < 0.01,
                            onClick = { amountText = formatInput(half) }
                        )
                    }
                    DimeChoicePill(
                        label = "Full ($remFormatted)",
                        isSelected = abs(parsed - remaining) < 0.01,
                        onClick = { amountText = formatInput(remaining) }
                    )
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { next ->
                        if (next.isEmpty() || next.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            amountText = next
                        }
                    },
                    label = { Text("Payment Amount (${currency.symbol})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = colors.secondaryBackground,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { alsoLogTransaction = !alsoLogTransaction }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Also log in Transactions",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primaryText
                            )
                            Text(
                                text = if (debt.direction == DebtDirection.OWED_TO_ME) {
                                    "Logs repayment received as Income"
                                } else {
                                    "Logs your debt repayment as Expense"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.subtitleText
                            )
                        }
                        Switch(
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
            Surface(
                shape = CircleShape,
                color = if (valid) colors.darkBackground else colors.secondaryBackground,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(enabled = valid) {
                        onConfirm(parsed.coerceAtMost(remaining), alsoLogTransaction)
                    }
            ) {
                Text(
                    text = if (parsed >= remaining - 0.005) "Mark Settled" else "Record",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (valid) colors.lightIcon else colors.subtitleText,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.subtitleText)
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
        currency = settings.currency,
        showCents = settings.showCents,
        smartOmitZeroCents = true
    )
    val limitStr = DimeAnalytics.formatCurrency(
        amount = status.limit,
        currency = settings.currency,
        showCents = false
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
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = cat?.name ?: "Category",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = BaryaTheme.colors.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (status.isOverBudget) {
                BudgetOverBadge()
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        DimeDualAmountText(
            parts = diffParts,
            style = MaterialTheme.typography.titleLarge,
            digitColor = if (status.isOverBudget) BaryaTheme.colors.budgetRed else BaryaTheme.colors.primaryText
        )

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = if (status.isOverBudget) "over $limitStr" else "left of $limitStr",
            style = MaterialTheme.typography.bodyMedium,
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
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = BaryaTheme.colors.budgetRed
        )
    }
}

@Composable
private fun BudgetEditorDialog(
    initial: Budget,
    expenseCategories: List<Category>,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (Budget) -> Unit,
    onDelete: (() -> Unit)?
) {
    var selectedCategoryId by remember(initial) { mutableStateOf(initial.categoryId) }
    var period by remember(initial) { mutableStateOf(initial.period) }
    var amountText by remember(initial) {
        mutableStateOf(
            if (initial.limitAmount % 1.0 == 0.0) initial.limitAmount.toLong().toString()
            else initial.limitAmount.toString()
        )
    }

    val parsedAmount = amountText.toDoubleOrNull() ?: 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BaryaTheme.colors.primaryBackground,
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = if (initial.id == 0L) "New Budget" else "Edit Budget",
                color = BaryaTheme.colors.primaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelLarge,
                    color = BaryaTheme.colors.subtitleText
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DimeChoicePill(
                        label = "Overall",
                        isSelected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null }
                    )
                    expenseCategories.filter { it.type == TransactionType.EXPENSE }.forEach { cat ->
                        DimeChoicePill(
                            label = "${cat.emoji} ${cat.name}",
                            isSelected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = cat.id }
                        )
                    }
                }

                Text(
                    text = "Time Frame",
                    style = MaterialTheme.typography.labelLarge,
                    color = BaryaTheme.colors.subtitleText
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BudgetPeriod.entries.forEach { p ->
                        DimeChoicePill(
                            label = p.label,
                            isSelected = period == p,
                            onClick = { period = p }
                        )
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { next ->
                        if (next.isEmpty() || next.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            amountText = next
                        }
                    },
                    label = { Text("Budget Limit ($currencySymbol)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.align(Alignment.Start)
                    ) {
                        Text("Delete Budget", color = BaryaTheme.colors.alertRed)
                    }
                }
            }
        },
        confirmButton = {
            Surface(
                shape = CircleShape,
                color = if (parsedAmount > 0.0) BaryaTheme.colors.darkBackground else BaryaTheme.colors.secondaryBackground,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(enabled = parsedAmount > 0.0) {
                        onSave(
                            initial.copy(
                                categoryId = selectedCategoryId,
                                limitAmount = parsedAmount,
                                period = period
                            )
                        )
                    }
            ) {
                Text(
                    text = "Save",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (parsedAmount > 0.0) BaryaTheme.colors.lightIcon else BaryaTheme.colors.subtitleText,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = BaryaTheme.colors.subtitleText)
            }
        }
    )
}
