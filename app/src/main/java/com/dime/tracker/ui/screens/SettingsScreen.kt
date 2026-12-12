package com.dime.tracker.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.dime.tracker.model.ThemeMode
import com.dime.tracker.model.TransactionType
import com.dime.tracker.ui.components.CategoryEmojiTile
import com.dime.tracker.ui.components.DimeChoicePill
import com.dime.tracker.ui.components.DimeGlassCircleButton
import com.dime.tracker.ui.theme.BaryaTheme
import com.dime.tracker.ui.theme.LocalReducedMotion

private enum class SettingsSubPage {
    ROOT,
    CATEGORIES,
    LEDGER_INPUT,
    DISPLAY_FEEDBACK
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    categories: List<Category>,
    transactionCount: Int,
    debtCount: Int,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onAddCategory: (Category) -> Unit,
    onDeleteCategory: (Long, ((Boolean) -> Unit)?) -> Unit,
    onExportCsv: () -> Unit,
    onResetAllData: () -> Unit,
    modifier: Modifier = Modifier
) {
    var currentPage by rememberSaveable { mutableStateOf(SettingsSubPage.ROOT) }
    var categoryTabType by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }

    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showNumberEntryDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showFontDialog by remember { mutableStateOf(false) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }
    var showPasscodeDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var categoryDeleteError by remember { mutableStateOf<String?>(null) }

    val colors = BaryaTheme.colors
    val reduceMotion = LocalReducedMotion.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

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
                transactionCount = transactionCount,
                debtCount = debtCount,
                navBottom = navBottom,
                onOpenCurrency = { showCurrencyDialog = true },
                onOpenCategories = { currentPage = SettingsSubPage.CATEGORIES },
                onOpenLedgerInput = { currentPage = SettingsSubPage.LEDGER_INPUT },
                onOpenTheme = { showThemeDialog = true },
                onOpenFont = { showFontDialog = true },
                onOpenDisplayFeedback = { currentPage = SettingsSubPage.DISPLAY_FEEDBACK },
                onOpenPasscode = { showPasscodeDialog = true },
                onExportCsv = onExportCsv,
                onOpenResetConfirm = { showResetConfirm = true }
            )

            SettingsSubPage.CATEGORIES -> SettingsCategoriesSubPage(
                categories = categories,
                selectedType = categoryTabType,
                onSelectType = { categoryTabType = it },
                navBottom = navBottom,
                onBack = { currentPage = SettingsSubPage.ROOT },
                onOpenNewCategory = { showNewCategoryDialog = true },
                onDeleteCategory = { cat ->
                    onDeleteCategory(cat.id) { deleted ->
                        if (!deleted) {
                            categoryDeleteError = "Cannot delete '${cat.name}' because existing logs use it."
                        }
                    }
                }
            )

            SettingsSubPage.LEDGER_INPUT -> SettingsLedgerInputSubPage(
                settings = settings,
                navBottom = navBottom,
                onBack = { currentPage = SettingsSubPage.ROOT },
                onUpdateSettings = onUpdateSettings,
                onOpenNumberEntry = { showNumberEntryDialog = true }
            )

            SettingsSubPage.DISPLAY_FEEDBACK -> SettingsDisplayFeedbackSubPage(
                settings = settings,
                navBottom = navBottom,
                onBack = { currentPage = SettingsSubPage.ROOT },
                onUpdateSettings = onUpdateSettings
            )
        }
    }

    if (showCurrencyDialog) {
        AlertDialog(
            onDismissRequest = { showCurrencyDialog = false },
            containerColor = colors.primaryBackground,
            shape = MaterialTheme.shapes.large,
            title = { Text("Primary Currency", color = colors.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CurrencyOption.entries.forEach { option ->
                        val active = option.code == settings.currencyCode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(if (active) colors.secondaryBackground else Color.Transparent)
                                .clickable {
                                    onUpdateSettings { it.copy(currencyCode = option.code) }
                                    showCurrencyDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${option.symbol}  ${option.displayName}",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = colors.primaryText
                            )
                            Text(
                                text = option.code,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.subtitleText
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCurrencyDialog = false }) {
                    Text("Done", color = colors.primaryText)
                }
            }
        )
    }

    if (showNumberEntryDialog) {
        AlertDialog(
            onDismissRequest = { showNumberEntryDialog = false },
            containerColor = colors.primaryBackground,
            shape = MaterialTheme.shapes.large,
            title = { Text("Number Entry", color = colors.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumberEntryMode.entries.forEach { mode ->
                        val active = settings.numberEntryMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(if (active) colors.secondaryBackground else Color.Transparent)
                                .clickable {
                                    onUpdateSettings { it.copy(numberEntryMode = mode) }
                                    showNumberEntryDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = colors.primaryText
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNumberEntryDialog = false }) {
                    Text("Done", color = colors.primaryText)
                }
            }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            containerColor = colors.primaryBackground,
            shape = MaterialTheme.shapes.large,
            title = { Text("Theme", color = colors.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        val active = settings.themeMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(if (active) colors.secondaryBackground else Color.Transparent)
                                .clickable {
                                    onUpdateSettings { it.copy(themeMode = mode) }
                                    showThemeDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = colors.primaryText
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text("Done", color = colors.primaryText)
                }
            }
        )
    }

    if (showFontDialog) {
        AlertDialog(
            onDismissRequest = { showFontDialog = false },
            containerColor = colors.primaryBackground,
            shape = MaterialTheme.shapes.large,
            title = { Text("Typography", color = colors.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppFontChoice.entries.forEach { choice ->
                        val active = settings.appFont == choice
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(if (active) colors.secondaryBackground else Color.Transparent)
                                .clickable {
                                    onUpdateSettings { it.copy(appFont = choice) }
                                    showFontDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = choice.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = colors.primaryText
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFontDialog = false }) {
                    Text("Done", color = colors.primaryText)
                }
            }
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
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasscodeDialog = false },
            containerColor = colors.primaryBackground,
            shape = MaterialTheme.shapes.large,
            title = {
                Text(
                    text = if (settings.passcode.isEmpty()) "Set 4-Digit PIN" else "Update or Remove PIN",
                    color = colors.primaryText
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Protect your logs, budgets, and debts when opening Barya.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.subtitleText
                    )
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin = it },
                        label = { Text("4-Digit PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (settings.passcode.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                onUpdateSettings { it.copy(passcode = "") }
                                showPasscodeDialog = false
                            }
                        ) {
                            Text("Turn Off PIN", color = colors.alertRed)
                        }
                    }
                }
            },
            confirmButton = {
                Surface(
                    shape = CircleShape,
                    color = if (pin.length == 4) colors.darkBackground else colors.secondaryBackground,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = pin.length == 4) {
                            onUpdateSettings { it.copy(passcode = pin) }
                            showPasscodeDialog = false
                        }
                ) {
                    Text(
                        text = "Save PIN",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (pin.length == 4) colors.lightIcon else colors.subtitleText,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasscodeDialog = false }) {
                    Text("Cancel", color = colors.subtitleText)
                }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = colors.primaryBackground,
            shape = MaterialTheme.shapes.large,
            title = { Text("Erase All Data?", color = colors.primaryText) },
            text = {
                Text(
                    text = "This permanently deletes all logged transactions, budgets, and debts on this device.",
                    color = colors.subtitleText
                )
            },
            confirmButton = {
                Surface(
                    shape = CircleShape,
                    color = colors.alertRed,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            onResetAllData()
                            showResetConfirm = false
                        }
                ) {
                    Text(
                        text = "Erase",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel", color = colors.subtitleText)
                }
            }
        )
    }

    if (categoryDeleteError != null) {
        AlertDialog(
            onDismissRequest = { categoryDeleteError = null },
            containerColor = colors.primaryBackground,
            shape = MaterialTheme.shapes.large,
            title = { Text("Category in Use", color = colors.primaryText) },
            text = { Text(categoryDeleteError!!, color = colors.subtitleText) },
            confirmButton = {
                TextButton(onClick = { categoryDeleteError = null }) {
                    Text("OK", color = colors.primaryText)
                }
            }
        )
    }
}

