package com.dime.tracker.ui.screens

import androidx.compose.ui.draw.alpha
import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton

import androidx.compose.material3.Switch
import androidx.compose.material3.Text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.R
import com.dime.tracker.model.AppFontChoice
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Category
import com.dime.tracker.model.CurrencyOption
import com.dime.tracker.model.DimeColorPalette
import com.dime.tracker.model.NumberEntryMode
import com.dime.tracker.model.PinHasher
import com.dime.tracker.model.ThemeMode
import com.dime.tracker.model.TransactionType
import com.dime.tracker.model.WidgetStyle
import com.dime.tracker.reminders.BaryaReminderScheduler
import com.dime.tracker.ui.components.CategoryEmojiTile
import com.dime.tracker.ui.components.DimeGlassCircleButton
import com.dime.tracker.ui.dime.DimeToggle
import com.dime.tracker.ui.dime.appFont
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import com.dime.tracker.ui.dime.DimeAlertDialog
import com.dime.tracker.ui.dime.DimeTextButton
import com.dime.tracker.ui.dime.DimeTextField
import com.dime.tracker.ui.dime.glassTint
import com.dime.tracker.ui.theme.BaryaTheme
import com.dime.tracker.ui.theme.LocalReducedMotion
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private enum class SettingsSubPage {
    ROOT,
    CATEGORIES,
    MORE
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    categories: List<Category>,
    transactionCount: Int,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onAddCategory: (Category) -> Unit,
    onUpdateCategory: (Category) -> Unit = {},
    onDeleteCategory: (Long, ((Boolean) -> Unit)?) -> Unit,
    onResetAllData: () -> Unit,
    modifier: Modifier = Modifier,
    biometricAvailable: Boolean = false,
    onExportBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onExportSpreadsheet: () -> Unit = {},
    /** When a backup was last saved (millis), or 0. */
    lastBackupAt: Long = 0L,
    /** Test copy only: fills the app with sample entries, accounts and held money. Null hides the row. */
    onLoadSampleData: (() -> Unit)? = null
) {
    var currentPage by rememberSaveable { mutableStateOf(SettingsSubPage.ROOT) }
    var showAutoLockDialog by rememberSaveable { mutableStateOf(false) }
    var showWidgetStyleDialog by rememberSaveable { mutableStateOf(false) }
    var showRestoreConfirm by rememberSaveable { mutableStateOf(false) }
    var categoryTabType by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }

    var showCurrencyDialog by rememberSaveable { mutableStateOf(false) }
    // Picked, and waiting for a yes: the amounts already logged aren't converted.
    var newCurrency by rememberSaveable { mutableStateOf<String?>(null) }
    var showNumberEntryDialog by rememberSaveable { mutableStateOf(false) }
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var showFontDialog by rememberSaveable { mutableStateOf(false) }
    var showNewCategoryDialog by rememberSaveable { mutableStateOf(false) }
    var deletingCategory by remember { mutableStateOf<Category?>(null) }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var showPasscodeDialog by rememberSaveable { mutableStateOf(false) }
    var showResetConfirm by rememberSaveable { mutableStateOf(false) }
    var showReminderDialog by rememberSaveable { mutableStateOf(false) }
    var showWeekStartDialog by rememberSaveable { mutableStateOf(false) }
    var showLicensesDialog by rememberSaveable { mutableStateOf(false) }
    var categoryDeleteError by rememberSaveable { mutableStateOf<String?>(null) }

    val colors = BaryaTheme.colors
    val reduceMotion = LocalReducedMotion.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val context = LocalContext.current
    var pendingPermissionKey by rememberSaveable { mutableStateOf<String?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            when (pendingPermissionKey) {
                "reminder" -> onUpdateSettings { it.copy(reminderEnabled = false) }
                "budgetAlerts" -> onUpdateSettings { it.copy(budgetAlerts = false) }
                "billReminders" -> onUpdateSettings { it.copy(billReminders = false) }
                "debtReminders" -> onUpdateSettings { it.copy(debtReminders = false) }
                "backupReminder" -> onUpdateSettings { it.copy(backupReminder = false) }
            }
        }
        pendingPermissionKey = null
    }

    fun requestNotificationsIfNeeded(revertKey: String) {
        BaryaReminderScheduler.ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !BaryaReminderScheduler.hasNotificationPermission(context)
        ) {
            pendingPermissionKey = revertKey
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun toggleReminder(enabled: Boolean) {
        onUpdateSettings { it.copy(reminderEnabled = enabled) }
        if (enabled) requestNotificationsIfNeeded("reminder")
    }

    fun toggleNotificationSetting(
        enabled: Boolean,
        revertKey: String,
        update: (AppSettings) -> AppSettings
    ) {
        onUpdateSettings(update)
        if (enabled) requestNotificationsIfNeeded(revertKey)
    }

    BackHandler(enabled = currentPage != SettingsSubPage.ROOT) {
        currentPage = SettingsSubPage.ROOT
    }

    AnimatedContent(
        targetState = currentPage,
        transitionSpec = {
            if (reduceMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else if (targetState != SettingsSubPage.ROOT) {
                (slideInHorizontally(tween(210)) { it / 4 } + fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(210)) { -it / 6 } + fadeOut(tween(150)))
            } else {
                (slideInHorizontally(tween(210)) { -it / 6 } + fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(210)) { it / 4 } + fadeOut(tween(150)))
            }
        },
        label = "settingsHierarchyTransition",
        modifier = modifier
            .fillMaxSize()
            .background(colors.primaryBackground)
    ) { page ->
        when (page) {
            SettingsSubPage.ROOT -> SettingsRootContent(
                settings = settings,
                categoryCount = categories.size,
                navBottom = navBottom,
                onOpenCurrency = { showCurrencyDialog = true },
                onOpenCategories = { currentPage = SettingsSubPage.CATEGORIES },
                onOpenTheme = { showThemeDialog = true },
                onOpenMore = { currentPage = SettingsSubPage.MORE },
                onOpenPasscode = { showPasscodeDialog = true },
                onOpenResetConfirm = { showResetConfirm = true },
                onToggleReminder = ::toggleReminder,
                onOpenReminderTime = { showReminderDialog = true },
                onUpdateSettings = onUpdateSettings,
                onToggleNotificationSetting = ::toggleNotificationSetting,
                biometricAvailable = biometricAvailable,
                onOpenAutoLock = { showAutoLockDialog = true },
                lastBackupAt = lastBackupAt,
                onExportBackup = onExportBackup,
                onExportSpreadsheet = onExportSpreadsheet,
                hasEntries = transactionCount > 0,
                onRestoreBackup = { showRestoreConfirm = true },
                onLoadSampleData = onLoadSampleData
            )

            SettingsSubPage.MORE -> SettingsMoreSubPage(
                settings = settings,
                navBottom = navBottom,
                onBack = { currentPage = SettingsSubPage.ROOT },
                onOpenNumberEntry = { showNumberEntryDialog = true },
                onOpenFont = { showFontDialog = true },
                onOpenWeekStart = { showWeekStartDialog = true },
                onOpenWidgetStyle = { showWidgetStyleDialog = true },
                onOpenLicenses = { showLicensesDialog = true },
                onUpdateSettings = onUpdateSettings
            )

            SettingsSubPage.CATEGORIES -> SettingsCategoriesSubPage(
                categories = categories,
                selectedType = categoryTabType,
                onSelectType = { categoryTabType = it },
                navBottom = navBottom,
                onBack = { currentPage = SettingsSubPage.ROOT },
                onOpenNewCategory = { showNewCategoryDialog = true },
                onEditCategory = { editingCategory = it },
                onDeleteCategory = { deletingCategory = it }
            )
        }
    }

    if (showCurrencyDialog) {
        CurrencyDialog(
            selected = settings.currencyCode,
            onSelect = { code ->
                if (transactionCount > 0 && code != settings.currencyCode) newCurrency = code
                else onUpdateSettings { it.copy(currencyCode = code) }
            },
            onDismiss = { showCurrencyDialog = false }
        )
    }

    newCurrency?.let { code ->
        DimeAlertDialog(
            onDismissRequest = { newCurrency = null },
            title = { Text("Change to $code?") },
            text = { Text("Only the currency sign changes. Your amounts stay the same numbers; they aren't converted.") },
            dismissButton = { DimeTextButton(onClick = { newCurrency = null }) { Text("Cancel") } },
            confirmButton = {
                DimeTextButton(onClick = {
                    newCurrency = null
                    onUpdateSettings { it.copy(currencyCode = code) }
                }) { Text("Change") }
            }
        )
    }

    if (showNumberEntryDialog) {
        SettingsChoiceDialog(
            title = "Number Entry",
            options = NumberEntryMode.entries.map { it to it.label },
            selected = settings.numberEntryMode,
            onSelect = { choice -> onUpdateSettings { it.copy(numberEntryMode = choice) } },
            onDismiss = { showNumberEntryDialog = false }
        )
    }

    if (showThemeDialog) {
        SettingsChoiceDialog(
            title = "Theme",
            options = ThemeMode.entries.map { it to it.label },
            selected = settings.themeMode,
            onSelect = { choice -> onUpdateSettings { it.copy(themeMode = choice) } },
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showFontDialog) {
        SettingsChoiceDialog(
            title = "Font",
            options = AppFontChoice.entries.map { it to it.label },
            selected = settings.appFont,
            onSelect = { choice -> onUpdateSettings { it.copy(appFont = choice) } },
            onDismiss = { showFontDialog = false }
        )
    }

    if (showNewCategoryDialog) {
        NewCategoryDialog(
            initialType = categoryTabType,
            onDismiss = { showNewCategoryDialog = false },
            onSave = { newCat ->
                categoryTabType = newCat.type
                onAddCategory(newCat)
                showNewCategoryDialog = false
            }
        )
    }

    if (showPasscodeDialog) {
        var verifiedCurrent by rememberSaveable { mutableStateOf(!settings.hasPasscode) }
        var currentPin by remember { mutableStateOf("") }
        var currentPinError by remember { mutableStateOf(false) }
        var pin by remember { mutableStateOf("") }
        // Hashing/verifying is slow on purpose (key stretching), so it runs off the main thread.
        var savingPin by remember { mutableStateOf(false) }
        val pinScope = androidx.compose.runtime.rememberCoroutineScope()
        DimeAlertDialog(
            onDismissRequest = { showPasscodeDialog = false },
            containerColor = colors.primaryBackground,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = when {
                        !settings.hasPasscode -> "Set 4-Digit PIN"
                        !verifiedCurrent -> "Verify Current PIN"
                        else -> "Update or Remove PIN"
                    },
                    color = colors.primaryText
                )
            },
            text = {
                Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing) {
                    if (!verifiedCurrent) {
                        Text(
                            text = if (currentPinError) "Incorrect PIN. Try again." else "Enter your current 4-digit PIN to change or turn off App Lock.",
                            style = appFont(15, FontWeight.Medium),
                            color = if (currentPinError) colors.alertRed else colors.subtitleText
                        )
                        DimeTextField(
                            value = currentPin,
                            onValueChange = {
                                if (it.length <= 4 && it.all(Char::isDigit)) {
                                    currentPin = it
                                    currentPinError = false
                                }
                            },
                            label = { Text("Current 4-Digit PIN") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = "Protect your logs, budgets, and debts when opening Barya.",
                            style = appFont(15, FontWeight.Medium),
                            color = colors.subtitleText
                        )
                        DimeTextField(
                            value = pin,
                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin = it },
                            label = { Text("4-Digit PIN") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (settings.passcode.isNotEmpty()) {
                            DimeTextButton(
                                onClick = {
                                    com.dime.tracker.data.SettingsStore.prefs(context).edit()
                                        .remove(com.dime.tracker.data.SettingsStore.KEY_PIN_FAILED_ATTEMPTS)
                                        .remove(com.dime.tracker.data.SettingsStore.KEY_PIN_LOCKOUT_UNTIL)
                                        .apply()
                                    onUpdateSettings { it.copy(passcode = "", biometricUnlock = false) }
                                    showPasscodeDialog = false
                                }
                            ) {
                                Text("Turn Off PIN", color = colors.alertRed)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (!verifiedCurrent) {
                    DimeTextButton(
                        primary = true,
                        enabled = currentPin.length == 4 && !savingPin,
                        onClick = {
                            savingPin = true
                            val typed = currentPin
                            val stored = settings.passcode
                            pinScope.launch {
                                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                    PinHasher.verify(typed, stored)
                                }
                                savingPin = false
                                if (ok) {
                                    verifiedCurrent = true
                                    currentPin = ""
                                } else {
                                    currentPinError = true
                                    currentPin = ""
                                }
                            }
                        }
                    ) {
                        Text(if (savingPin) "Checking…" else "Continue")
                    }
                } else {
                    DimeTextButton(
                        primary = true,
                        enabled = pin.length == 4 && !savingPin,
                        onClick = {
                            savingPin = true
                            val typed = pin
                            pinScope.launch {
                                val hashed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { PinHasher.hash(typed) }
                                onUpdateSettings { it.copy(passcode = hashed) }
                                showPasscodeDialog = false
                            }
                        }
                    ) {
                        Text(if (savingPin) "Saving…" else "Save PIN")
                    }
                }
            },
            dismissButton = {
                DimeTextButton(onClick = { showPasscodeDialog = false }) {
                    Text("Cancel", color = colors.primaryText)
                }
            }
        )
    }

    if (showReminderDialog) {
        ReminderTimeDialog(
            settings = settings,
            onDismiss = { showReminderDialog = false },
            onSave = { random, hour, minute ->
                onUpdateSettings {
                    it.copy(
                        reminderRandomTime = random,
                        reminderHour = hour,
                        reminderMinute = minute
                    )
                }
                showReminderDialog = false
            }
        )
    }

    if (showWeekStartDialog) {
        SettingsChoiceDialog(
            title = "First Day of Week",
            options = listOf(false to "Sunday", true to "Monday"),
            selected = settings.startWeekOnMonday,
            onSelect = { choice -> onUpdateSettings { it.copy(startWeekOnMonday = choice) } },
            onDismiss = { showWeekStartDialog = false }
        )
    }

    if (showResetConfirm) {
        DimeAlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = colors.primaryBackground,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Erase All Data?", color = colors.primaryText) },
            text = {
                Text(
                    text = "This permanently deletes all logged transactions, budgets, debts, accounts and goals on this device.",
                    color = colors.subtitleText
                )
            },
            confirmButton = {
                DimeTextButton(
                    onClick = {
                        onResetAllData()
                        showResetConfirm = false
                    },
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = colors.alertRed)
                ) {
                    Text("Erase")
                }
            },
            dismissButton = {
                DimeTextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel", color = colors.primaryText)
                }
            }
        )
    }

    deletingCategory?.let { cat ->
        com.dime.tracker.ui.dime.DeleteDialog(
            title = "Delete Category?",
            message = "\"${cat.name}\" will be removed. This can't be undone.",
            onDismiss = { deletingCategory = null },
            onDelete = {
                deletingCategory = null
                onDeleteCategory(cat.id) { deleted ->
                    if (!deleted) categoryDeleteError = "'${cat.name}' cannot be deleted because it is used by existing transactions."
                }
            }
        )
    }

    if (categoryDeleteError != null) {
        DimeAlertDialog(
            onDismissRequest = { categoryDeleteError = null },
            containerColor = colors.primaryBackground,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Category in Use", color = colors.primaryText) },
            text = { Text(categoryDeleteError!!, color = colors.subtitleText) },
            confirmButton = {
                DimeTextButton(onClick = { categoryDeleteError = null }) {
                    Text("OK")
                }
            }
        )
    }

    if (editingCategory != null) {
        val target = editingCategory!!
        NewCategoryDialog(
            initialType = target.type,
            editingCategory = target,
            onDismiss = { editingCategory = null },
            onSave = { updated ->
                onUpdateCategory(updated)
                editingCategory = null
            }
        )
    }

    if (showAutoLockDialog) {
        SettingsChoiceDialog(
            title = "Lock After",
            options = AUTO_LOCK_OPTIONS,
            selected = settings.autoLockSeconds,
            onSelect = { seconds -> onUpdateSettings { it.copy(autoLockSeconds = seconds) } },
            onDismiss = { showAutoLockDialog = false }
        )
    }


    if (showWidgetStyleDialog) {
        SettingsChoiceDialog(
            title = "Widget Style",
            options = WidgetStyle.entries.map { it to it.label },
            selected = settings.widgetStyle,
            onSelect = { style -> onUpdateSettings { it.copy(widgetStyle = style) } },
            onDismiss = { showWidgetStyleDialog = false }
        )
    }

    if (showRestoreConfirm) {
        DimeAlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            containerColor = colors.primaryBackground,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Restore From Backup?", color = colors.primaryText) },
            text = {
                Text(
                    text = "Everything currently in Barya will be replaced by the backup file you pick next. " +
                        "Export a backup first if you want to keep today's data.",
                    color = colors.subtitleText
                )
            },
            confirmButton = {
                DimeTextButton(
                    onClick = {
                        showRestoreConfirm = false
                        onRestoreBackup()
                    },
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = colors.alertRed)
                ) {
                    Text("Choose File")
                }
            },
            dismissButton = {
                DimeTextButton(onClick = { showRestoreConfirm = false }) {
                    Text("Cancel", color = colors.primaryText)
                }
            }
        )
    }

    if (showLicensesDialog) {
        DimeAlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            containerColor = colors.primaryBackground,
            shape = RoundedCornerShape(22.dp),
            title = { Text("About & Licenses", color = colors.primaryText) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Barya v${com.dime.tracker.BuildConfig.VERSION_NAME}",
                        style = appFont(16, FontWeight.SemiBold),
                        color = colors.primaryText
                    )
                    Text(
                        text = "Barya is free, open-source software licensed under the GNU General Public License v3.0 (GPLv3).",
                        style = appFont(14, FontWeight.Medium),
                        color = colors.subtitleText
                    )
                    Text(
                        text = "• UI components & icon sets adapted from Dime by Rafael Soh (rafsoh/dimeApp) — GNU GPLv3.\n" +
                            "• Allo font — SIL Open Font License 1.1.\n" +
                            "• Atkinson Hyperlegible Next font (Braille Institute) — SIL Open Font License 1.1.\n" +
                            "• Haze (Chris Banes), Jetpack Compose & AndroidX — Apache License 2.0.",
                        style = appFont(13, FontWeight.Medium),
                        color = colors.subtitleText
                    )
                }
            },
            confirmButton = {
                DimeTextButton(primary = true, onClick = { showLicensesDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

private val AUTO_LOCK_OPTIONS = listOf(
    0 to "Immediately",
    30 to "After 30 seconds",
    60 to "After 1 minute",
    300 to "After 5 minutes",
    900 to "After 15 minutes"
)

private fun autoLockLabel(seconds: Int): String =
    AUTO_LOCK_OPTIONS.firstOrNull { it.first == seconds }?.second ?: "After ${seconds}s"

/** Every currency, the chosen one first, to search by name or code. */
@Composable
private fun CurrencyDialog(selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = remember { CurrencyOption.entries.sortedByDescending { it.code == selected } }
    val shown = all.filter { query.isBlank() || it.code.contains(query.trim(), true) || it.displayName.contains(query.trim(), true) }
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Currency") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DimeTextField(
                    value = query, onValueChange = { query = it }, placeholder = { Text("Search currencies") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                // As tall with few results, so the sheet doesn't jump while typing.
                androidx.compose.foundation.lazy.LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth().height((androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.5f).dp)
                ) {
                    items(shown.size, key = { shown[it].code }) { i ->
                        val c = shown[i]
                        com.dime.tracker.ui.dime.ChoiceRow(
                            c.displayName, selected = c.code == selected, onClick = { onSelect(c.code); onDismiss() },
                            detail = if (c.symbol.trim() == c.code) c.code else "${c.code}  ${c.symbol}"
                        )
                    }
                }
            }
        },
        confirmButton = { DimeTextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun <T> SettingsChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = BaryaTheme.colors
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.primaryBackground,
        shape = RoundedCornerShape(22.dp),
        title = { Text(title, color = colors.primaryText) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                options.forEach { (value, label) ->
                    com.dime.tracker.ui.dime.ChoiceRow(
                        label, selected = value == selected, onClick = { onSelect(value); onDismiss() }
                    )
                }
            }
        },
        confirmButton = {
            DimeTextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun SettingsRootContent(
    settings: AppSettings,
    categoryCount: Int,
    navBottom: Dp,
    onOpenCurrency: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenMore: () -> Unit,
    onOpenPasscode: () -> Unit,
    onOpenResetConfirm: () -> Unit,
    onToggleReminder: (Boolean) -> Unit,
    onOpenReminderTime: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleNotificationSetting: (Boolean, String, (AppSettings) -> AppSettings) -> Unit,
    biometricAvailable: Boolean,
    onOpenAutoLock: () -> Unit,
    lastBackupAt: Long,
    onExportBackup: () -> Unit,
    onExportSpreadsheet: () -> Unit,
    hasEntries: Boolean,
    onRestoreBackup: () -> Unit,
    onLoadSampleData: (() -> Unit)? = null
) {
    val colors = BaryaTheme.colors
    val currency = settings.currency

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 16.dp,
            bottom = com.dime.tracker.ui.dime.tabBarClearance()
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "settings_header") {
            Text(
                text = stringResource(R.string.settings_title),
                // Where and how Insights and Budgets show theirs.
                style = appFont(28, FontWeight.SemiBold),
                color = colors.primaryText,
                modifier = Modifier.heightIn(min = 44.dp).semantics { heading() }
            )
        }

        item(key = "section_general") {
            DimeSettingsSection(title = "General") {
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_currency,
                    badgeColor = colors.badgeMint,
                    title = "Currency",
                    trailingValue = if (currency.symbol.trim() == currency.code) currency.code else "${currency.code} (${currency.symbol})",
                    onClick = onOpenCurrency
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_dime_budget,
                    badgeColor = colors.badgeIndigo,
                    title = "Categories",
                    trailingValue = "$categoryCount",
                    onClick = onOpenCategories
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_banknote,
                    badgeColor = colors.badgeLeaf,
                    title = "Track Income",
                    checked = settings.incomeTracking,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(incomeTracking = checked) } }
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_theme,
                    badgeColor = colors.badgeBlue,
                    title = "Theme",
                    trailingValue = settings.themeMode.label,
                    onClick = onOpenTheme
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_ellipsis,
                    badgeColor = colors.badgeSalmon,
                    title = "More",
                    trailingValue = "Entry, display, widgets",
                    onClick = onOpenMore
                )
            }
        }

        item(key = "section_reminders") {
            DimeSettingsSection(title = "Reminders") {
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_bell,
                    badgeColor = colors.badgeSalmon,
                    title = "Daily Reminder",
                    checked = settings.reminderEnabled,
                    onCheckedChange = onToggleReminder
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_sun,
                    badgeColor = colors.badgeBlue,
                    title = "Reminder Time",
                    enabled = settings.reminderEnabled,
                    trailingValue = if (settings.reminderRandomTime) {
                        "Random"
                    } else {
                        formatReminderTime(settings.reminderHour, settings.reminderMinute)
                    },
                    onClick = onOpenReminderTime
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_dime_budget,
                    badgeColor = colors.badgeApricot,
                    title = "Budget Alerts (50/80/100%)",
                    checked = settings.budgetAlerts,
                    onCheckedChange = { checked ->
                        onToggleNotificationSetting(checked, "budgetAlerts") { it.copy(budgetAlerts = checked) }
                    }
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_repeat,
                    badgeColor = colors.badgeOcean,
                    title = "Bill Reminders (day before)",
                    checked = settings.billReminders,
                    onCheckedChange = { checked ->
                        onToggleNotificationSetting(checked, "billReminders") { it.copy(billReminders = checked) }
                    }
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_debt,
                    badgeColor = colors.badgeIndigo,
                    title = "Debt Due Reminders",
                    checked = settings.debtReminders,
                    onCheckedChange = { checked ->
                        onToggleNotificationSetting(checked, "debtReminders") { it.copy(debtReminders = checked) }
                    }
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_export,
                    badgeColor = colors.badgeMint,
                    title = "Monthly Backup Reminder",
                    checked = settings.backupReminder,
                    onCheckedChange = { checked ->
                        onToggleNotificationSetting(checked, "backupReminder") { it.copy(backupReminder = checked) }
                    }
                )
            }
        }

        item(key = "section_security") {
            DimeSettingsSection(title = "Security") {
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_lock,
                    badgeColor = colors.badgePeriwinkle,
                    title = "App Lock (PIN)",
                    trailingValue = if (settings.hasPasscode) "PIN On" else "Off",
                    onClick = onOpenPasscode
                )
                if (settings.hasPasscode) {
                    SettingsRowDivider()
                    DimeSettingsRow(
                        iconRes = R.drawable.ic_sf_sun,
                        badgeColor = colors.badgeBlue,
                        title = "Auto-Lock",
                        trailingValue = autoLockLabel(settings.autoLockSeconds),
                        onClick = onOpenAutoLock
                    )
                    if (biometricAvailable) {
                        SettingsRowDivider()
                        DimeSettingsToggleRow(
                            iconRes = R.drawable.ic_sf_lock,
                            badgeColor = colors.badgeLeaf,
                            title = "Unlock with Biometrics",
                            checked = settings.biometricUnlock,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(biometricUnlock = checked) } }
                        )
                    }
                }
            }
        }

        item(key = "section_data") {
            DimeSettingsSection(title = "Data") {
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_export,
                    badgeColor = colors.badgeMint,
                    title = "Back Up",
                    trailingValue = lastBackupLabel(lastBackupAt),
                    onClick = onExportBackup
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_text_alignleft,
                    badgeColor = colors.badgeLeaf,
                    title = "Export to Spreadsheet",
                    trailingValue = "CSV",
                    enabled = hasEntries,
                    onClick = onExportSpreadsheet
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_tray,
                    badgeColor = colors.badgeOrange,
                    title = "Restore From Backup",
                    onClick = onRestoreBackup
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_trash,
                    badgeColor = colors.badgePink,
                    title = "Erase All Data",
                    onClick = onOpenResetConfirm
                )
                if (onLoadSampleData != null) {
                    SettingsRowDivider()
                    DimeSettingsRow(
                        iconRes = R.drawable.ic_sf_sparkles,
                        badgeColor = colors.badgeLeaf,
                        title = "Reset to Sample Data (Debug)",
                        onClick = onLoadSampleData
                    )
                }
            }
        }

        item(key = "settings_footer") {
            Text(
                text = stringResource(R.string.barya_footer),
                style = appFont(15, FontWeight.Medium),
                color = colors.subtitleText,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )
        }
    }
}

