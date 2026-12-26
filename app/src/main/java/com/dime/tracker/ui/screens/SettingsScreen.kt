package com.dime.tracker.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton

import androidx.compose.material3.Text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.dime.tracker.R
import com.dime.tracker.data.AutoBackupState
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
import com.dime.tracker.ui.dime.SettingsActionRow
import com.dime.tracker.ui.dime.SettingsCardRadius
import com.dime.tracker.ui.dime.SettingsHairline
import com.dime.tracker.ui.dime.SettingsHeading
import com.dime.tracker.ui.dime.SettingsInfoRow
import com.dime.tracker.ui.dime.SettingsLinkRow
import com.dime.tracker.ui.dime.SettingsSection
import com.dime.tracker.ui.dime.SettingsSwitchRow
import com.dime.tracker.ui.dime.appFont
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import com.dime.tracker.ui.dime.DimeAlertDialog
import com.dime.tracker.ui.dime.DimeTextButton
import com.dime.tracker.ui.dime.DimeTextField
import com.dime.tracker.ui.dime.glassTint
import com.dime.tracker.ui.theme.BaryaTheme
import com.dime.tracker.ui.theme.LocalReducedMotion
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SettingsSubPage {
    ROOT,
    CATEGORIES,
    ADVANCED
}

/** Asked for by the "Notifications Are Off" row rather than by one of the reminder switches. */
private const val TURN_ON_NOTIFICATIONS = "turnOn"

