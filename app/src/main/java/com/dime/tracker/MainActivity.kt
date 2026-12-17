package com.dime.tracker

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.togetherWith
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
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.dime.tracker.data.SettingsStore
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.LaunchShortcutAction
import com.dime.tracker.model.PinHasher
import com.dime.tracker.model.TransactionType
import com.dime.tracker.reminders.BaryaReminderScheduler
import com.dime.tracker.ui.components.dimePressableScale
import com.dime.tracker.ui.dime.tabBarBottomPadding
import com.dime.tracker.ui.screens.AddTransactionSheet
import com.dime.tracker.ui.screens.BudgetsScreen
import com.dime.tracker.ui.screens.InsightsScreen
import com.dime.tracker.ui.screens.LogScreen
import com.dime.tracker.ui.screens.SettingsScreen
import com.dime.tracker.ui.theme.BaryaTheme
import com.dime.tracker.ui.theme.DimeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.max

private enum class BaryaTab(
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val contentDescRes: Int
) {
    LOG(R.drawable.tab_log, R.string.tab_log),
    INSIGHTS(R.drawable.tab_insights, R.string.tab_insights),
    PLAN(R.drawable.tab_budget, R.string.tab_plan),
    SETTINGS(R.drawable.tab_settings, R.string.tab_settings)
}

/**
 * FragmentActivity (a ComponentActivity) so BiometricPrompt can attach. Owns the app-lock
 * state: locked on cold start and again after [AppSettings.autoLockSeconds] in background.
 */
class MainActivity : FragmentActivity() {