@Composable
private fun SettingsRootContent(
    settings: AppSettings,
    categoryCount: Int,
    transactionCount: Int,
    debtCount: Int,
    navBottom: Dp,
    onOpenCurrency: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenLedgerInput: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenFont: () -> Unit,
    onOpenDisplayFeedback: () -> Unit,
    onOpenPasscode: () -> Unit,
    onExportCsv: () -> Unit,
    onOpenResetConfirm: () -> Unit
) {
    val colors = BaryaTheme.colors
    val currency = settings.currency

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 14.dp,
            bottom = navBottom + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "settings_header") {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = colors.primaryText,
                modifier = Modifier.semantics { heading() }
            )
        }

        // Section 1: General (Core setup & categories — 3 clean navigation rows)
        item(key = "section_general") {
            DimeSettingsSection(title = "General") {
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_currency,
                    badgeColor = colors.badgeMint,
                    title = "Primary Currency",
                    trailingValue = "${currency.code} (${currency.symbol})",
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
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_sliders,
                    badgeColor = colors.badgeSalmon,
                    title = "Ledger & Input",
                    trailingValue = "${settings.numberEntryMode.shortLabel} · ${if (settings.startWeekOnMonday) "Mon" else "Sun"}",
                    onClick = onOpenLedgerInput
                )
            }
        }

        // Section 2: Appearance & Feel (Theme, font & display preferences — 3 clean navigation rows)
        item(key = "section_appearance") {
            DimeSettingsSection(title = "Appearance & Feel") {
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_theme,
                    badgeColor = colors.badgeBlue,
                    title = "Theme",
                    trailingValue = settings.themeMode.label,
                    onClick = onOpenTheme
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_font,
                    badgeColor = colors.badgeMagenta,
                    title = "Typography",
                    trailingValue = settings.appFont.shortLabel,
                    onClick = onOpenFont
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_sparkles,
                    badgeColor = colors.badgeRoyal,
                    title = "Display & Feedback",
                    trailingValue = if (settings.showCents) "Cents On" else "Whole",
                    onClick = onOpenDisplayFeedback
                )
            }
        }

        // Section 3: Privacy & Data (PIN security, CSV export & data reset — 3 clean rows)
        item(key = "section_privacy_data") {
            val totalRecords = transactionCount + debtCount
            DimeSettingsSection(title = "Privacy & Data") {
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_lock,
                    badgeColor = colors.badgePeriwinkle,
                    title = "App Lock (PIN)",
                    trailingValue = if (settings.passcode.isNotEmpty()) "PIN On" else "Off",
                    onClick = onOpenPasscode
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_export,
                    badgeColor = colors.badgePlum,
                    title = "Export CSV",
                    trailingValue = "$transactionCount logs",
                    onClick = onExportCsv
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_trash,
                    badgeColor = colors.badgePink,
                    title = "Erase All Data",
                    trailingValue = if (totalRecords > 0) "$totalRecords items" else null,
                    onClick = onOpenResetConfirm
                )
            }
        }

        item(key = "settings_footer") {
            Text(
                text = stringResource(R.string.barya_footer),
                style = MaterialTheme.typography.labelMedium,
                color = colors.subtitleText,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )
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
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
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
            start = 20.dp,
            end = 20.dp,
            top = 14.dp,
            bottom = navBottom + 96.dp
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
            Surface(
                shape = CircleShape,
                color = colors.secondaryBackground,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(4.dp)) {
                    TransactionType.entries.forEach { candidate ->
                        val active = selectedType == candidate
                        val count = if (candidate == TransactionType.EXPENSE) expenseCount else incomeCount
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .semantics { selected = active }
                                .clip(CircleShape)
                                .background(if (active) colors.primaryBackground else Color.Transparent)
                                .clickable(role = Role.Tab) { onSelectType(candidate) }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${candidate.label} ($count)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) colors.primaryText else colors.subtitleText
                            )
                        }
                    }
                }
            }
        }

        item(key = "cat_list_card") {
            DimeSettingsSection(title = "${selectedType.label} Categories") {
                visibleCategories.forEachIndexed { idx, cat ->
                    if (idx > 0) SettingsRowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryEmojiTile(emoji = cat.emoji, colorHex = cat.colorHex, size = 36.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = cat.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.primaryText,
                            modifier = Modifier.weight(1f)
                        )
                        if (cat.isDefault) {
                            Text(
                                text = "Default",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.subtitleText
                            )
                        } else {
                            IconButton(
                                onClick = { onDeleteCategory(cat) },
                                modifier = Modifier.size(36.dp)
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
private fun SettingsLedgerInputSubPage(
    settings: AppSettings,
    navBottom: Dp,
    onBack: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenNumberEntry: () -> Unit
) {
    val colors = BaryaTheme.colors

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 14.dp,
            bottom = navBottom + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "ledger_header") {
            SettingsSubPageHeader(
                title = "Ledger & Input",
                onBack = onBack
            )
        }

        item(key = "ledger_rules") {
            DimeSettingsSection(title = "Ledger Rules") {
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_banknote,
                    badgeColor = colors.badgeLeaf,
                    title = "Income Tracking",
                    checked = settings.incomeTracking,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(incomeTracking = checked) } }
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_sun,
                    badgeColor = colors.badgeOcean,
                    title = "Upcoming Logs",
                    checked = settings.showUpcomingLogs,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showUpcomingLogs = checked) } }
                )
                SettingsRowDivider()
                DimeSettingsRow(
                    iconRes = R.drawable.ic_calendar,
                    badgeColor = colors.badgeApricot,
                    title = "First Day of Week",
                    trailingValue = if (settings.startWeekOnMonday) "Monday" else "Sunday",
                    onClick = {
                        onUpdateSettings { it.copy(startWeekOnMonday = !it.startWeekOnMonday) }
                    }
                )
            }
        }

        item(key = "keypad_entry") {
            DimeSettingsSection(title = "Keypad & Entry") {
                DimeSettingsRow(
                    iconRes = R.drawable.ic_sf_keyboard,
                    badgeColor = colors.badgeSalmon,
                    title = "Number Entry",
                    trailingValue = settings.numberEntryMode.shortLabel,
                    onClick = onOpenNumberEntry
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_calculator,
                    badgeColor = colors.badgeBlue,
                    title = "Inline Calculator",
                    checked = settings.showCalculator,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showCalculator = checked) } }
                )
            }
        }
    }
}

