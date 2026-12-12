package com.dime.tracker

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.ui.components.dimePressableScale
import com.dime.tracker.ui.screens.AddTransactionSheet
import com.dime.tracker.ui.screens.BudgetsScreen
import com.dime.tracker.ui.screens.InsightsScreen
import com.dime.tracker.ui.screens.LogScreen
import com.dime.tracker.ui.screens.SettingsScreen
import com.dime.tracker.ui.theme.BaryaTheme
import com.dime.tracker.ui.theme.DimeTheme

private enum class BaryaTab(
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val contentDescRes: Int
) {
    LOG(R.drawable.ic_dime_log, R.string.tab_log),
    INSIGHTS(R.drawable.ic_dime_insights, R.string.tab_insights),
    PLAN(R.drawable.ic_dime_budget, R.string.tab_plan),
    SETTINGS(R.drawable.ic_dime_settings, R.string.tab_settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestHighRefreshRateDisplayMode()
        enableEdgeToEdge()
        setContent {
            BaryaAppRoute()
        }
    }

    /**
     * Explicitly requests the highest native-resolution display refresh rate (90Hz / 120Hz / 144Hz)
     * supported by the panel so scrolling and GPU draw-phase animations run at full panel cadence.
     */
    @Suppress("DEPRECATION")
    private fun requestHighRefreshRateDisplayMode() {
        runCatching {
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                windowManager.defaultDisplay
            } ?: return
            val currentMode = activeDisplay.mode ?: return
            val fastestMode = activeDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
                ?: return

            if (fastestMode.modeId != currentMode.modeId) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = fastestMode.modeId
                }
            }
        }
    }
}

@Composable
private fun BaryaAppRoute(
    viewModel: DimeViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    DimeTheme(
        themeMode = uiState.settings.themeMode,
        appFont = uiState.settings.appFont
    ) {
        BaryaAppScreen(
            uiState = uiState,
            viewModel = viewModel
        )
    }
}