    private val viewModel: DimeViewModel by viewModels()
    private val pendingShortcut = mutableStateOf<LaunchShortcutAction?>(null)
    private val locked = mutableStateOf(true)
    private var backgroundedAtElapsed = 0L
    private var suppressNextAutoLock = false

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(newBase)
        com.dime.tracker.ui.fitScreenOverride(newBase)?.let(::applyOverrideConfiguration)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra("seed", false) == true) viewModel.loadSampleData()
        requestHighRefreshRateDisplayMode()
        enableEdgeToEdge()
        // Rotation keeps the unlocked state; process death after auto-lock timeout re-locks.
        val settings = viewModel.uiState.value.settings
        val hasPin = settings.hasPasscode
        val wasLocked = savedInstanceState?.getBoolean(STATE_LOCKED, hasPin) ?: hasPin
        val prefs = SettingsStore.prefs(applicationContext)
        val bgAt = prefs.getLong(SettingsStore.KEY_BACKGROUNDED_AT, 0L)
        val pickerGraceUntil = prefs.getLong(SettingsStore.KEY_PICKER_GRACE_UNTIL, 0L)
        val now = System.currentTimeMillis()
        val withinPickerGrace = pickerGraceUntil > 0L && now in bgAt..pickerGraceUntil
        val timedOutAfterDeath = hasPin && savedInstanceState != null && !wasLocked &&
            bgAt > 0L && !withinPickerGrace &&
            (now < bgAt || (now - bgAt) >= settings.autoLockSeconds * 1000L)
        locked.value = wasLocked || timedOutAfterDeath
        hideInRecents(hasPin)
        if (savedInstanceState == null) {
            pendingShortcut.value = consumeShortcut(intent)
            lifecycleScope.launch(Dispatchers.IO) {
                // Re-arm reminders / midnight rollover (e.g. after an update); repository init refreshes widgets.
                runCatching { BaryaReminderScheduler.ensureAllScheduled(applicationContext) }
            }
        } else {
            pendingShortcut.value = LaunchShortcutAction.fromNameOrNull(
                savedInstanceState.getString(STATE_SHORTCUT)
            )
        }
        setContent {
            BaryaAppRoute(
                viewModel = viewModel,
                locked = locked.value,
                onUnlocked = { locked.value = false },
                onSuppressNextAutoLock = { suppressNextAutoLock = true },
                biometricAvailable = isBiometricAvailable(),
                onRequestBiometric = { showBiometricPrompt(R.string.biometric_title, R.string.biometric_negative) { locked.value = false } },
                onConfirmBiometric = { onSuccess -> showBiometricPrompt(R.string.biometric_setup_title, android.R.string.cancel, onSuccess) },
                pendingShortcut = pendingShortcut.value,
                onShortcutConsumed = { pendingShortcut.value = null }
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_LOCKED, locked.value)
        pendingShortcut.value?.let { outState.putString(STATE_SHORTCUT, it.name) }
    }

    override fun onStart() {
        super.onStart()
        SettingsStore.prefs(applicationContext).edit()
            .remove(SettingsStore.KEY_BACKGROUNDED_AT)
            .remove(SettingsStore.KEY_PICKER_GRACE_UNTIL)
            .apply()
        if (backgroundedAtElapsed > 0L) {
            val away = SystemClock.elapsedRealtime() - backgroundedAtElapsed
            val settings = viewModel.uiState.value.settings
            // Choosing where a backup goes doesn't lock the app, unless it was left there.
            val picking = suppressNextAutoLock && away < FILE_PICKER_GRACE_MS
            if (settings.hasPasscode && !picking && away >= settings.autoLockSeconds * 1000L) {
                locked.value = true
            }
            backgroundedAtElapsed = 0L
        }
        suppressNextAutoLock = false
        viewModel.refreshDate()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            val now = System.currentTimeMillis()
            backgroundedAtElapsed = SystemClock.elapsedRealtime()
            val editor = SettingsStore.prefs(applicationContext).edit()
                .putLong(SettingsStore.KEY_BACKGROUNDED_AT, now)
            if (suppressNextAutoLock) {
                editor.putLong(SettingsStore.KEY_PICKER_GRACE_UNTIL, now + FILE_PICKER_GRACE_MS)
            } else {
                editor.remove(SettingsStore.KEY_PICKER_GRACE_UNTIL)
                // Swap launcher alias off the main thread, and never while a SAF file picker is active.
                val themeMode = viewModel.uiState.value.settings.themeMode
                lifecycleScope.launch(Dispatchers.IO) {
                    AppIconSwitcher.apply(applicationContext, themeMode)
                }
            }
            editor.apply()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeShortcut(intent)?.let { pendingShortcut.value = it }
    }

    private fun consumeShortcut(source: Intent?): LaunchShortcutAction? {
        val action = LaunchShortcutAction.fromNameOrNull(
            source?.getStringExtra(LaunchShortcutAction.EXTRA_KEY)
        )
        source?.removeExtra(LaunchShortcutAction.EXTRA_KEY)
        return action
    }

    /** With a PIN set, the app's picture in the recent apps list is blank. */
    fun hideInRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!hide)
        // Older versions can only hide it along with blocking screenshots.
        else if (hide) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun isBiometricAvailable(): Boolean =
        BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    private fun showBiometricPrompt(@StringRes title: Int, @StringRes negative: Int, onSuccess: () -> Unit) {
        if (!isBiometricAvailable()) return
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    SettingsStore.prefs(this@MainActivity).edit()
                        .putInt(SettingsStore.KEY_PIN_FAILED_ATTEMPTS, 0)
                        .putLong(SettingsStore.KEY_PIN_LOCKOUT_UNTIL, 0L)
                        .apply()
                    onSuccess()
                }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(title))
                .setNegativeButtonText(getString(negative))
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .build()
        )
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

    private companion object {
        const val STATE_LOCKED = "barya_locked"
        const val STATE_SHORTCUT = "barya_pending_shortcut"
        const val FILE_PICKER_GRACE_MS = 3 * 60_000L
    }
}

@Composable
private fun BaryaAppRoute(
    viewModel: DimeViewModel,
    locked: Boolean,
    onUnlocked: () -> Unit,
    onSuppressNextAutoLock: () -> Unit,
    biometricAvailable: Boolean,
    onRequestBiometric: () -> Unit,
    /** Asks for the fingerprint or face, without touching the lock. */
    onConfirmBiometric: (onSuccess: () -> Unit) -> Unit,
    pendingShortcut: LaunchShortcutAction?,
    onShortcutConsumed: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val welcomeContext = LocalContext.current
    var welcome by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.dime.tracker.ui.screens.WelcomeGate.takeFirstLaunch(welcomeContext) }) welcome = true
        // Debug builds: `--ez welcome true` shows the first launch again, for testing.
        if ((welcomeContext.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 && (welcomeContext as? android.app.Activity)?.intent?.getBooleanExtra("welcome", false) == true) welcome = true
    }

    LaunchedEffect(uiState.settings.hasPasscode) {
        (welcomeContext as? MainActivity)?.hideInRecents(uiState.settings.hasPasscode)
        if (!uiState.settings.hasPasscode) onUnlocked()
    }

    DimeTheme(
        themeMode = uiState.settings.themeMode,
        appFont = uiState.settings.appFont
    ) {
        BaryaAppScreen(
            uiState = uiState,
            viewModel = viewModel,
            locked = locked,
            onUnlocked = onUnlocked,
            onSuppressNextAutoLock = onSuppressNextAutoLock,
            biometricAvailable = biometricAvailable,
            onRequestBiometric = onRequestBiometric,
            pendingShortcut = pendingShortcut,
            onShortcutConsumed = onShortcutConsumed
        )
        // The first launch shows the welcome over the app, as Dime does.
        if (welcome) com.dime.tracker.ui.screens.WelcomeScreen(
            themeMode = uiState.settings.themeMode,
            currencySymbol = uiState.settings.currency.symbol,
            currency = uiState.settings.currency,
            biometricAvailable = biometricAvailable,
            onConfirmBiometric = onConfirmBiometric,
            onUpdateSettings = viewModel::updateSettings,
            onSaveBudget = viewModel::saveStartingSetup,
            onFinish = { welcome = false }
        )
    }
}