@Composable
private fun SettingsDisplayFeedbackSubPage(
    settings: AppSettings,
    navBottom: Dp,
    onBack: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit
) {
    val colors = BaryaTheme.colors

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 14.dp,
            bottom = navBottom + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "display_header") {
            SettingsSubPageHeader(
                title = "Display & Feedback",
                onBack = onBack
            )
        }

        item(key = "amount_formatting") {
            DimeSettingsSection(title = "Amount Formatting") {
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_cents,
                    badgeColor = colors.badgeDustyRose,
                    title = "Display Cents",
                    checked = settings.showCents,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showCents = checked) } }
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_plusminus,
                    badgeColor = colors.badgeCoral,
                    title = "Display +/- Symbol",
                    checked = settings.showPlusMinusSign,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showPlusMinusSign = checked) } }
                )
            }
        }

        item(key = "charts_motion") {
            DimeSettingsSection(title = "Charts & Motion") {
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_sparkline,
                    badgeColor = colors.badgeOrange,
                    title = "Log Sparkline",
                    checked = settings.showLogLineGraph,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showLogLineGraph = checked) } }
                )
                SettingsRowDivider()
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_sparkles,
                    badgeColor = colors.badgeRoyal,
                    title = "Animated Charts",
                    checked = settings.animatedCharts,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(animatedCharts = checked) } }
                )
            }
        }

        item(key = "tactile_feedback") {
            DimeSettingsSection(title = "Tactile") {
                DimeSettingsToggleRow(
                    iconRes = R.drawable.ic_sf_haptics,
                    badgeColor = colors.badgeBlue,
                    title = "Haptic Feedback",
                    checked = settings.hapticsEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(hapticsEnabled = checked) } }
                )
            }
        }
    }
}

