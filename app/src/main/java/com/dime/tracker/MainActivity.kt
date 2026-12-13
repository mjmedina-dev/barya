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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.dime.tracker.data.SettingsStore
import com.dime.tracker.model.LaunchShortcutAction
import com.dime.tracker.model.PinHasher
import com.dime.tracker.model.TransactionType
import com.dime.tracker.reminders.BaryaReminderScheduler
import com.dime.tracker.widgets.BaryaWidgetUpdater
import com.dime.tracker.ui.components.dimePressableScale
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
import java.io.File
import java.time.LocalDate
import kotlin.math.max

private enum class BaryaTab(
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val contentDescRes: Int
) {
    LOG(R.drawable.ic_dime_log, R.string.tab_log),
    INSIGHTS(R.drawable.ic_dime_insights, R.string.tab_insights),
    PLAN(R.drawable.ic_dime_budget, R.string.tab_plan),
    SETTINGS(R.drawable.ic_dime_settings, R.string.tab_settings)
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestHighRefreshRateDisplayMode()
        enableEdgeToEdge()
        // Rotation keeps the unlocked state; process death after auto-lock timeout re-locks.
        val settings = viewModel.uiState.value.settings
        val hasPin = settings.hasPasscode
        val wasLocked = savedInstanceState?.getBoolean(STATE_LOCKED, hasPin) ?: hasPin
        val bgAt = SettingsStore.prefs(applicationContext).getLong(SettingsStore.KEY_BACKGROUNDED_AT, 0L)
        val timedOutAfterDeath = hasPin && savedInstanceState != null && !wasLocked &&
            bgAt > 0L && (System.currentTimeMillis() - bgAt) >= settings.autoLockSeconds * 1000L
        locked.value = wasLocked || timedOutAfterDeath
        if (savedInstanceState == null) {
            pendingShortcut.value = consumeShortcut(intent)
            lifecycleScope.launch(Dispatchers.IO) {
                // Re-arm reminders / midnight rollover (e.g. after an update); repository init refreshes widgets.
                runCatching { BaryaReminderScheduler.ensureAllScheduled(applicationContext) }
            }
        }
        setContent {
            BaryaAppRoute(
                viewModel = viewModel,
                locked = locked.value,
                onUnlocked = { locked.value = false },
                onSuppressNextAutoLock = { suppressNextAutoLock = true },
                biometricAvailable = isBiometricAvailable(),
                onRequestBiometric = ::showBiometricPrompt,
                pendingShortcut = pendingShortcut.value,
                onShortcutConsumed = { pendingShortcut.value = null }
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_LOCKED, locked.value)
    }

    override fun onStart() {
        super.onStart()
        SettingsStore.prefs(applicationContext).edit().remove(SettingsStore.KEY_BACKGROUNDED_AT).apply()
        if (suppressNextAutoLock) {
            suppressNextAutoLock = false
            backgroundedAtElapsed = 0L
        } else if (backgroundedAtElapsed > 0L) {
            val away = SystemClock.elapsedRealtime() - backgroundedAtElapsed
            val settings = viewModel.uiState.value.settings
            if (settings.hasPasscode && away >= settings.autoLockSeconds * 1000L) {
                locked.value = true
            }
            backgroundedAtElapsed = 0L
        }
        viewModel.refreshDate()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            backgroundedAtElapsed = SystemClock.elapsedRealtime()
            if (!suppressNextAutoLock) {
                SettingsStore.prefs(applicationContext).edit()
                    .putLong(SettingsStore.KEY_BACKGROUNDED_AT, System.currentTimeMillis())
                    .apply()
            }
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

    private fun isBiometricAvailable(): Boolean =
        BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    private fun showBiometricPrompt() {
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
                    locked.value = false
                }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.biometric_title))
                .setNegativeButtonText(getString(R.string.biometric_negative))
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
    pendingShortcut: LaunchShortcutAction?,
    onShortcutConsumed: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.settings.hasPasscode) {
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var activeTab by rememberSaveable { mutableStateOf(BaryaTab.LOG) }
    var showTransactionSheet by rememberSaveable { mutableStateOf(false) }
    var newTransactionType by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    // Saved by id so an edit survives rotation as an edit (not a new transaction).
    var editingTransactionId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editingTransaction = editingTransactionId?.let { uiState.transactionsById[it] }
    var openNewBudgetSignal by remember { mutableIntStateOf(0) }

    val requiresLock = uiState.settings.hasPasscode && locked

    fun snack(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short) }
    }

    // ---- Storage Access Framework launchers (backup / restore / CSV import)
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching {
                val json = viewModel.buildBackupJson()
                withContext(Dispatchers.IO) {
                    val out = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: context.contentResolver.openOutputStream(uri, "w")!!
                    out.use { it.write(json.toByteArray()) }
                }
            }
            snack(if (result.isSuccess) "Backup saved" else "Backup failed: ${result.exceptionOrNull()?.message}")
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                }
                viewModel.restoreBackupJson(text)
            }
            snack(
                result.fold(
                    onSuccess = { count -> "Restored $count transactions" },
                    onFailure = { "Restore failed: ${it.message}" }
                )
            )
        }
    }
    val csvImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                }
                viewModel.importCsv(text)
            }
            snack(
                result.fold(
                    onSuccess = { s ->
                        buildString {
                            append("Imported ${s.imported} transactions")
                            if (s.createdCategories > 0) append(", ${s.createdCategories} new categories")
                            if (s.skipped > 0) append(" · ${s.skipped} rows skipped")
                        }
                    },
                    onFailure = { "Import failed: ${it.message}" }
                )
            )
        }
    }

    // Handle widget / notification / shortcut actions (after unlock if required)
    LaunchedEffect(pendingShortcut, requiresLock) {
        val action = pendingShortcut ?: return@LaunchedEffect
        if (requiresLock) return@LaunchedEffect
        when (action) {
            LaunchShortcutAction.OPEN_LOG -> activeTab = BaryaTab.LOG
            LaunchShortcutAction.OPEN_INSIGHTS -> activeTab = BaryaTab.INSIGHTS
            LaunchShortcutAction.OPEN_BUDGETS -> activeTab = BaryaTab.PLAN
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
                onExportCsv = {
                    scope.launch {
                        val csv = withContext(Dispatchers.Default) { viewModel.buildCsvExport() }
                        val shareIntent = withContext(Dispatchers.IO) {
                            runCatching {
                                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                // Old exports are only needed until the share completes.
                                dir.listFiles()?.forEach { it.delete() }
                                val file = dir.resolve("barya-export-${LocalDate.now()}.csv")
                                file.writeText(csv)
                                val uri = FileProvider.getUriForFile(
                                    context, "${context.packageName}.fileprovider", file
                                )
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_SUBJECT, "Barya Expense Export")
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                            }.getOrElse {
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Barya Expense Export")
                                    putExtra(Intent.EXTRA_TEXT, csv)
                                }
                            }
                        }
                        onSuppressNextAutoLock()
                        runCatching {
                            context.startActivity(Intent.createChooser(shareIntent, "Export Barya CSV"))
                        }.onFailure {
                            snack("No app available to share CSV")
                        }
                    }
                },
                onResetAllData = viewModel::clearAllData,
                modifier = pageModifier,
                widgetBudgetChoices = remember(uiState.budgets, uiState.categoriesById) {
                    uiState.budgets
                        .filter { it.categoryId != null }
                        .map { b ->
                            b.id to (uiState.categoriesById[b.categoryId]?.let { "${it.emoji} ${it.name}" } ?: "Category")
                        }
                },
                biometricAvailable = biometricAvailable,
                onExportBackup = {
                    onSuppressNextAutoLock()
                    backupLauncher.launch("barya-backup-${LocalDate.now()}.json")
                },
                onRestoreBackup = {
                    onSuppressNextAutoLock()
                    restoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                },
                onImportCsv = {
                    onSuppressNextAutoLock()
                    csvImportLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                }
            )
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
    var lockoutUntil by remember { mutableLongStateOf(prefs.getLong(SettingsStore.KEY_PIN_LOCKOUT_UNTIL, 0L)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lockedOut = lockoutUntil > now

    LaunchedEffect(lockoutUntil) {
        while (lockoutUntil > System.currentTimeMillis()) {
            now = System.currentTimeMillis()
            delay(500)
        }
        now = System.currentTimeMillis()
    }

    LaunchedEffect(biometricEnabled) {
        if (biometricEnabled) onRequestBiometric()
    }

    fun tapDigit(digit: String) {
        if (lockedOut || entered.length >= 4) return
        wrongAttempt = false
        val next = entered + digit
        entered = next
        if (next.length == 4) {
            if (PinHasher.verify(next, storedHash)) {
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
                    TextButton(onClick = onRequestBiometric) {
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