@Composable
private fun BaryaAppScreen(
    uiState: BaryaUiState,
    viewModel: DimeViewModel,
    locked: Boolean,
    onUnlocked: () -> Unit,
    onSuppressNextAutoLock: () -> Unit,
    biometricAvailable: Boolean,
    onRequestBiometric: () -> Unit,
    pendingShortcut: LaunchShortcutAction?,
    onShortcutConsumed: () -> Unit
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val undoText = stringResource(R.string.undo)
    var activeTab by rememberSaveable { mutableStateOf(BaryaTab.LOG) }
    var showTransactionSheet by rememberSaveable { mutableStateOf(false) }
    var newTransactionType by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    // Saved by id so an edit survives rotation as an edit (not a new transaction).
    var editingTransactionId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editingTransaction = editingTransactionId?.let { uiState.transactionsById[it] }
    var openNewBudgetSignal by remember { mutableIntStateOf(0) }

    val requiresLock = uiState.settings.hasPasscode && locked
    val lastBackupAt by viewModel.lastBackupAt.collectAsStateWithLifecycle()
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.snackbarMessages.collect { message ->
                snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
            }
        }
    }

    // ---- Storage Access Framework launchers (backup / restore / spreadsheet)
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) viewModel.exportBackupToUri(uri)
    }
    val spreadsheetLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) viewModel.exportCsvToUri(uri)
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.restoreBackupFromUri(uri)
    }

    // Handle widget / notification / shortcut actions (after unlock if required)
    LaunchedEffect(pendingShortcut, requiresLock) {
        val action = pendingShortcut ?: return@LaunchedEffect
        if (requiresLock) return@LaunchedEffect
        when (action) {
            LaunchShortcutAction.OPEN_LOG -> activeTab = BaryaTab.LOG
            LaunchShortcutAction.OPEN_INSIGHTS -> activeTab = BaryaTab.INSIGHTS
            LaunchShortcutAction.OPEN_BUDGETS -> activeTab = BaryaTab.PLAN
            LaunchShortcutAction.OPEN_SETTINGS -> activeTab = BaryaTab.SETTINGS
            LaunchShortcutAction.NEW_BUDGET -> {
                activeTab = BaryaTab.PLAN
                openNewBudgetSignal++
            }
            LaunchShortcutAction.ADD_EXPENSE -> {
                editingTransactionId = null
                newTransactionType = TransactionType.EXPENSE
                showTransactionSheet = true
            }
            LaunchShortcutAction.ADD_INCOME -> {
                editingTransactionId = null
                newTransactionType = TransactionType.INCOME
                showTransactionSheet = true
            }
        }
        onShortcutConsumed()
    }

    if (requiresLock) {
        PasscodeLockScreen(
            storedHash = uiState.settings.passcode,
            biometricEnabled = uiState.settings.biometricUnlock && biometricAvailable,
            onRequestBiometric = onRequestBiometric,
            onUnlocked = onUnlocked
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

        androidx.compose.animation.AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220, delayMillis = 30)) +
                    androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(260), initialScale = 0.985f))
                    .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(110)))
            },
            label = "tab"
        ) { shownTab ->
        when (shownTab) {
            BaryaTab.LOG -> LogScreen(
                transactions = uiState.transactions,
                transactionsById = uiState.transactionsById,
                categories = uiState.categories,
                categoriesById = uiState.categoriesById,
                selectedPeriod = uiState.selectedPeriod,
                onSelectPeriod = viewModel::selectPeriod,
                settings = uiState.settings,
                onSelectSummaryMode = viewModel::selectLogSummaryMode,
                transfers = viewModel.transfers.collectAsStateWithLifecycle().value,
                accounts = accounts,
                onUndoTransfer = { viewModel.deleteTransfer(it.id) },
                onAddClick = {
                    editingTransactionId = null
                    newTransactionType = TransactionType.EXPENSE
                    showTransactionSheet = true
                },
                onEditTransaction = { tx ->
                    editingTransactionId = tx.id
                    showTransactionSheet = true
                },
                today = uiState.today,
                modifier = pageModifier
            )

            BaryaTab.INSIGHTS -> InsightsScreen(
                transactions = uiState.transactions,
                categoriesById = uiState.categoriesById,
                selectedPeriod = uiState.selectedPeriod,
                onSelectPeriod = viewModel::selectPeriod,
                settings = uiState.settings,
                onEditTransaction = { tx ->
                    editingTransactionId = tx.id
                    showTransactionSheet = true
                },
                today = uiState.today,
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
                goals = viewModel.goals.collectAsStateWithLifecycle().value,
                goalMoves = viewModel.goalMoves.collectAsStateWithLifecycle().value,
                onSaveGoal = viewModel::saveGoal,
                onDeleteGoal = viewModel::deleteGoal,
                onMoveGoalMoney = viewModel::moveGoalMoney,
                accounts = accounts,
                onSaveAccount = viewModel::saveAccount,
                onDeleteAccount = viewModel::deleteAccount,
                transfers = viewModel.transfers.collectAsStateWithLifecycle().value,
                onMoveMoney = { fromId, toId, amount ->
                    viewModel.moveMoney(fromId, toId, amount) { transfer ->
                        val moved = DimeAnalytics.formatCurrency(transfer.amount, uiState.settings.currency)
                        val toName = accounts.firstOrNull { it.id == transfer.toAccountId }?.name
                        scope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = if (toName != null) "Moved $moved to $toName" else "Moved $moved",
                                actionLabel = undoText,
                                duration = SnackbarDuration.Long
                            )
                            if (result == SnackbarResult.ActionPerformed) viewModel.deleteTransfer(transfer.id)
                        }
                    }
                },
                onUndoTransfer = { viewModel.deleteTransfer(it.id) },
                onCreateCategory = viewModel::addCategory,
                openNewBudgetSignal = openNewBudgetSignal,
                onConsumeNewBudgetSignal = { openNewBudgetSignal = 0 },
                today = uiState.today,
                modifier = pageModifier
            )

            BaryaTab.SETTINGS -> SettingsScreen(
                settings = uiState.settings,
                categories = uiState.categories,
                transactionCount = uiState.transactions.size,
                onUpdateSettings = { updater -> viewModel.updateSettings(updater) },
                onAddCategory = { viewModel.addCategory(it) },
                onUpdateCategory = viewModel::updateCategory,
                onDeleteCategory = viewModel::deleteCategory,
                onResetAllData = viewModel::clearAllData,
                modifier = pageModifier,
                biometricAvailable = biometricAvailable,
                onExportBackup = {
                    onSuppressNextAutoLock()
                    backupLauncher.launch("barya-backup-${LocalDate.now()}.json")
                },
                lastBackupAt = lastBackupAt,
                onExportSpreadsheet = {
                    onSuppressNextAutoLock()
                    spreadsheetLauncher.launch("barya-${LocalDate.now()}.csv")
                },
                onRestoreBackup = {
                    onSuppressNextAutoLock()
                    restoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                }
            )
        }
        }

        DimeCustomTabBar(
            selectedTab = activeTab,
            hapticsEnabled = uiState.settings.hapticsEnabled,
            onSelectTab = { activeTab = it },
            onQuickAdd = {
                editingTransactionId = null
                newTransactionType = TransactionType.EXPENSE
                showTransactionSheet = true
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 76.dp)
        )
    }

    // Wait for the edited row to load (after rotation) instead of opening an empty "new" sheet.
    if (showTransactionSheet && (editingTransactionId == null || editingTransaction != null)) {
        val deletedMsg = stringResource(R.string.transaction_deleted)
        val undoLabel = stringResource(R.string.undo)
        AddTransactionSheet(
            editingTransaction = editingTransaction,
            initialType = newTransactionType,
            allTransactions = uiState.transactions,
            categories = uiState.categories,
            settings = uiState.settings,
            onDismiss = {
                showTransactionSheet = false
                editingTransactionId = null
            },
            onSave = viewModel::saveTransaction,
            onStopRepeating = viewModel::stopRepeating,
            accounts = accounts,
            onDelete = { id ->
                val deleted = uiState.transactionsById[id]
                viewModel.deleteTransaction(id)
                if (deleted != null) {
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = deletedMsg,
                            actionLabel = undoLabel,
                            duration = SnackbarDuration.Long
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.restoreTransaction(deleted)
                    }
                }
            },
            onCreateCategory = viewModel::addCategory
        )
    }
}