@Composable
private fun DimeSettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = BaryaTheme.colors.subtitleText,
            modifier = Modifier
                .padding(start = 6.dp)
                .semantics { heading() }
        )
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = BaryaTheme.colors.settingsBackground,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 56.dp, end = 14.dp),
        color = BaryaTheme.colors.outline.copy(alpha = 0.65f)
    )
}

/**
 * Exact 1:1 Dime `SettingsRowView` (`SettingsView.swift` lines 868–918):
 * 30dp x 30dp rounded square (8dp radius) colored badge with pure-white monochrome vector icon.
 */
@Composable
private fun DimeSettingsRow(
    @DrawableRes iconRes: Int,
    badgeColor: Color,
    title: String,
    trailingValue: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(badgeColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(17.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = BaryaTheme.colors.primaryText,
            modifier = Modifier.weight(1f)
        )

        if (trailingValue != null) {
            Text(
                text = trailingValue,
                style = MaterialTheme.typography.bodyMedium,
                color = BaryaTheme.colors.darkIcon.copy(alpha = 0.6f)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }

        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = BaryaTheme.colors.darkIcon.copy(alpha = 0.55f),
            modifier = Modifier.size(16.dp)
        )
    }
}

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
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 7.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(badgeColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(17.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = BaryaTheme.colors.primaryText,
            modifier = Modifier.weight(1f)
        )

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = BaryaTheme.colors.switchGreen
            )
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewCategoryDialog(
    initialType: TransactionType = TransactionType.EXPENSE,
    onDismiss: () -> Unit,
    onSave: (Category) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(initialType) }
    var emoji by remember { mutableStateOf(if (initialType == TransactionType.INCOME) "💰" else "🍔") }
    var colorHex by remember { mutableLongStateOf(DimeColorPalette.categoryColors.first()) }
    val colors = BaryaTheme.colors

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.primaryBackground,
        shape = MaterialTheme.shapes.large,
        title = { Text("New Category", color = colors.primaryText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransactionType.entries.forEach { t ->
                        DimeChoicePill(
                            label = t.label,
                            isSelected = type == t,
                            onClick = { type = t }
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CategoryEmojiTile(emoji = emoji, colorHex = colorHex, size = 48.dp, isSelected = true)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Category Name") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Emoji", style = MaterialTheme.typography.labelLarge, color = colors.subtitleText)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DimeColorPalette.quickEmojis.forEach { candidate ->
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    if (emoji == candidate) colors.darkBackground
                                    else colors.secondaryBackground
                                )
                                .clickable { emoji = candidate },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = candidate, fontSize = 18.sp)
                        }
                    }
                }

                Text("Dime Palette", style = MaterialTheme.typography.labelLarge, color = colors.subtitleText)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DimeColorPalette.categoryColors.take(16).forEach { candidateColor ->
                        val selected = colorHex == candidateColor
                        Box(
                            modifier = Modifier
                                .size(28.dp)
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
            }
        },
        confirmButton = {
            Surface(
                shape = CircleShape,
                color = if (name.isNotBlank()) colors.darkBackground else colors.secondaryBackground,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(enabled = name.isNotBlank()) {
                        onSave(
                            Category(
                                name = name.trim(),
                                emoji = emoji,
                                colorHex = colorHex,
                                type = type,
                                isDefault = false
                            )
                        )
                    }
            ) {
                Text(
                    text = "Create",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (name.isNotBlank()) colors.lightIcon else colors.subtitleText,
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