@Composable
private fun BaryaAppScreen(
    uiState: BaryaUiState,
    viewModel: DimeViewModel
) {
    val context = LocalContext.current
    var activeTab by rememberSaveable { mutableStateOf(BaryaTab.LOG) }
    var showTransactionSheet by rememberSaveable { mutableStateOf(false) }
    var editingTransaction by remember { mutableStateOf<Transaction?>(null) }
    var sessionUnlocked by rememberSaveable { mutableStateOf(false) }

    val requiresLock = uiState.settings.passcode.length == 4 && !sessionUnlocked

    if (requiresLock) {
        PasscodeLockScreen(
            expectedPin = uiState.settings.passcode,
            onUnlocked = { sessionUnlocked = true }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BaryaTheme.colors.primaryBackground)
    ) {
        val pageModifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()

        val expenseCategories = remember(uiState.categories) {
            uiState.categories.filter { it.type == TransactionType.EXPENSE }
        }

        when (activeTab) {
            BaryaTab.LOG -> LogScreen(
                transactions = uiState.transactions,
                transactionsById = uiState.transactionsById,
                categories = uiState.categories,
                categoriesById = uiState.categoriesById,
                selectedPeriod = uiState.selectedPeriod,
                onSelectPeriod = viewModel::selectPeriod,
                settings = uiState.settings,
                onSelectSummaryMode = viewModel::selectLogSummaryMode,
                onAddClick = {
                    editingTransaction = null
                    showTransactionSheet = true
                },
                onEditTransaction = { tx ->
                    editingTransaction = tx
                    showTransactionSheet = true
                },
                modifier = pageModifier
            )

            BaryaTab.INSIGHTS -> InsightsScreen(
                transactions = uiState.transactions,
                categoriesById = uiState.categoriesById,
                selectedPeriod = uiState.selectedPeriod,
                onSelectPeriod = viewModel::selectPeriod,
                settings = uiState.settings,
                onEditTransaction = { tx ->
                    editingTransaction = tx
                    showTransactionSheet = true
                },
                modifier = pageModifier
            )

            BaryaTab.PLAN -> BudgetsScreen(
                overallBudgetStatus = uiState.overallBudgetStatus,
                categoryBudgetStatuses = uiState.categoryBudgetStatuses,
                expenseCategories = expenseCategories,
                debts = uiState.debts,
                debtSummary = uiState.debtSummary,
                settings = uiState.settings,
                onSaveBudget = viewModel::saveBudget,
                onDeleteBudget = viewModel::deleteBudget,
                onSaveDebt = viewModel::saveDebt,
                onRecordDebtPayment = viewModel::recordDebtPayment,
                onReopenDebt = viewModel::reopenDebt,
                onDeleteDebt = viewModel::deleteDebt,
                modifier = pageModifier
            )

            BaryaTab.SETTINGS -> SettingsScreen(
                settings = uiState.settings,
                categories = uiState.categories,
                transactionCount = uiState.transactions.size,
                debtCount = uiState.debts.size,
                onUpdateSettings = { updater ->
                    viewModel.updateSettings(updater)
                    sessionUnlocked = true
                },
                onAddCategory = { viewModel.addCategory(it) },
                onDeleteCategory = viewModel::deleteCategory,
                onExportCsv = {
                    val csv = viewModel.buildCsvExport()
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(Intent.EXTRA_SUBJECT, "Barya Expense Export")
                        putExtra(Intent.EXTRA_TEXT, csv)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Export Barya CSV"))
                },
                onResetAllData = viewModel::clearAllData,
                modifier = pageModifier
            )
        }

        DimeCustomTabBar(
            selectedTab = activeTab,
            hapticsEnabled = uiState.settings.hapticsEnabled,
            onSelectTab = { activeTab = it },
            onQuickAdd = {
                editingTransaction = null
                showTransactionSheet = true
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    if (showTransactionSheet) {
        AddTransactionSheet(
            editingTransaction = editingTransaction,
            allTransactions = uiState.transactions,
            categories = uiState.categories,
            settings = uiState.settings,
            onDismiss = {
                showTransactionSheet = false
                editingTransaction = null
            },
            onSave = viewModel::saveTransaction,
            onDelete = viewModel::deleteTransaction,
            onCreateCategory = viewModel::addCategory
        )
    }
}

@Composable
private fun DimeCustomTabBar(
    selectedTab: BaryaTab,
    hapticsEnabled: Boolean,
    onSelectTab: (BaryaTab) -> Unit,
    onQuickAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val bg = BaryaTheme.colors.primaryBackground

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to bg.copy(alpha = 0.0f),
                        0.38f to bg.copy(alpha = 0.90f),
                        1.0f to bg
                    )
                )
            )
            .padding(top = 20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DimeTabIconButton(
                tab = BaryaTab.LOG,
                isSelected = selectedTab == BaryaTab.LOG,
                onClick = { onSelectTab(BaryaTab.LOG) },
                modifier = Modifier.weight(1f)
            )

            DimeTabIconButton(
                tab = BaryaTab.INSIGHTS,
                isSelected = selectedTab == BaryaTab.INSIGHTS,
                onClick = { onSelectTab(BaryaTab.INSIGHTS) },
                modifier = Modifier.weight(1f)
            )

            val addInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier.padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = BaryaTheme.colors.darkBackground,
                    modifier = Modifier
                        .width(65.dp)
                        .height(38.dp)
                        .dimePressableScale(addInteraction, pressedScale = 0.93f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = addInteraction,
                            indication = LocalIndication.current,
                            role = Role.Button
                        ) {
                            if (hapticsEnabled) {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            }
                            onQuickAdd()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_plus),
                            contentDescription = stringResource(R.string.tab_add),
                            tint = BaryaTheme.colors.lightIcon,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            DimeTabIconButton(
                tab = BaryaTab.PLAN,
                isSelected = selectedTab == BaryaTab.PLAN,
                onClick = { onSelectTab(BaryaTab.PLAN) },
                modifier = Modifier.weight(1f)
            )

            DimeTabIconButton(
                tab = BaryaTab.SETTINGS,
                isSelected = selectedTab == BaryaTab.SETTINGS,
                onClick = { onSelectTab(BaryaTab.SETTINGS) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DimeTabIconButton(
    tab: BaryaTab,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(48.dp)
            .semantics { selected = isSelected }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(tab.iconRes),
            contentDescription = stringResource(tab.contentDescRes),
            tint = if (isSelected) BaryaTheme.colors.darkIcon else BaryaTheme.colors.greyIcon,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
private fun PasscodeLockScreen(
    expectedPin: String,
    onUnlocked: () -> Unit
) {
    var entered by remember { mutableStateOf("") }
    var wrongAttempt by remember { mutableStateOf(false) }

    fun tapDigit(digit: String) {
        if (entered.length >= 4) return
        wrongAttempt = false
        val next = entered + digit
        entered = next
        if (next.length == 4) {
            if (next == expectedPin) {
                onUnlocked()
            } else {
                wrongAttempt = true
                entered = ""
            }
        }
    }

    Surface(
        color = BaryaTheme.colors.primaryBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 28.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = CircleShape,
                    color = BaryaTheme.colors.secondaryBackground,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sf_lock),
                            contentDescription = "Locked",
                            tint = BaryaTheme.colors.primaryText,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = BaryaTheme.colors.primaryText
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (wrongAttempt) "Incorrect PIN. Try again." else "Enter your 4-digit PIN",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (wrongAttempt) BaryaTheme.colors.alertRed else BaryaTheme.colors.subtitleText
                )
                Spacer(modifier = Modifier.height(24.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    repeat(4) { index ->
                        val filled = index < entered.length
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) BaryaTheme.colors.darkBackground
                                    else BaryaTheme.colors.secondaryBackground
                                )
                        )
                    }
                }
            }

            val keys = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("", "0", "BACK")
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                keys.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        row.forEach { key ->
                            if (key.isEmpty()) {
                                Spacer(modifier = Modifier.weight(1f).height(58.dp))
                            } else {
                                Surface(
                                    shape = MaterialTheme.shapes.large,
                                    color = BaryaTheme.colors.secondaryBackground,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(58.dp)
                                        .clip(MaterialTheme.shapes.large)
                                        .clickable {
                                            if (key == "BACK") {
                                                if (entered.isNotEmpty()) entered = entered.dropLast(1)
                                            } else {
                                                tapDigit(key)
                                            }
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (key == "BACK") {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_backspace),
                                                contentDescription = "Backspace",
                                                tint = BaryaTheme.colors.primaryText,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        } else {
                                            Text(
                                                text = key,
                                                style = MaterialTheme.typography.titleLarge,
                                                color = BaryaTheme.colors.primaryText
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