/** The tab bar as the theme preview draws it: on Log, and doing nothing. */
@Composable
internal fun PreviewTabBar(modifier: Modifier = Modifier) =
    DimeCustomTabBar(BaryaTab.LOG, hapticsEnabled = false, onSelectTab = {}, onQuickAdd = {}, modifier = modifier, bottomPadding = 19.dp)

/**
 * Dime's `CustomTabBar` (adapted from rafsoh/dimeApp, home/CustomTabBar.kt): Log, Insights, a capsule add
 * button, Plan, Settings, over a fade to the background.
 */
@Composable
private fun DimeCustomTabBar(
    selectedTab: BaryaTab,
    hapticsEnabled: Boolean,
    onSelectTab: (BaryaTab) -> Unit,
    onQuickAdd: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: androidx.compose.ui.unit.Dp = tabBarBottomPadding()
) {
    val view = LocalView.current
    val bg = BaryaTheme.colors.primaryBackground

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to bg.copy(alpha = 0f),
                    0.45f to bg.copy(alpha = 0.85f),
                    1f to bg
                )
            )
            // Swallows taps so they don't reach the list behind the bar.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 30.dp)
                .padding(horizontal = 15.dp)
                .padding(bottom = bottomPadding)
        ) {
            DimeTabIconButton(BaryaTab.LOG, selectedTab == BaryaTab.LOG, { onSelectTab(BaryaTab.LOG) }, Modifier.weight(1f))
            DimeTabIconButton(BaryaTab.INSIGHTS, selectedTab == BaryaTab.INSIGHTS, { onSelectTab(BaryaTab.INSIGHTS) }, Modifier.weight(1f))

            val addInteraction = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .defaultMinSize(minWidth = 65.dp, minHeight = 48.dp)
                    .clickable(
                        interactionSource = addInteraction,
                        indication = null,
                        role = Role.Button
                    ) {
                        if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onQuickAdd()
                    }
                    .padding(horizontal = 15.dp, vertical = 10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(65.dp)
                        .height(38.dp)
                        .dimePressableScale(addInteraction, pressedScale = 0.93f)
                        .clip(CircleShape)
                        .background(BaryaTheme.colors.darkBackground)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_plus_bold),
                        contentDescription = stringResource(R.string.tab_add),
                        tint = BaryaTheme.colors.lightIcon,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            DimeTabIconButton(BaryaTab.PLAN, selectedTab == BaryaTab.PLAN, { onSelectTab(BaryaTab.PLAN) }, Modifier.weight(1f))
            DimeTabIconButton(BaryaTab.SETTINGS, selectedTab == BaryaTab.SETTINGS, { onSelectTab(BaryaTab.SETTINGS) }, Modifier.weight(1f))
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
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { selected = isSelected }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // The picked tab's icon pops a little and its tint fades in, on a spring.
        val pop by androidx.compose.animation.core.animateFloatAsState(if (isSelected) 1.08f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 500f), label = "tabPop")
        val tint by androidx.compose.animation.animateColorAsState(if (isSelected) BaryaTheme.colors.darkIcon else BaryaTheme.colors.greyIcon, androidx.compose.animation.core.tween(180), label = "tabTint")
        Icon(
            painter = painterResource(tab.iconRes),
            contentDescription = stringResource(tab.contentDescRes),
            tint = tint,
            modifier = Modifier.size(28.dp).graphicsLayer { scaleX = pop; scaleY = pop }
        )
    }
}

