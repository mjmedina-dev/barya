package com.dime.tracker.ui.screens

import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField


import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text

import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.R
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Category
import com.dime.tracker.model.CurrencyParts
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.DimeColorPalette
import com.dime.tracker.model.NumberEntryMode
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.ui.components.DimeDualAmountText
import com.dime.tracker.ui.components.DimeGlassCircleButton
import com.dime.tracker.ui.components.DimeNumberPad
import com.dime.tracker.ui.dime.GlassPopoverMenu
import com.dime.tracker.ui.dime.GlassPopoverRow
import com.dime.tracker.ui.dime.GlassSegmentedPicker
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.dime.glass
import com.dime.tracker.ui.dime.glassTint
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import com.dime.tracker.ui.dime.DimeAlertDialog
import com.dime.tracker.ui.dime.DimeDatePicker
import com.dime.tracker.ui.dime.DimeDatePickerDialog
import com.dime.tracker.ui.dime.DimeTextButton
import com.dime.tracker.ui.theme.BaryaTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SHEET_DATE_FMT = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddTransactionSheet(
    editingTransaction: Transaction?,
    initialType: TransactionType = TransactionType.EXPENSE,
    allTransactions: List<Transaction>,
    categories: List<Category>,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSave: (Transaction) -> Unit,
    onDelete: ((Long) -> Unit)?,
    onCreateCategory: (Category, (Long) -> Unit) -> Unit,
    accounts: List<com.dime.tracker.data.Account> = emptyList(),
    /** Ends the series that repeats from this entry. */
    onStopRepeating: (Transaction) -> Unit = {}
) {
    // The entry this one's series repeats from, itself or the one it was logged by, while it still repeats.
    val series = remember(editingTransaction, allTransactions) {
        val root = editingTransaction?.templateId?.let { id -> allTransactions.firstOrNull { it.id == id } } ?: editingTransaction
        root?.takeIf { it.repeatCycle != RepeatCycle.NONE }
    }
    var confirmStop by remember { mutableStateOf(false) }
    // Set once it's saved or deleted: the sheet takes a moment to slide away, and a second tap must not save it again.
    var done by remember { mutableStateOf(false) }
    // Which account the money moves through. An edited entry keeps its own (none stays none, so
    // fixing an old entry never moves money); a new one takes the last one used, else the first.
    var accountId by rememberSaveable(editingTransaction?.id) {
        mutableStateOf(
            if (editingTransaction != null) editingTransaction.accountId
            else allTransactions.firstOrNull { it.accountId != null && accounts.any { a -> a.id == it.accountId } }?.accountId
                ?: accounts.firstOrNull()?.id
        )
    }
    var accountMenu by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetScope = androidx.compose.runtime.rememberCoroutineScope()
    // Slide the sheet down first, then remove it, instead of it vanishing in one frame.
    fun closeSheet() { sheetScope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } }
    val currency = settings.currency
    val isCentsShift = settings.numberEntryMode == NumberEntryMode.CENTS_SHIFT && currency.defaultDecimals > 0

    var type by rememberSaveable(editingTransaction?.id, initialType) {
        mutableStateOf(editingTransaction?.type ?: initialType)
    }

    var centsBuffer by rememberSaveable(editingTransaction?.id) {
        mutableLongStateOf(
            editingTransaction?.let { kotlin.math.round(it.amount * 100.0).toLong() } ?: 0L
        )
    }

    var expression by rememberSaveable(editingTransaction?.id) {
        mutableStateOf(editingTransaction?.let { DimeAnalytics.amountInputText(it.amount) } ?: "")
    }
    var note by rememberSaveable(editingTransaction?.id) {
        mutableStateOf(editingTransaction?.note ?: "")
    }
    var dateEpochDay by rememberSaveable(editingTransaction?.id) {
        mutableLongStateOf(editingTransaction?.dateEpochDay ?: LocalDate.now().toEpochDay())
    }
    var repeatCycle by rememberSaveable(editingTransaction?.id) {
        mutableStateOf(series?.repeatCycle ?: RepeatCycle.NONE)
    }
    var showOperatorRow by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val filteredCategories = remember(categories, type) {
        categories.filter { it.type == type }
    }

    var selectedCategoryId by rememberSaveable(editingTransaction?.id, type) {
        val initialId = editingTransaction?.takeIf { it.type == type }?.categoryId
            ?: filteredCategories.firstOrNull()?.id
            ?: 0L
        mutableLongStateOf(initialId)
    }

    LaunchedEffect(filteredCategories) {
        if (filteredCategories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = filteredCategories.firstOrNull()?.id ?: 0L
        }
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showRepeatMenu by remember { mutableStateOf(false) }
    var showCategoryPickerDialog by remember { mutableStateOf(false) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }

    val usingCentsShiftNow = isCentsShift && !showOperatorRow

    // Whole cents, so a sum like 0.1 + 0.2 is saved as 0.3 and not 0.30000000000000004.
    val evaluatedAmount = remember(expression, centsBuffer, usingCentsShiftNow) {
        if (usingCentsShiftNow) {
            centsBuffer / 100.0
        } else {
            DimeAnalytics.roundToCents(DimeAnalytics.evaluateCalculatorExpression(expression) ?: 0.0)
        }
    }
    val hasOperator = remember(expression, usingCentsShiftNow) {
        !usingCentsShiftNow && expression.drop(1).any { it in charArrayOf('+', '−', '×', '÷') }
    }

    val selectedCategory = filteredCategories.firstOrNull { it.id == selectedCategoryId }

    val suggestedNotes = remember(note, allTransactions, type) {
        if (note.isBlank() || editingTransaction != null) emptyList()
        else {
            allTransactions.asSequence()
                .filter {
                    it.type == type &&
                        it.note.isNotBlank() &&
                        it.note.contains(note, ignoreCase = true) &&
                        !it.note.equals(note, ignoreCase = true)
                }
                .distinctBy { it.note.lowercase(Locale.US) }
                .take(4)
                .toList()
        }
    }

    fun appendDigit(key: String) {
        if (usingCentsShiftNow) {
            val d = key.toIntOrNull() ?: return
            if (centsBuffer >= 10_000_000_00L) return
            centsBuffer = centsBuffer * 10L + d
            expression = "%.2f".format(Locale.US, centsBuffer / 100.0)
            return
        }

        val lastNumberSegment = expression.split('+', '−', '×', '÷').lastOrNull().orEmpty()
        if (key == ".") {
            if (currency.defaultDecimals == 0 && !showOperatorRow) return
            if (lastNumberSegment.contains(".")) return
            expression = if (lastNumberSegment.isEmpty()) "${expression}0." else "$expression."
            return
        }
        if (lastNumberSegment == "0") {
            expression = expression.dropLast(1) + key
            centsBuffer = kotlin.math.round((DimeAnalytics.evaluateCalculatorExpression(expression) ?: 0.0) * 100.0).toLong()
            return
        }
        val parts = lastNumberSegment.split(".")
        if (parts.size == 2 && parts[1].length >= 2) return
        if (parts[0].length >= 8 && parts.size == 1) return
        expression += key
        centsBuffer = kotlin.math.round((DimeAnalytics.evaluateCalculatorExpression(expression) ?: 0.0) * 100.0).toLong()
    }

    fun appendOperator(op: String) {
        if (expression.isEmpty() && centsBuffer > 0L) {
            expression = "%.2f".format(Locale.US, centsBuffer / 100.0)
        }
        if (expression.isEmpty()) return
        if (expression.last() in charArrayOf('+', '−', '×', '÷')) {
            expression = expression.dropLast(1) + op
        } else {
            expression += op
        }
    }

    fun collapseExpression() {
        val result = DimeAnalytics.evaluateCalculatorExpression(expression) ?: return
        centsBuffer = kotlin.math.round(result * 100.0).toLong()
        expression = DimeAnalytics.amountInputText(result)
    }

    fun backspace() {
        if (usingCentsShiftNow) {
            centsBuffer /= 10L
            expression = if (centsBuffer == 0L) "" else "%.2f".format(Locale.US, centsBuffer / 100.0)
            return
        }
        if (expression.isNotEmpty()) {
            expression = expression.dropLast(1)
            centsBuffer = kotlin.math.round((DimeAnalytics.evaluateCalculatorExpression(expression) ?: 0.0) * 100.0).toLong()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = BaryaTheme.colors.primaryBackground,
        shape = RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp)
    ) {
        // Typing a note draws the keyboard over the number pad, and nothing moves.
        com.dime.tracker.ui.dime.KeyboardOverSheet()
        val noteFocus = androidx.compose.ui.platform.LocalFocusManager.current
        val noteKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1:1 Dime Top Bar (`TransactionView.swift` lines 328–371)
            // A row, not a stack: with Delete showing too, the Expense/Income pill keeps clear of the buttons.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DimeGlassCircleButton(
                    iconRes = R.drawable.ic_sf_xmark,
                    contentDescription = "Close",
                    onClick = { closeSheet() }
                )
                Spacer(Modifier.weight(1f).widthIn(min = 10.dp))

                if (settings.incomeTracking || editingTransaction?.type == TransactionType.INCOME) {
                    GlassSegmentedPicker(
                        selection = type,
                        options = TransactionType.entries.map { it to it.label },
                        onSelect = { type = it }
                        )
                } else {
                    Text(
                        text = "Expense",
                        style = appFont(20, FontWeight.SemiBold),
                        color = BaryaTheme.colors.primaryText
                    )
                }
                Spacer(Modifier.weight(1f).widthIn(min = 10.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (editingTransaction != null && onDelete != null) {
                        DimeGlassCircleButton(
                            iconRes = R.drawable.ic_sf_trash_fill,
                            contentDescription = "Delete transaction",
                            containerColor = BaryaTheme.colors.alertRed.copy(alpha = 0.2f),
                            iconTint = BaryaTheme.colors.alertRed,
                            onClick = { showDeleteConfirm = true }
                        )
                    }

                    Box {
                        val recurringActive = repeatCycle != RepeatCycle.NONE
                        DimeGlassCircleButton(
                            iconRes = R.drawable.ic_sf_repeat,
                            contentDescription = "Repeat cycle",
                            containerColor = if (recurringActive) {
                                BaryaTheme.colors.incomeGreen.copy(alpha = 0.2f)
                            } else {
                                BaryaTheme.colors.glassTint
                            },
                            iconTint = if (recurringActive) {
                                BaryaTheme.colors.incomeGreen
                            } else {
                                BaryaTheme.colors.primaryText
                            },
                            onClick = { showRepeatMenu = true }
                        )

                        if (showRepeatMenu) GlassPopoverMenu(onDismiss = { showRepeatMenu = false }, alignment = Alignment.End) {
                            RepeatCycle.entries.forEach { cycle ->
                                GlassPopoverRow(
                                    title = cycle.label,
                                    selected = repeatCycle == cycle,
                                    onClick = {
                                        repeatCycle = cycle
                                        showRepeatMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 1:1 Dime Number Display + Swipe Horizontal to toggle Expense/Income + Note input
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(settings.incomeTracking) {
                        if (!settings.incomeTracking) return@pointerInput
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                            onDragEnd = {
                                if (totalDrag > 90f) type = TransactionType.INCOME
                                else if (totalDrag < -90f) type = TransactionType.EXPENSE
                            }
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (settings.showCalculator) {
                        DimeGlassCircleButton(
                            iconRes = R.drawable.ic_sf_calculator,
                            contentDescription = "Toggle calculator operators",
                            size = 44.dp,
                            iconSize = 18.dp,
                            containerColor = if (showOperatorRow) {
                                BaryaTheme.colors.darkBackground
                            } else {
                                BaryaTheme.colors.glassTint
                            },
                            iconTint = if (showOperatorRow) {
                                BaryaTheme.colors.lightIcon
                            } else {
                                BaryaTheme.colors.subtitleText
                            },
                            onClick = { showOperatorRow = !showOperatorRow }
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                    }

                    val hasInput = if (usingCentsShiftNow) centsBuffer > 0L else expression.isNotEmpty()
                    val displayDigits = if (usingCentsShiftNow) {
                        "%,.2f".format(Locale.US, centsBuffer / 100.0)
                    } else {
                        DimeAnalytics.groupThousands(expression.ifEmpty { "0" })
                    }
                    val amountLength = currency.symbol.length + displayDigits.length
                    DimeDualAmountText(
                        parts = CurrencyParts(
                            prefix = if (type == TransactionType.INCOME && hasInput) "+${currency.symbol}" else currency.symbol,
                            digits = displayDigits
                        ),
                        style = appFont(
                            when {
                                amountLength <= 6 -> 60
                                amountLength <= 8 -> 48
                                amountLength <= 11 -> 36
                                amountLength <= 16 -> 26
                                else -> 20
                            },
                            FontWeight.Bold
                        ),
                        digitColor = BaryaTheme.colors.primaryText.copy(alpha = if (hasInput) 1f else 0.3f)
                    )

                    if (!usingCentsShiftNow && expression.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(12.dp))
                        DimeGlassCircleButton(
                            iconRes = R.drawable.ic_sf_delete_left_fill,
                            contentDescription = "Delete last digit",
                            size = 44.dp,
                            iconSize = 20.dp,
                            onClick = ::backspace
                        )
                    }
                }

                if (hasOperator && evaluatedAmount > 0.0) {
                    Text(
                        text = "= ${DimeAnalytics.formatCurrency(evaluatedAmount, currency)}",
                        style = appFont(15, FontWeight.Medium),
                        color = BaryaTheme.colors.subtitleText
                    )
                }


                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(44.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (note.isEmpty()) {
                        Text(
                            text = "Note",
                            style = appFont(17, FontWeight.Medium),
                            color = BaryaTheme.colors.subtitleText.copy(alpha = 0.6f)
                        )
                    }
                    BasicTextField(
                        value = note,
                        onValueChange = { if (it.length <= 80) note = it },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { noteKeyboard?.hide(); noteFocus.clearFocus() }),
                        textStyle = appFont(17, FontWeight.Medium).copy(
                            color = BaryaTheme.colors.primaryText,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(BaryaTheme.colors.primaryText),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (suggestedNotes.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    suggestedNotes.forEach { suggestion ->
                        val cat = categories.firstOrNull { it.id == suggestion.categoryId }
                        val catColor = Color(cat?.colorHex ?: DimeColorPalette.categoryColors.first())
                        Surface(
                            shape = CircleShape,
                            color = Color.Transparent,
                            modifier = Modifier
                                .glass(CircleShape)
                                .clip(CircleShape)
                                .clickable {
                                    note = suggestion.note
                                    if (evaluatedAmount <= 0.0) {
                                        centsBuffer = kotlin.math.round(suggestion.amount * 100.0).toLong()
                                        expression = DimeAnalytics.amountInputText(suggestion.amount)
                                    }
                                    if (filteredCategories.any { it.id == suggestion.categoryId }) {
                                        selectedCategoryId = suggestion.categoryId
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = suggestion.note,
                                    style = appFont(17, FontWeight.Medium),
                                    color = BaryaTheme.colors.primaryText
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(MaterialTheme.shapes.extraSmall)
                                        .background(catColor.copy(alpha = 0.23f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = DimeAnalytics.formatCurrency(suggestion.amount, currency),
                                        style = appFont(13, FontWeight.Medium),
                                        color = catColor
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val todayEpoch = LocalDate.now().toEpochDay()
                val dateLabel = when (dateEpochDay) {
                    todayEpoch -> "Today"
                    todayEpoch - 1L -> "Yesterday"
                    todayEpoch + 1L -> "Tomorrow"
                    else -> LocalDate.ofEpochDay(dateEpochDay).format(SHEET_DATE_FMT)
                }
                val catColor = Color(selectedCategory?.colorHex ?: DimeColorPalette.categoryColors.first())

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clickable { showDatePicker = true }
                            .padding(horizontal = 4.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = dateLabel,
                            style = appFont(17, FontWeight.SemiBold),
                            color = BaryaTheme.colors.subtitleText
                        )
                    }

                    Text(
                        text = "·",
                        style = appFont(17, FontWeight.SemiBold),
                        color = BaryaTheme.colors.subtitleText.copy(alpha = 0.5f)
                    )

                    Text(
                            text = selectedCategory?.let { "${it.emoji} ${it.name}" } ?: "Category",
                            style = appFont(17, FontWeight.SemiBold),
                            color = if (selectedCategory != null) catColor else BaryaTheme.colors.subtitleText.copy(alpha = 0.6f),
                            maxLines = 1,
                            modifier = Modifier
                                .clickable { showCategoryPickerDialog = true }
                                .padding(horizontal = 4.dp, vertical = 12.dp)
                    )
                    val account = accounts.firstOrNull { it.id == accountId }
                    // Shown whenever there are accounts, so an entry whose account was deleted can be moved to another.
                    if (accounts.isNotEmpty()) {
                        Text(
                            text = "·",
                            style = appFont(17, FontWeight.SemiBold),
                            color = BaryaTheme.colors.subtitleText.copy(alpha = 0.5f)
                        )
                        Box {
                            Text(
                                text = account?.let { "${it.type.emoji} ${it.name}" } ?: "Choose account",
                                style = appFont(17, FontWeight.SemiBold),
                                color = BaryaTheme.colors.subtitleText,
                                maxLines = 1,
                                modifier = Modifier
                                    // With one account there is nothing to switch to, unless the entry has none yet.
                                    .clickable(enabled = accounts.size > 1 || account == null) { accountMenu = true }
                                    .padding(horizontal = 4.dp, vertical = 12.dp)
                            )
                            if (accountMenu) {
                                com.dime.tracker.ui.dime.GlassPopoverMenu(onDismiss = { accountMenu = false }, alignment = Alignment.End, above = true) {
                                    accounts.forEach { a ->
                                        com.dime.tracker.ui.dime.GlassPopoverRow("${a.type.emoji} ${a.name}", selected = a.id == accountId, onClick = {
                                            accountId = a.id
                                            accountMenu = false
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
                if (series != null) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(series.repeatCycle.label, style = appFont(15, FontWeight.Medium), color = BaryaTheme.colors.subtitleText)
                    Text(
                        "Stop Repeating",
                        style = appFont(15, FontWeight.SemiBold),
                        color = BaryaTheme.colors.alertRed,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = androidx.compose.ui.semantics.Role.Button) { confirmStop = true }
                            .padding(horizontal = 6.dp, vertical = 12.dp)
                    )
                }

            }

            Spacer(modifier = Modifier.height(12.dp))

            DimeNumberPad(
                centsShiftMode = isCentsShift,
                showOperatorRow = settings.showCalculator && showOperatorRow,
                allowDecimal = currency.defaultDecimals > 0,
                onKeyClick = ::appendDigit,
                onBackspaceClick = ::backspace,
                onOperatorClick = ::appendOperator,
                onEqualsClick = ::collapseExpression,
                onSubmit = {
                    val finalAmount = evaluatedAmount
                    if (!done && finalAmount > 0.0 && selectedCategoryId != 0L) {
                        done = true
                        onSave(
                            Transaction(
                                id = editingTransaction?.id ?: 0L,
                                amount = finalAmount,
                                note = note.trim(),
                                categoryId = selectedCategoryId,
                                type = type,
                                dateEpochDay = dateEpochDay,
                                createdAtMillis = editingTransaction?.createdAtMillis ?: System.currentTimeMillis(),
                                repeatCycle = repeatCycle,
                                templateId = editingTransaction?.templateId,
                                // A series goes on from where it was; one that was stopped, from today.
                                lastGeneratedEpochDay = editingTransaction?.lastGeneratedEpochDay
                                    ?.takeIf { editingTransaction.dateEpochDay == dateEpochDay }
                                    ?.let { if (editingTransaction.repeatCycle == RepeatCycle.NONE) maxOf(it, LocalDate.now().toEpochDay()) else it },
                                accountId = accountId?.takeIf { id -> accounts.any { it.id == id } }
                            )
                        )
                        closeSheet()
                    }
                },
                submitEnabled = !done && evaluatedAmount > 0.0 && selectedCategoryId != 0L,
                hapticsEnabled = settings.hapticsEnabled
            )
        }
    }

    if (confirmStop && series != null) {
        DimeAlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop Repeating?") },
            text = { Text("It won't be logged again. What's already logged stays.") },
            confirmButton = {
                DimeTextButton(
                    onClick = {
                        confirmStop = false
                        repeatCycle = RepeatCycle.NONE
                        onStopRepeating(series)
                    },
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = BaryaTheme.colors.alertRed)
                ) { Text("Stop Repeating") }
            },
            dismissButton = { DimeTextButton(onClick = { confirmStop = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteConfirm && editingTransaction != null && onDelete != null) {
        DimeAlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = BaryaTheme.colors.primaryBackground,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = if (editingTransaction.type == TransactionType.INCOME) "Delete Income?" else "Delete Expense?",
                    color = BaryaTheme.colors.primaryText
                )
            },
            text = {
                Text(
                    text = "You can undo this right after deleting.",
                    color = BaryaTheme.colors.subtitleText
                )
            },
            confirmButton = {
                DimeTextButton(
                    onClick = {
                        showDeleteConfirm = false
                        if (!done) {
                            done = true
                            onDelete(editingTransaction.id)
                            closeSheet()
                        }
                    },
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = BaryaTheme.colors.alertRed)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                DimeTextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = BaryaTheme.colors.primaryText)
                }
            }
        )
    }

    if (showCategoryPickerDialog) {
        DimeAlertDialog(
            onDismissRequest = { showCategoryPickerDialog = false },
            containerColor = BaryaTheme.colors.primaryBackground,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Choose Category", color = BaryaTheme.colors.primaryText) },
            text = {
                FlowRow(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filteredCategories.forEach { cat ->
                        val active = cat.id == selectedCategoryId
                        val itemColor = Color(cat.colorHex)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) itemColor.copy(alpha = 0.24f) else BaryaTheme.colors.glassTint,
                            border = if (active) BorderStroke(1.5.dp, itemColor) else null,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    selectedCategoryId = cat.id
                                    showCategoryPickerDialog = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(text = cat.emoji, fontSize = 16.sp)
                                Text(
                                    text = cat.name,
                                    style = appFont(17, FontWeight.Medium),
                                    color = BaryaTheme.colors.primaryText
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                DimeTextButton(
                    onClick = {
                        showCategoryPickerDialog = false
                        showNewCategoryDialog = true
                    }
                ) {
                    Text("+ New Category")
                }
            },
            dismissButton = {
                DimeTextButton(onClick = { showCategoryPickerDialog = false }) {
                    Text("Close", color = BaryaTheme.colors.subtitleText)
                }
            }
        )
    }

    if (showDatePicker) {
        val initialMillis = LocalDate.ofEpochDay(dateEpochDay)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DimeDatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                DimeTextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            dateEpochDay = picked.toEpochDay()
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Select")
                }
            },
            dismissButton = {
                DimeTextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DimeDatePicker(state = pickerState, startWeekOnMonday = settings.startWeekOnMonday)
        }
    }

    if (showNewCategoryDialog) {
        NewCategoryDialog(
            initialType = type,
            onDismiss = { showNewCategoryDialog = false },
            onSave = { newCat ->
                showNewCategoryDialog = false
                onCreateCategory(newCat) { newId ->
                    selectedCategoryId = newId
                }
            }
        )
    }
}