/** "Today", "3 days ago", or "Never". */
private fun lastBackupLabel(at: Long): String {
    if (at <= 0L) return "Never"
    val day = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val days = java.time.temporal.ChronoUnit.DAYS.between(day, java.time.LocalDate.now())
    return when {
        days <= 0 -> "Today"
        days == 1L -> "Yesterday"
        else -> "$days days ago"
    }
}

/** Everything that is set once, if at all. */
@Composable
private fun SettingsMoreSubPage(
    settings: AppSettings,
    navBottom: Dp,
    onBack: () -> Unit,
    onOpenNumberEntry: () -> Unit,
    onOpenFont: () -> Unit,
    onOpenWeekStart: () -> Unit,
    onOpenWidgetStyle: () -> Unit,
    onOpenLicenses: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit
) {
    val colors = BaryaTheme.colors

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 16.dp,
            bottom = com.dime.tracker.ui.dime.tabBarClearance()
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "more_header") { SettingsSubPageHeader(title = "More", onBack = onBack) }

        item(key = "more_entry") {
            DimeSettingsSection(title = "Entry") {
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_keyboard,
                    badgeColor = colors.badgeSalmon,
                    title = "Number Keypad",
                    trailingValue = settings.numberEntryMode.shortLabel,
                    onClick = onOpenNumberEntry
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_calculator,
                    badgeColor = colors.badgeBlue,
                    title = "Calculator in Keypad",
                    checked = settings.showCalculator,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showCalculator = checked) } }
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_sun,
                    badgeColor = colors.badgeOcean,
                    title = "Show Upcoming Entries",
                    checked = settings.showUpcomingLogs,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showUpcomingLogs = checked) } }
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_dime_budget,
                    badgeColor = colors.badgeLeaf,
                    title = "Income Raises Budget",
                    checked = settings.incomeAddsToBudget,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(incomeAddsToBudget = checked) } }
                )
            }
        }

        item(key = "more_display") {
            DimeSettingsSection(title = "Display") {
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_font,
                    badgeColor = colors.badgeMagenta,
                    title = "Font",
                    trailingValue = settings.appFont.shortLabel,
                    onClick = onOpenFont
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_calendar,
                    badgeColor = colors.badgeApricot,
                    title = "First Day of Week",
                    trailingValue = if (settings.startWeekOnMonday) "Monday" else "Sunday",
                    onClick = onOpenWeekStart
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_plusminus,
                    badgeColor = colors.badgeCoral,
                    title = "Show +/- Signs",
                    checked = settings.showPlusMinusSign,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showPlusMinusSign = checked) } }
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_haptics,
                    badgeColor = colors.badgeBlue,
                    title = "Haptic Feedback",
                    checked = settings.hapticsEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(hapticsEnabled = checked) } }
                )
            }
        }

        item(key = "more_widgets") {
            DimeSettingsSection(title = "Widgets") {
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_cents,
                    badgeColor = colors.badgeDustyRose,
                    title = "Hide Amounts",
                    checked = settings.hideWidgetAmounts,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(hideWidgetAmounts = checked) } }
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_sun,
                    badgeColor = colors.badgeOcean,
                    title = "Style",
                    trailingValue = settings.widgetStyle.label,
                    onClick = onOpenWidgetStyle
                )
            }
        }

        item(key = "more_about") {
            DimeSettingsSection(title = "About") {
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_text_alignleft,
                    badgeColor = colors.badgePeriwinkle,
                    title = "Open-Source Licenses",
                    trailingValue = "v${com.dime.tracker.BuildConfig.VERSION_NAME}",
                    onClick = onOpenLicenses
                )
            }
        }

    }
}