private const val MAX_FREE_ATTEMPTS = 5
private const val BASE_LOCKOUT_MS = 30_000L
private const val MAX_LOCKOUT_MS = 15 * 60_000L

/**
 * PIN pad. Verifies against the salted hash; after [MAX_FREE_ATTEMPTS] wrong PINs it locks out
 * for 30s, doubling with each further batch (max 15 min). Counters persist across restarts.
 */
@Composable
private fun PasscodeLockScreen(
    storedHash: String,
    biometricEnabled: Boolean,
    onRequestBiometric: () -> Unit,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { SettingsStore.prefs(context) }
    var entered by remember { mutableStateOf("") }
    var wrongAttempt by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lockoutUntil by remember {
        val stored = prefs.getLong(SettingsStore.KEY_PIN_LOCKOUT_UNTIL, 0L)
        // Clamp against backward clock shifts so a user can never be locked out longer than MAX_LOCKOUT_MS.
        val clamped = stored.coerceAtMost(now + MAX_LOCKOUT_MS)
        if (clamped < stored) prefs.edit().putLong(SettingsStore.KEY_PIN_LOCKOUT_UNTIL, clamped).apply()
        mutableLongStateOf(clamped)
    }
    val lockedOut = lockoutUntil > now
    var biometricPrompted by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(lockoutUntil) {
        while (lockoutUntil > System.currentTimeMillis()) {
            now = System.currentTimeMillis()
            delay(500)
        }
        now = System.currentTimeMillis()
    }

    LaunchedEffect(biometricEnabled) {
        if (biometricEnabled && !biometricPrompted) {
            biometricPrompted = true
            onRequestBiometric()
        }
    }

    val scope = rememberCoroutineScope()
    // A full PIN is being checked: the keypad waits for the answer.
    var checking by remember { mutableStateOf(false) }

    fun tapDigit(digit: String) {
        if (lockedOut || checking || entered.length >= 4) return
        wrongAttempt = false
        val next = entered + digit
        entered = next
        if (next.length == 4) checking = true else return
        scope.launch {
            // Key stretching makes checking slow on purpose; it runs off the main thread so nothing stutters.
            val correct = withContext(Dispatchers.Default) { PinHasher.verify(next, storedHash) }
            checking = false
            if (correct) {
                prefs.edit()
                    .putInt(SettingsStore.KEY_PIN_FAILED_ATTEMPTS, 0)
                    .putLong(SettingsStore.KEY_PIN_LOCKOUT_UNTIL, 0L)
                    .apply()
                onUnlocked()
            } else {
                val failed = prefs.getInt(SettingsStore.KEY_PIN_FAILED_ATTEMPTS, 0) + 1
                val editor = prefs.edit().putInt(SettingsStore.KEY_PIN_FAILED_ATTEMPTS, failed)
                if (failed >= MAX_FREE_ATTEMPTS && failed % MAX_FREE_ATTEMPTS == 0) {
                    val batch = failed / MAX_FREE_ATTEMPTS - 1
                    val duration = (BASE_LOCKOUT_MS shl batch.coerceAtMost(10)).coerceAtMost(MAX_LOCKOUT_MS)
                    lockoutUntil = System.currentTimeMillis() + duration
                    now = System.currentTimeMillis()
                    editor.putLong(SettingsStore.KEY_PIN_LOCKOUT_UNTIL, lockoutUntil)
                }
                editor.apply()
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                com.dime.tracker.ui.screens.BaryaIcon(72.dp, contentDescription = "Locked")
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = BaryaTheme.colors.primaryText
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when {
                        lockedOut -> stringResource(
                            R.string.lock_locked_out,
                            max(1L, (lockoutUntil - now + 999) / 1000).toInt()
                        )
                        wrongAttempt -> stringResource(R.string.lock_wrong_pin)
                        else -> stringResource(R.string.lock_enter_pin)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (wrongAttempt || lockedOut) BaryaTheme.colors.alertRed else BaryaTheme.colors.subtitleText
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
                if (biometricEnabled) {
                    Spacer(modifier = Modifier.height(12.dp))
                    com.dime.tracker.ui.dime.DimeTextButton(onClick = onRequestBiometric, modifier = Modifier.width(220.dp)) {
                        Text(stringResource(R.string.lock_use_biometric), color = BaryaTheme.colors.primaryText)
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
                                        .clickable(enabled = !lockedOut) {
                                            if (key == "BACK") {
                                                if (!checking && entered.isNotEmpty()) entered = entered.dropLast(1)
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