@Composable
fun SettingsScreen(
    settings: AppSettings,
    categories: List<Category>,
    transactionCount: Int,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onAddCategory: (Category) -> Unit,
    onUpdateCategory: (Category) -> Unit = {},
    /** Deletes a category, moving its entries to another one (null: it has none). [onResult]: whether it was deleted. */
    onDeleteCategory: (categoryId: Long, moveToId: Long?, onResult: (Boolean) -> Unit) -> Unit,
    onResetAllData: () -> Unit,
    modifier: Modifier = Modifier,
    biometricAvailable: Boolean = false,
    onExportBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onExportSpreadsheet: () -> Unit = {},
    onBuyCoffee: () -> Unit = {},
    /** When a backup was last saved (millis), or 0. */
    lastBackupAt: Long = 0L,
    /** Test copy only: fills the app with sample entries, accounts and managed money. Null hides the row. */
    onLoadSampleData: (() -> Unit)? = null,
    /** How many entries each category has, by its id. */
    categoryUse: Map<Long, Int> = emptyMap(),
    autoBackup: AutoBackupState = AutoBackupState(),
    onChooseBackupFolder: () -> Unit = {},
    onTurnOffAutoBackup: () -> Unit = {}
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
    var categoryNotDeleted by rememberSaveable { mutableStateOf<String?>(null) }
    var showAutoBackupDialog by rememberSaveable { mutableStateOf(false) }

    val colors = BaryaTheme.colors
    val reduceMotion = LocalReducedMotion.current
    // Kept here, so coming back from Categories or Advanced returns to the same place.
    val rootScroll = rememberLazyListState()
    val context = LocalContext.current
    val activity = LocalActivity.current
    var pendingPermissionKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Read again on every return: they may have been turned on or off in the phone's settings.
    var notificationsOn by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationsOn = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    // Android asks until it's refused twice. This is true after the first refusal only, so when it's false both before and
    // after asking, nothing was refused just now: Android no longer asks, or the question was left unanswered.
    fun refusedOnce() = activity != null &&
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
    var refusedBefore by rememberSaveable { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsOn = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!granted && !refusedBefore && !refusedOnce()) {
            // A switch stays on: the row at the top of its group says what's missing, and leads to the phone's settings.
            if (pendingPermissionKey == TURN_ON_NOTIFICATIONS) openNotificationSettings(context)
        } else if (!granted) {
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

    /** Whether there was a permission to ask for. */
    fun requestNotificationsIfNeeded(key: String): Boolean {
        BaryaReminderScheduler.ensureChannels(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            BaryaReminderScheduler.hasNotificationPermission(context)
        ) return false
        pendingPermissionKey = key
        refusedBefore = refusedOnce()
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        return true
    }

    fun turnOnNotifications() {
        if (!requestNotificationsIfNeeded(TURN_ON_NOTIFICATIONS)) openNotificationSettings(context)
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
                scroll = rootScroll,
                categoryCount = categories.size,
                onOpenCurrency = { showCurrencyDialog = true },
                onOpenCategories = { currentPage = SettingsSubPage.CATEGORIES },
                onOpenAdvanced = { currentPage = SettingsSubPage.ADVANCED },
                onOpenTheme = { showThemeDialog = true },
                onOpenLicenses = { showLicensesDialog = true },
                onBuyCoffee = onBuyCoffee,
                onOpenPasscode = { showPasscodeDialog = true },
                onOpenResetConfirm = { showResetConfirm = true },
                notificationsOn = notificationsOn,
                onTurnOnNotifications = ::turnOnNotifications,
                onToggleReminder = ::toggleReminder,
                onOpenReminderTime = { showReminderDialog = true },
                onUpdateSettings = onUpdateSettings,
                onToggleNotificationSetting = ::toggleNotificationSetting,
                biometricAvailable = biometricAvailable,
                onOpenAutoLock = { showAutoLockDialog = true },
                // An automatic copy is a backup too.
                lastBackupAt = maxOf(lastBackupAt, autoBackup.lastAtMillis),
                onExportBackup = onExportBackup,
                autoBackup = autoBackup,
                onOpenAutoBackup = { showAutoBackupDialog = true },
                onExportSpreadsheet = onExportSpreadsheet,
                hasEntries = transactionCount > 0,
                onRestoreBackup = { showRestoreConfirm = true },
                onLoadSampleData = onLoadSampleData
            )

            SettingsSubPage.CATEGORIES -> SettingsCategoriesSubPage(
                categories = categories,
                selectedType = categoryTabType,
                onSelectType = { categoryTabType = it },
                onBack = { currentPage = SettingsSubPage.ROOT },
                onOpenNewCategory = { showNewCategoryDialog = true },
                onEditCategory = { editingCategory = it },
                onDeleteCategory = { deletingCategory = it }
            )

            SettingsSubPage.ADVANCED -> SettingsAdvancedSubPage(
                settings = settings,
                onBack = { currentPage = SettingsSubPage.ROOT },
                onOpenFont = { showFontDialog = true },
                onOpenWeekStart = { showWeekStartDialog = true },
                onOpenNumberEntry = { showNumberEntryDialog = true },
                onOpenWidgetStyle = { showWidgetStyleDialog = true },
                onUpdateSettings = onUpdateSettings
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
        ThemeDialog(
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
        PinDialog(
            title = if (settings.hasPasscode) "Update or Remove PIN" else "Set 4-Digit PIN",
            message = "Protect your logs, budgets, and debts when opening Barya.",
            saveLabel = "Save PIN",
            current = settings.passcode,
            onDismiss = { showPasscodeDialog = false },
            onTurnOff = if (!settings.hasPasscode) null else ({
                com.dime.tracker.data.SettingsStore.prefs(context).edit()
                    .remove(com.dime.tracker.data.SettingsStore.KEY_PIN_FAILED_ATTEMPTS)
                    .remove(com.dime.tracker.data.SettingsStore.KEY_PIN_LOCKOUT_UNTIL)
                    .apply()
                onUpdateSettings { it.copy(passcode = "", biometricUnlock = false) }
                showPasscodeDialog = false
            }),
            onSave = { hashed ->
                onUpdateSettings { it.copy(passcode = hashed) }
                showPasscodeDialog = false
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
        DeleteCategoryDialog(
            category = cat,
            entries = categoryUse[cat.id] ?: 0,
            others = categories.filter { it.type == cat.type && it.systemKey == null && it.id != cat.id },
            onDismiss = { deletingCategory = null },
            onDelete = { moveToId ->
                deletingCategory = null
                onDeleteCategory(cat.id, moveToId) { deleted -> if (!deleted) categoryNotDeleted = cat.name }
            }
        )
    }

    categoryNotDeleted?.let { name ->
        DimeAlertDialog(
            onDismissRequest = { categoryNotDeleted = null },
            title = { Text("Category Not Deleted") },
            text = { Text("\"$name\" couldn't be deleted, and nothing was changed. Try again.") },
            confirmButton = { DimeTextButton(onClick = { categoryNotDeleted = null }) { Text("OK") } }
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

    if (showAutoBackupDialog) {
        AutoBackupDialog(
            state = autoBackup,
            onDismiss = { showAutoBackupDialog = false },
            onChooseFolder = {
                showAutoBackupDialog = false
                onChooseBackupFolder()
            },
            onTurnOff = {
                showAutoBackupDialog = false
                onTurnOffAutoBackup()
            }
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

/** The app's own page in the phone's settings, where its notifications are turned on. */
private fun openNotificationSettings(context: Context) {
    val page = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(page) }.onFailure {
        // Not every phone has that page; all have the one about the app.
        val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        runCatching { context.startActivity(app) }
    }
}

/**
 * Sets a 4-digit PIN; when there is one already ([current], its hash), it's asked for first and can be turned off.
 * A new PIN is typed twice: it's hidden and can't be reset, so one slip would lock the user out for good.
 */
@Composable
internal fun PinDialog(
    title: String,
    message: String,
    saveLabel: String,
    onDismiss: () -> Unit,
    onSave: (hashed: String) -> Unit,
    current: String = "",
    onTurnOff: (() -> Unit)? = null
) {
    val colors = BaryaTheme.colors
    var verified by rememberSaveable { mutableStateOf(current.isEmpty()) }
    // The new PIN, typed once so far. Like [typed], it's never saved with the screen.
    var chosen by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    // Hashing and checking are slow on purpose (key stretching), so they run off the main thread.
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun next() {
        if (typed.length < 4 || busy) return
        val pin = typed
        when {
            !verified -> {
                busy = true
                scope.launch {
                    verified = withContext(Dispatchers.Default) { PinHasher.verify(pin, current) }
                    error = if (verified) null else "Incorrect PIN. Try again."
                    typed = ""
                    busy = false
                }
            }
            chosen == null -> {
                chosen = pin
                error = null
                typed = ""
            }
            chosen != pin -> {
                // Either one may be the slip, so both are typed again.
                chosen = null
                error = "The PINs don't match. Try again."
                typed = ""
            }
            else -> {
                busy = true
                scope.launch {
                    try {
                        onSave(withContext(Dispatchers.Default) { PinHasher.hash(pin) })
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }

    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (!verified) "Verify Current PIN" else if (chosen == null) title else "Confirm PIN") },
        text = {
            // Scrolls when the keyboard leaves too little room.
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = error ?: when {
                        !verified -> "Enter your current 4-digit PIN to change or turn off App Lock."
                        chosen == null -> message
                        else -> "Enter the same PIN again."
                    },
                    style = appFont(15, FontWeight.Medium),
                    color = if (error != null) colors.alertRed else colors.subtitleText,
                    // The field empties at each step: a screen reader says why.
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                // The same field at every step, so the keyboard stays up.
                DimeTextField(
                    value = typed,
                    onValueChange = { if (!busy && it.length <= 4 && it.all(Char::isDigit)) typed = it },
                    label = { Text(if (!verified) "Current 4-Digit PIN" else if (chosen == null) "New PIN" else "Confirm PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (typed.length == 4) next() else defaultKeyboardAction(ImeAction.Done) }),
                    modifier = Modifier.fillMaxWidth()
                )
                if (verified) Text(
                    text = "A forgotten PIN can't be recovered or reset.",
                    style = appFont(15, FontWeight.SemiBold),
                    color = colors.primaryText
                )
                if (verified && chosen == null && onTurnOff != null) {
                    DimeTextButton(onClick = onTurnOff) { Text("Turn Off PIN", color = colors.alertRed) }
                }
            }
        },
        confirmButton = {
            DimeTextButton(enabled = typed.length == 4 && !busy, onClick = ::next) {
                Text(
                    when {
                        !verified -> if (busy) "Checking…" else "Continue"
                        chosen == null -> "Continue"
                        else -> if (busy) "Saving…" else saveLabel
                    }
                )
            }
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Asks before deleting [category], and which of the [others] its [entries] go to: an entry always has a category. */
@Composable
private fun DeleteCategoryDialog(
    category: Category,
    entries: Int,
    others: List<Category>,
    onDismiss: () -> Unit,
    onDelete: (moveToId: Long?) -> Unit
) {
    if (others.isEmpty()) {
        DimeAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Last Category") },
            text = {
                Text("\"${category.name}\" can't be deleted. It's the only ${category.type.label.lowercase()} category left, and every entry needs one. Add another first.")
            },
            confirmButton = { DimeTextButton(onClick = onDismiss) { Text("OK") } }
        )
        return
    }
    val message = "\"${category.name}\" will be deleted, along with any budget set for it. This can't be undone."
    if (entries == 0) {
        com.dime.tracker.ui.dime.DeleteDialog("Delete Category?", message, onDismiss, onDelete = { onDelete(null) })
        return
    }
    val colors = BaryaTheme.colors
    // Nothing is picked at first, so the entries never go somewhere the user didn't choose.
    var moveTo by remember { mutableStateOf<Long?>(null) }
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete Category?") },
        text = {
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(message)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Move $entries ${if (entries == 1) "entry" else "entries"} to…",
                        style = appFont(15, FontWeight.SemiBold),
                        color = colors.primaryText,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp).semantics { heading() }
                    )
                    others.forEach { other ->
                        com.dime.tracker.ui.dime.ChoiceRow("${other.emoji} ${other.name}", selected = other.id == moveTo, onClick = { moveTo = other.id })
                    }
                }
            }
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            DimeTextButton(
                enabled = moveTo != null,
                onClick = { onDelete(moveTo) },
                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = colors.alertRed)
            ) { Text("Delete") }
        }
    )
}

/** What automatic backups are, and choosing their folder; once on, where they go and turning them off. */
@Composable
private fun AutoBackupDialog(state: AutoBackupState, onDismiss: () -> Unit, onChooseFolder: () -> Unit, onTurnOff: () -> Unit) {
    val colors = BaryaTheme.colors
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Automatic Backup") },
        text = {
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing, modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (state.failed) Text(AUTO_BACKUP_FAILED, style = appFont(15, FontWeight.Medium), color = colors.alertRed)
                if (state.isOn) com.dime.tracker.ui.dime.FormCard {
                    SettingsInfoRow(R.drawable.ic_sf_tray, colors.badgeBlue, "Folder", state.folderName ?: "Chosen")
                    SettingsHairline()
                    SettingsInfoRow(R.drawable.ic_sf_calendar, colors.badgeMint, "Last Saved", lastBackupLabel(state.lastAtMillis))
                }
                Text(
                    text = (if (state.isOn) "Saves a copy once a day when something changed." else "Saves a copy to a folder you choose, once a day when something changed.") +
                        " The last 7 are kept. The copies stay on this phone, so also keep one somewhere else from time to time.",
                    style = appFont(15, FontWeight.Medium),
                    color = colors.subtitleText
                )
                if (state.isOn) DimeTextButton(onClick = onTurnOff) { Text("Turn Off", color = colors.alertRed) }
            }
        },
        // Alone on its line: beside another button the label doesn't fit a narrow phone.
        confirmButton = { DimeTextButton(onClick = onChooseFolder) { Text(if (state.isOn) "Change Folder" else "Choose Folder") } }
    )
}

private const val AUTO_BACKUP_FAILED = "Couldn't save. Choose the folder again."

/** Every currency, the chosen one first, to search by name or code. */
@Composable
private fun CurrencyDialog(selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = remember(selected) { CurrencyOption.entries.sortedByDescending { it.code == selected } }
    val shown = remember(all, query) {
        val q = query.trim()
        if (q.isEmpty()) all else all.filter { it.code.contains(q, true) || it.displayName.contains(q, true) }
    }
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
                    items(shown.size, key = { shown[it].code }, contentType = { "currency_row" }) { i ->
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

/** Every theme, each shown in its own colours. */
@Composable
private fun ThemeDialog(selected: ThemeMode, onSelect: (ThemeMode) -> Unit, onDismiss: () -> Unit) {
    val colors = BaryaTheme.colors
    val night = isSystemInDarkTheme()
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Theme", color = colors.primaryText) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    val chosen = mode == selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (chosen) colors.primaryText.copy(alpha = 0.06f) else Color.Transparent)
                            .selectable(chosen, role = Role.RadioButton) { onSelect(mode); onDismiss() }
                            .heightIn(min = 68.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        ThemeSwatch(themeLook(mode, night))
                        Column(Modifier.weight(1f)) {
                            Text(mode.label, style = appFont(17, if (chosen) FontWeight.SemiBold else FontWeight.Medium), color = colors.primaryText)
                            if (mode == ThemeMode.SYSTEM) Text("Follows your phone's light or dark mode", style = appFont(13), color = colors.subtitleText)
                        }
                        if (chosen) Icon(painterResource(R.drawable.ic_sf_checkmark), null, tint = colors.primaryText, modifier = Modifier.size(16.dp))
                    }
                }
            }
        },
        confirmButton = { DimeTextButton(onClick = onDismiss) { Text("Done") } }
    )
}

private class ThemeLook(val page: Color, val card: Color, val ink: Color, val button: Color)

/** The colours Theme.kt gives each theme's page, cards, text and buttons. */
private fun themeLook(mode: ThemeMode, night: Boolean): ThemeLook = when (mode) {
    ThemeMode.LIGHT -> ThemeLook(Color(0xFFE6E7EC), Color(0xFFFFFFFF), Color(0xFF010101), Color(0xFF3C3C3C))
    ThemeMode.DARK -> ThemeLook(Color(0xFF000000), Color(0xFF1C1C1E), Color(0xFFFFFFFF), Color(0xFFFFFFFF))
    ThemeMode.PINK -> ThemeLook(Color(0xFFFCF5EE), Color(0xFFFFFAF6), Color(0xFF3A1424), Color(0xFFC83B70))
    ThemeMode.COASTAL -> ThemeLook(Color(0xFFEAE0CF), Color(0xFFF7F2E8), Color(0xFF213448), Color(0xFF213448))
    ThemeMode.SYSTEM -> themeLook(if (night) ThemeMode.DARK else ThemeMode.LIGHT, night)
}

/** The page, a card on it, and the button colour. */
@Composable
private fun ThemeSwatch(look: ThemeLook) {
    val frame = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .size(76.dp, 48.dp)
            .background(look.page, frame)
            .border(1.dp, BaryaTheme.colors.primaryText.copy(alpha = 0.16f), frame)
            .padding(8.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.size(26.dp, 32.dp).background(look.card, RoundedCornerShape(5.dp)).padding(5.dp)
        ) {
            Box(Modifier.size(16.dp, 2.5.dp).background(look.ink, CircleShape))
            Box(Modifier.size(11.dp, 2.5.dp).background(look.ink, CircleShape))
            Box(Modifier.size(14.dp, 2.5.dp).background(look.ink, CircleShape))
        }
        Box(Modifier.size(22.dp).background(look.button, CircleShape))
    }
}

@Composable
private fun SettingsRootContent(
    settings: AppSettings,
    scroll: LazyListState,
    categoryCount: Int,
    onOpenCurrency: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenLicenses: () -> Unit,
    onBuyCoffee: () -> Unit,
    onOpenPasscode: () -> Unit,
    onOpenResetConfirm: () -> Unit,
    notificationsOn: Boolean,
    onTurnOnNotifications: () -> Unit,
    onToggleReminder: (Boolean) -> Unit,
    onOpenReminderTime: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleNotificationSetting: (Boolean, String, (AppSettings) -> AppSettings) -> Unit,
    biometricAvailable: Boolean,
    onOpenAutoLock: () -> Unit,
    lastBackupAt: Long,
    onExportBackup: () -> Unit,
    autoBackup: AutoBackupState,
    onOpenAutoBackup: () -> Unit,
    onExportSpreadsheet: () -> Unit,
    hasEntries: Boolean,
    onRestoreBackup: () -> Unit,
    onLoadSampleData: (() -> Unit)? = null
) {
    val colors = BaryaTheme.colors
    val currency = settings.currency

    LazyColumn(
        state = scroll,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 16.dp,
            bottom = com.dime.tracker.ui.dime.tabBarClearance()
        ),
        verticalArrangement = Arrangement.spacedBy(28.dp)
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
            SettingsSection("General") {
                SettingsLinkRow(
                    R.drawable.ic_sf_currency, colors.badgeBlue, "Currency",
                    if (currency.symbol.trim() == currency.code) currency.code else "${currency.code} (${currency.symbol})",
                    onClick = onOpenCurrency
                )
                SettingsHairline()
                SettingsLinkRow(R.drawable.ic_dime_budget, colors.badgeMint, "Categories", "$categoryCount", onClick = onOpenCategories)
                SettingsHairline()
                SettingsSwitchRow(R.drawable.ic_sf_banknote, colors.badgeLeaf, "Track Income", settings.incomeTracking) { on ->
                    onUpdateSettings { it.copy(incomeTracking = on) }
                }
                SettingsHairline()
                SettingsLinkRow(R.drawable.ic_sf_theme, colors.badgeIndigo, "Theme", settings.themeMode.label, onClick = onOpenTheme)
                SettingsHairline()
                SettingsLinkRow(R.drawable.tab_settings, colors.badgePeriwinkle, "Advanced", onClick = onOpenAdvanced)
            }
        }

        item(key = "section_reminders") {
            SettingsSection(
                "Reminders",
                "Budget Alerts come at 50%, 80% and 100% of a budget. Bill Reminders come the day before a bill is due."
            ) {
                val wanted = with(settings) { reminderEnabled || budgetAlerts || billReminders || debtReminders || backupReminder }
                if (wanted && !notificationsOn) {
                    SettingsLinkRow(R.drawable.ic_sf_xmark_circle_fill, colors.alertRed, "Notifications Are Off", "Turn On", onClick = onTurnOnNotifications)
                    SettingsHairline()
                }
                SettingsSwitchRow(R.drawable.ic_sf_bell, colors.badgeSalmon, "Daily Reminder", settings.reminderEnabled, onToggleReminder)
                SettingsHairline()
                SettingsLinkRow(
                    R.drawable.ic_sf_sun, colors.badgeBlue, "Reminder Time",
                    if (settings.reminderRandomTime) "Random" else formatReminderTime(settings.reminderHour, settings.reminderMinute),
                    enabled = settings.reminderEnabled,
                    onClick = onOpenReminderTime
                )
                SettingsHairline()
                SettingsSwitchRow(R.drawable.ic_dime_budget, colors.badgeApricot, "Budget Alerts", settings.budgetAlerts) { on ->
                    onToggleNotificationSetting(on, "budgetAlerts") { it.copy(budgetAlerts = on) }
                }
                SettingsHairline()
                SettingsSwitchRow(R.drawable.ic_repeat, colors.badgeOcean, "Bill Reminders", settings.billReminders) { on ->
                    onToggleNotificationSetting(on, "billReminders") { it.copy(billReminders = on) }
                }
                SettingsHairline()
                SettingsSwitchRow(R.drawable.ic_sf_debt, colors.badgeIndigo, "Debt Due Reminders", settings.debtReminders) { on ->
                    onToggleNotificationSetting(on, "debtReminders") { it.copy(debtReminders = on) }
                }
                SettingsHairline()
                SettingsSwitchRow(R.drawable.ic_sf_tray, colors.badgeMint, "Monthly Backup Reminder", settings.backupReminder) { on ->
                    onToggleNotificationSetting(on, "backupReminder") { it.copy(backupReminder = on) }
                }
            }
        }

        item(key = "section_widgets") {
            SettingsSection("Widgets") {
                SettingsSwitchRow(R.drawable.ic_sf_eye_slash, colors.badgeDustyRose, "Hide Amounts", settings.hideWidgetAmounts) { on ->
                    onUpdateSettings { it.copy(hideWidgetAmounts = on) }
                }
            }
        }

        item(key = "section_security") {
            SettingsSection("Security") {
                SettingsLinkRow(R.drawable.ic_sf_lock, colors.badgePeriwinkle, "App Lock (PIN)", if (settings.hasPasscode) "PIN On" else "Off", onClick = onOpenPasscode)
                if (settings.hasPasscode) {
                    SettingsHairline()
                    SettingsLinkRow(R.drawable.ic_sf_sun, colors.badgeBlue, "Auto-Lock", autoLockLabel(settings.autoLockSeconds), onClick = onOpenAutoLock)
                    if (biometricAvailable) {
                        SettingsHairline()
                        SettingsSwitchRow(R.drawable.ic_fingerprint, colors.badgeLeaf, "Unlock with Biometrics", settings.biometricUnlock) { on ->
                            onUpdateSettings { it.copy(biometricUnlock = on) }
                        }
                    }
                }
            }
        }

        item(key = "section_data") {
            SettingsSection(
                "Data",
                "A backup is one file with your entries, budgets, debts, accounts and goals. Restoring one replaces everything now in Barya."
            ) {
                SettingsLinkRow(R.drawable.ic_sf_tray, colors.badgeBlue, "Back Up", lastBackupLabel(lastBackupAt), onClick = onExportBackup)
                SettingsHairline()
                if (autoBackup.failed) SettingsProblemRow(R.drawable.ic_sf_repeat, colors.badgeApricot, "Automatic Backup", AUTO_BACKUP_FAILED, onOpenAutoBackup)
                else SettingsLinkRow(
                    R.drawable.ic_sf_repeat, colors.badgeApricot, "Automatic Backup",
                    if (autoBackup.isOn) autoBackup.folderName ?: "On" else "Off",
                    onClick = onOpenAutoBackup
                )
                SettingsHairline()
                SettingsLinkRow(R.drawable.ic_sf_arrow_up, colors.badgeIndigo, "Restore From Backup", onClick = onRestoreBackup)
                SettingsHairline()
                SettingsLinkRow(R.drawable.ic_sf_export, colors.badgeMint, "Export to Spreadsheet", "CSV", enabled = hasEntries, onClick = onExportSpreadsheet)
            }
        }

        item(key = "section_delete") {
            SettingsSection("Delete") {
                SettingsActionRow("Erase All Data", onOpenResetConfirm)
                if (onLoadSampleData != null) {
                    SettingsHairline(start = 16.dp)
                    SettingsActionRow("Reset to Sample Data (Debug)", onLoadSampleData)
                }
            }
        }

        item(key = "section_support") {
            SettingsSection("Support") {
                SettingsLinkRow(R.drawable.ic_coffee, colors.badgeOrange, "Buy Me a Coffee", onClick = onBuyCoffee)
            }
        }

        item(key = "section_about") {
            SettingsSection("About") {
                SettingsLinkRow(R.drawable.ic_book, colors.badgePeriwinkle, "Open-Source Licenses", onClick = onOpenLicenses)
                SettingsHairline()
                SettingsInfoRow(R.drawable.ic_stat_barya, colors.badgeOcean, "Version", com.dime.tracker.BuildConfig.VERSION_NAME)
            }
        }

        item(key = "settings_footer") {
            Text(
                text = stringResource(R.string.barya_footer),
                style = appFont(15, FontWeight.Medium),
                color = colors.subtitleText,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** A row that opens something, like [SettingsLinkRow], with what went wrong under its title. */
@Composable
private fun SettingsProblemRow(@DrawableRes icon: Int, color: Color, title: String, problem: String, onClick: () -> Unit) {
    val colors = BaryaTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp)
    ) {
        Box(Modifier.size(30.dp).background(color, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(title, style = appFont(17), color = colors.primaryText)
            Text(problem, style = appFont(15), color = colors.alertRed)
        }
        Icon(painterResource(R.drawable.ic_sf_chevron_right), null, tint = colors.darkIcon.copy(alpha = 0.6f), modifier = Modifier.size(8.dp, 14.dp))
    }
}

/** What is set once and seldom again, kept off the main list. */
@Composable
private fun SettingsAdvancedSubPage(
    settings: AppSettings,
    onBack: () -> Unit,
    onOpenFont: () -> Unit,
    onOpenWeekStart: () -> Unit,
    onOpenNumberEntry: () -> Unit,
    onOpenWidgetStyle: () -> Unit,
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
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        item(key = "advanced_header") { SettingsSubPageHeader(title = "Advanced", onBack = onBack) }

        item(key = "advanced_general") {
            SettingsSection("General") {
                SettingsLinkRow(R.drawable.ic_sf_font, colors.badgeMagenta, "Font", settings.appFont.shortLabel, onClick = onOpenFont)
                SettingsHairline()
                SettingsLinkRow(
                    R.drawable.ic_calendar, colors.badgeApricot, "First Day of Week",
                    if (settings.startWeekOnMonday) "Monday" else "Sunday",
                    onClick = onOpenWeekStart
                )
                SettingsHairline()
                SettingsSwitchRow(R.drawable.ic_sf_haptics, colors.badgeCoral, "Haptic Feedback", settings.hapticsEnabled) { on ->
                    onUpdateSettings { it.copy(hapticsEnabled = on) }
                }
            }
        }

        item(key = "advanced_entries") {
            SettingsSection(
                "Entries",
                "Income Raises Budget adds the income you receive to your overall budget."
            ) {
                SettingsLinkRow(R.drawable.ic_sf_keyboard, colors.badgeSalmon, "Number Keypad", settings.numberEntryMode.shortLabel, onClick = onOpenNumberEntry)
                SettingsHairline()
                SettingsSwitchRow(R.drawable.ic_sf_calculator, colors.badgeBlue, "Calculator in Keypad", settings.showCalculator) { on ->
                    onUpdateSettings { it.copy(showCalculator = on) }
                }
                SettingsHairline()
                SettingsSwitchRow(R.drawable.ic_sf_plusminus, colors.badgeCoral, "Show +/- Signs", settings.showPlusMinusSign) { on ->
                    onUpdateSettings { it.copy(showPlusMinusSign = on) }
                }
                SettingsHairline()
                SettingsSwitchRow(R.drawable.ic_sf_sun, colors.badgeOcean, "Show Upcoming Entries", settings.showUpcomingLogs) { on ->
                    onUpdateSettings { it.copy(showUpcomingLogs = on) }
                }
                SettingsHairline()
                SettingsSwitchRow(R.drawable.ic_dime_budget, colors.badgeLeaf, "Income Raises Budget", settings.incomeAddsToBudget) { on ->
                    onUpdateSettings { it.copy(incomeAddsToBudget = on) }
                }
            }
        }

        item(key = "advanced_widgets") {
            SettingsSection("Widgets") {
                SettingsLinkRow(R.drawable.ic_sf_circle_grid_2x2_fill, colors.badgeOcean, "Style", settings.widgetStyle.label, onClick = onOpenWidgetStyle)
            }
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
        )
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
            Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp), contentAlignment = Alignment.Center) {
                com.dime.tracker.ui.dime.GlassSegmentedPicker(
                    selectedType,
                    TransactionType.entries.map { it to "${it.label} (${if (it == TransactionType.EXPENSE) expenseCount else incomeCount})" },
                    onSelectType
                )
            }
        }

        item(key = "cat_list_heading") { SettingsHeading("${selectedType.label} Categories") }

        // One card, made of rows that are only built when they come into view.
        itemsIndexed(visibleCategories, key = { _, cat -> cat.id }, contentType = { _, _ -> "category" }) { idx, cat ->
            val top = if (idx == 0) SettingsCardRadius else 0.dp
            val bottom = if (idx == visibleCategories.lastIndex) SettingsCardRadius else 0.dp
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                    .background(colors.settings)
            ) {
                if (idx > 0) SettingsHairline(start = 64.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Debts & Loans and Managed Funds are the app's own: it relies on them.
                        .then(if (cat.systemKey == null) Modifier.clickable(role = Role.Button, onClickLabel = "Edit") { onEditCategory(cat) } else Modifier)
                        .heightIn(min = 60.dp)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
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
                    if (cat.systemKey != null) {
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
                SettingsSwitchRow(R.drawable.ic_sf_sparkles, colors.badgeMagenta, "Random Time Each Day", random) { random = it }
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
                                // One of the built-in ones becomes the user's own once it's changed.
                                isDefault = false,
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