@Composable
private fun SettingsSubPageHeader(
    title: String,
    onBack: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        DimeGlassCircleButton(
            iconRes = R.drawable.ic_chevron_left,
            contentDescription = "Back to Settings",
            onClick = onBack,
            modifier = Modifier.align(Alignment.CenterStart)
        )

        Text(
            text = title,
            style = appFont(20, FontWeight.SemiBold),
            color = BaryaTheme.colors.primaryText,
            modifier = Modifier
                .align(Alignment.Center)
                .semantics { heading() }
        )

        if (trailingAction != null) {
            Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                trailingAction()
            }
        }
    }
}

@Composable
private fun SettingsCategoriesSubPage(
    categories: List<Category>,
    selectedType: TransactionType,
    onSelectType: (TransactionType) -> Unit,
    navBottom: Dp,
    onBack: () -> Unit,
    onOpenNewCategory: () -> Unit,
    onEditCategory: (Category) -> Unit,
    onDeleteCategory: (Category) -> Unit
) {
    val colors = BaryaTheme.colors
    val expenseCount = remember(categories) { categories.count { it.type == TransactionType.EXPENSE } }
    val incomeCount = remember(categories) { categories.count { it.type == TransactionType.INCOME } }
    val visibleCategories = remember(categories, selectedType) {
        categories.filter { it.type == selectedType }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 16.dp,
            bottom = com.dime.tracker.ui.dime.tabBarClearance()
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "cat_subpage_header") {
            SettingsSubPageHeader(
                title = "Categories",
                onBack = onBack,
                trailingAction = {
                    DimeGlassCircleButton(
                        iconRes = R.drawable.ic_plus,
                        contentDescription = "Add new category",
                        onClick = onOpenNewCategory
                    )
                }
            )
        }

        item(key = "cat_type_switcher") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                com.dime.tracker.ui.dime.GlassSegmentedPicker(
                    selectedType,
                    TransactionType.entries.map { it to "${it.label} (${if (it == TransactionType.EXPENSE) expenseCount else incomeCount})" },
                    onSelectType
                )
            }
        }

        item(key = "cat_list_card") {
            DimeSettingsSection(title = "${selectedType.label} Categories") {
                visibleCategories.forEachIndexed { idx, cat ->
                    if (idx > 0) SettingsRowDivider(start = 64.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (!cat.isDefault) Modifier.clickable { onEditCategory(cat) }
                                else Modifier
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryEmojiTile(emoji = cat.emoji, colorHex = cat.colorHex, size = 36.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = cat.name,
                            style = appFont(17, FontWeight.Medium),
                            color = colors.primaryText,
                            modifier = Modifier.weight(1f)
                        )
                        if (cat.isDefault) {
                            Text(
                                text = "Default",
                                style = appFont(15, FontWeight.Medium),
                                color = colors.subtitleText
                            )
                        } else {
                            IconButton(
                                onClick = { onDeleteCategory(cat) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_trash),
                                    contentDescription = "Delete ${cat.name}",
                                    tint = colors.alertRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DimeSettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    // Dime's Settings section: an uppercase 15 sp header over rows in a 22 dp rounded card.
    Column {
        Text(
            text = title.uppercase(),
            style = appFont(15, FontWeight.SemiBold),
            color = BaryaTheme.colors.subtitleText,
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                .semantics { heading() }
        )
        Column(
            content = content,
            modifier = Modifier
                .fillMaxWidth()
                .background(BaryaTheme.colors.settings, RoundedCornerShape(22.dp))
                .padding(vertical = 4.dp)
        )
    }
}

@Composable
private fun SettingsRowDivider(start: Dp = 58.dp) {
    // Dime's hairline, from the title's edge to the card's inset.
    val color = if (BaryaTheme.colors.isDark) Color(0x99545458) else Color(0x4A3C3C43)
    HorizontalDivider(
        modifier = Modifier.padding(start = start, end = 16.dp),
        thickness = 0.5.dp,
        color = color
    )
}

/** Dime's `SettingsRowView`: a 30 dp coloured square with a white symbol, the title, a value and a chevron. */
@Composable
private fun DimeSettingsRow(
    @DrawableRes iconRes: Int,
    badgeColor: Color,
    title: String,
    trailingValue: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DimeSettingsIcon(iconRes, badgeColor)
        Text(
            text = title,
            style = appFont(17, FontWeight.Medium),
            color = BaryaTheme.colors.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (trailingValue == null) Modifier.weight(1f) else Modifier
        )
        if (trailingValue != null) {
            Text(
                text = trailingValue,
                // The title keeps its room; a long value is the one cut short.
                overflow = TextOverflow.Ellipsis,
                style = appFont(17),
                color = BaryaTheme.colors.subtitleText,
                maxLines = 1,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.weight(1f).offset(x = 5.dp)
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_sf_chevron_right),
            contentDescription = null,
            tint = BaryaTheme.colors.darkIcon.copy(alpha = 0.6f),
            modifier = Modifier.size(8.dp, 14.dp)
        )
    }
}

@Composable
private fun DimeSettingsIcon(@DrawableRes iconRes: Int, badgeColor: Color) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .background(badgeColor, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** Dime's Settings `ToggleRow`: icon, title and its iOS-style toggle; the whole row toggles. */
@Composable
private fun DimeSettingsToggleRow(
    @DrawableRes iconRes: Int,
    badgeColor: Color,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DimeSettingsIcon(iconRes, badgeColor)
        Text(
            text = title,
            style = appFont(17, FontWeight.Medium),
            color = BaryaTheme.colors.primaryText,
            // Long names wrap on a narrow phone instead of being cut.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(top = 6.dp, bottom = 6.dp, end = 8.dp)
        )
        DimeToggle(checked)
    }
}

private val REMINDER_TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

private fun formatReminderTime(hour: Int, minute: Int): String =
    LocalTime.of(hour, minute).format(REMINDER_TIME_FMT)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ReminderTimeDialog(
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSave: (random: Boolean, hour: Int, minute: Int) -> Unit
) {
    val colors = BaryaTheme.colors
    var random by remember { mutableStateOf(settings.reminderRandomTime) }
    val clock = androidx.compose.material3.rememberTimePickerState(settings.reminderHour, settings.reminderMinute, is24Hour = false)

    DimeAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.primaryBackground,
        shape = RoundedCornerShape(22.dp),
        title = { Text("Budget Reminder Time", color = colors.primaryText) },
        text = {
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Barya will remind you once a day to review your budget and record expenses.",
                    style = appFont(15, FontWeight.Medium),
                    color = colors.subtitleText
                )
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_sparkles,
                    badgeColor = colors.badgeMagenta,
                    title = "Random Time Each Day",
                    checked = random,
                    onCheckedChange = { random = it }
                )
                if (!random) {
                    // A real clock face (tap the hour, then the minute) instead of stepping by 15 minutes.
                    androidx.compose.material3.TimePicker(
                        state = clock,
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.TimePickerDefaults.colors(
                            clockDialColor = colors.glassTint,
                            selectorColor = colors.darkBackground,
                            clockDialSelectedContentColor = colors.lightIcon,
                            clockDialUnselectedContentColor = colors.primaryText,
                            periodSelectorBorderColor = colors.primaryText.copy(alpha = 0.15f),
                            periodSelectorSelectedContainerColor = colors.darkBackground,
                            periodSelectorSelectedContentColor = colors.lightIcon,
                            periodSelectorUnselectedContentColor = colors.subtitleText,
                            timeSelectorSelectedContainerColor = colors.darkBackground,
                            timeSelectorSelectedContentColor = colors.lightIcon,
                            timeSelectorUnselectedContainerColor = colors.glassTint,
                            timeSelectorUnselectedContentColor = colors.primaryText
                        )
                    )
                } else {
                    Text(
                        text = "A reminder is sent at a random time between 9:00 AM and 8:59 PM each day.",
                        style = appFont(15, FontWeight.Medium),
                        color = colors.subtitleText
                    )
                }
            }
        },
        confirmButton = {
            DimeTextButton(onClick = { onSave(random, clock.hour, clock.minute) }) {
                Text("Save")
            }
        },
        dismissButton = {
            DimeTextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.primaryText)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewCategoryDialog(
    initialType: TransactionType = TransactionType.EXPENSE,
    editingCategory: Category? = null,
    onDismiss: () -> Unit,
    onSave: (Category) -> Unit
) {
    val isEditing = editingCategory != null
    var name by remember(editingCategory?.id) { mutableStateOf(editingCategory?.name ?: "") }
    var type by remember(editingCategory?.id) { mutableStateOf(editingCategory?.type ?: initialType) }
    var emoji by remember(editingCategory?.id) {
        mutableStateOf(editingCategory?.emoji ?: if (initialType == TransactionType.INCOME) "💰" else "🍔")
    }
    var colorHex by remember(editingCategory?.id) {
        mutableLongStateOf(editingCategory?.colorHex ?: DimeColorPalette.categoryColors.first())
    }
    val colors = BaryaTheme.colors

    DimeAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.primaryBackground,
        shape = RoundedCornerShape(22.dp),
        title = { Text(if (isEditing) "Edit Category" else "New Category", color = colors.primaryText) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = com.dime.tracker.ui.dime.FormSpacing
            ) {
                if (!isEditing) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        com.dime.tracker.ui.dime.GlassSegmentedPicker(type, TransactionType.entries.map { it to it.label }, { type = it })
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CategoryEmojiTile(emoji = emoji, colorHex = colorHex, size = 48.dp, isSelected = true)
                    DimeTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                com.dime.tracker.ui.dime.EmojiPicker(emoji, DimeColorPalette.quickEmojis, { emoji = it }, rows = 2)

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Color", style = appFont(15, FontWeight.Medium), color = colors.subtitleText)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DimeColorPalette.categoryColors.take(16).forEach { candidateColor ->
                            val selected = colorHex == candidateColor
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable { colorHex = candidateColor }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(Color(candidateColor))
                                        .then(
                                            if (selected) Modifier.border(2.5.dp, colors.primaryText, CircleShape)
                                            else Modifier
                                        )
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            DimeTextButton(enabled = name.isNotBlank(), onClick = {
                        onSave(
                            Category(
                                id = editingCategory?.id ?: 0L,
                                name = name.trim(),
                                emoji = emoji,
                                colorHex = colorHex,
                                type = type,
                                isDefault = editingCategory?.isDefault ?: false,
                                systemKey = editingCategory?.systemKey
                            )
                        )
            }) { Text("Save") }
        },
        dismissButton = {
            DimeTextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.primaryText)
            }
        }
    )
}
