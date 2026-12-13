package com.dime.tracker.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.painterResource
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
    onCreateCategory: (Category, (Long) -> Unit) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
        mutableStateOf(
            editingTransaction?.let { tx ->
                if (tx.amount % 1.0 == 0.0) tx.amount.toLong().toString()
                else "%.2f".format(Locale.US, tx.amount).trimEnd('0').trimEnd('.')
            } ?: ""
        )
    }
    var note by rememberSaveable(editingTransaction?.id) {
        mutableStateOf(editingTransaction?.note ?: "")
    }
    var dateEpochDay by rememberSaveable(editingTransaction?.id) {
        mutableLongStateOf(editingTransaction?.dateEpochDay ?: LocalDate.now().toEpochDay())
    }
    var repeatCycle by rememberSaveable(editingTransaction?.id) {
        mutableStateOf(editingTransaction?.repeatCycle ?: RepeatCycle.NONE)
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

    val evaluatedAmount = remember(expression, centsBuffer, usingCentsShiftNow) {
        if (usingCentsShiftNow) {
            centsBuffer / 100.0
        } else {
            DimeAnalytics.evaluateCalculatorExpression(expression) ?: 0.0
        }
    }
    val hasOperator = remember(expression, usingCentsShiftNow) {
        !usingCentsShiftNow && expression.drop(1).any { it in charArrayOf('+', '−', '×', '÷') }
    }

    val selectedCategory = filteredCategories.firstOrNull { it.id == selectedCategoryId }

    val suggestedNotes = remember(note, allTransactions, type) {
        if (note.isBlank() || editingTransaction != null) emptyList()
        else {
            allTransactions
                .filter {
                    it.type == type &&
                        it.note.isNotBlank() &&
                        it.note.contains(note, ignoreCase = true) &&
                        !it.note.equals(note, ignoreCase = true)
                }
                .distinctBy { it.note.lowercase(Locale.US) }
                .take(4)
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
        expression = if (result % 1.0 == 0.0) {
            result.toLong().toString()
        } else {
            "%.2f".format(Locale.US, result).trimEnd('0').trimEnd('.')
        }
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
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1:1 Dime Top Bar (`TransactionView.swift` lines 328–371)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                DimeGlassCircleButton(
                    iconRes = R.drawable.ic_close,
                    contentDescription = "Close",
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.CenterStart)
                )

                if (settings.incomeTracking || editingTransaction?.type == TransactionType.INCOME) {
                    Surface(
                        shape = CircleShape,
                        color = BaryaTheme.colors.secondaryBackground,
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Row(modifier = Modifier.padding(3.dp)) {
                            TransactionType.entries.forEach { candidate ->
                                val selected = type == candidate
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) BaryaTheme.colors.primaryBackground
                                            else Color.Transparent
                                        )
                                        .clickable { type = candidate }
                                        .padding(horizontal = 16.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = candidate.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) BaryaTheme.colors.primaryText else BaryaTheme.colors.subtitleText
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Expense",
                        style = MaterialTheme.typography.titleMedium,
                        color = BaryaTheme.colors.primaryText,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (editingTransaction != null && onDelete != null) {
                        DimeGlassCircleButton(
                            iconRes = R.drawable.ic_trash,
                            contentDescription = "Delete transaction",
                            containerColor = BaryaTheme.colors.alertRed.copy(alpha = 0.18f),
                            iconTint = BaryaTheme.colors.alertRed,
                            onClick = { showDeleteConfirm = true }
                        )
                    }

                    Box {
                        val recurringActive = repeatCycle != RepeatCycle.NONE
                        DimeGlassCircleButton(
                            iconRes = R.drawable.ic_repeat,
                            contentDescription = "Repeat cycle",
                            containerColor = if (recurringActive) {
                                BaryaTheme.colors.incomeGreen.copy(alpha = 0.22f)
                            } else {
                                BaryaTheme.colors.secondaryBackground
                            },
                            iconTint = if (recurringActive) {
                                BaryaTheme.colors.incomeGreen
                            } else {
                                BaryaTheme.colors.primaryText
                            },
                            onClick = { showRepeatMenu = true }
                        )

                        DropdownMenu(
                            expanded = showRepeatMenu,
                            onDismissRequest = { showRepeatMenu = false }
                        ) {
                            RepeatCycle.entries.forEach { cycle ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = cycle.label,
                                            fontWeight = if (repeatCycle == cycle) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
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

            Spacer(modifier = Modifier.height(22.dp))

            // 1:1 Dime Number Display + Swipe Horizontal to toggle Expense/Income + Note input
            Column(
                modifier = Modifier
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
                                BaryaTheme.colors.secondaryBackground
                            },
                            iconTint = if (showOperatorRow) {
                                BaryaTheme.colors.lightIcon
                            } else {
                                BaryaTheme.colors.subtitleText
                            },
                            onClick = { showOperatorRow = !showOperatorRow }
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }

                    val hasInput = if (usingCentsShiftNow) centsBuffer > 0L else expression.isNotEmpty()
                    val displayDigits = if (usingCentsShiftNow) {
                        "%.2f".format(Locale.US, centsBuffer / 100.0)
                    } else {
                        expression.ifEmpty { "0" }
                    }
                    val digitColor = when {
                        !hasInput -> BaryaTheme.colors.evenLighterText
                        type == TransactionType.INCOME -> BaryaTheme.colors.incomeGreen
                        else -> BaryaTheme.colors.primaryText
                    }

                    DimeDualAmountText(
                        parts = CurrencyParts(
                            prefix = if (type == TransactionType.INCOME && hasInput) "+${currency.symbol}" else currency.symbol,
                            digits = displayDigits
                        ),
                        style = MaterialTheme.typography.displayMedium,
                        digitColor = digitColor
                    )

                    if (!usingCentsShiftNow && expression.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(10.dp))
                        DimeGlassCircleButton(
                            iconRes = R.drawable.ic_backspace,
                            contentDescription = "Delete last digit",
                            size = 44.dp,
                            iconSize = 20.dp,
                            onClick = ::backspace
                        )
                    }
                }

                if (hasOperator && evaluatedAmount > 0.0) {
                    Text(
                        text = "= ${DimeAnalytics.formatCurrency(evaluatedAmount, currency, settings.showCents)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BaryaTheme.colors.subtitleText
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.8f)
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (note.isEmpty()) {
                        Text(
                            text = "Add Note",
                            style = MaterialTheme.typography.bodyLarge,
                            color = BaryaTheme.colors.subtitleText
                        )
                    }
                    BasicTextField(
                        value = note,
                        onValueChange = { if (it.length <= 80) note = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = BaryaTheme.colors.primaryText,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(BaryaTheme.colors.primaryText),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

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
                            shape = MaterialTheme.shapes.small,
                            color = BaryaTheme.colors.secondaryBackground,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    note = suggestion.note
                                    if (evaluatedAmount <= 0.0) {
                                        centsBuffer = kotlin.math.round(suggestion.amount * 100.0).toLong()
                                        expression = if (suggestion.amount % 1.0 == 0.0) {
                                            suggestion.amount.toLong().toString()
                                        } else {
                                            suggestion.amount.toString()
                                        }
                                    }
                                    if (filteredCategories.any { it.id == suggestion.categoryId }) {
                                        selectedCategoryId = suggestion.categoryId
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = suggestion.note,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = BaryaTheme.colors.primaryText
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(MaterialTheme.shapes.extraSmall)
                                        .background(catColor.copy(alpha = 0.23f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = DimeAnalytics.formatCurrency(suggestion.amount, currency, showCents = false),
                                        style = MaterialTheme.typography.labelMedium,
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showDatePicker = true }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_calendar),
                            contentDescription = null,
                            tint = BaryaTheme.colors.subtitleText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = BaryaTheme.colors.subtitleText
                        )
                    }

                    Text(
                        text = "·",
                        style = MaterialTheme.typography.titleMedium,
                        color = BaryaTheme.colors.subtitleText.copy(alpha = 0.6f)
                    )

                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = catColor.copy(alpha = 0.20f),
                        border = BorderStroke(1.dp, catColor.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable { showCategoryPickerDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = selectedCategory?.emoji ?: "📌",
                                fontSize = 16.sp
                            )
                            Text(
                                text = selectedCategory?.name ?: "Select Category",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = catColor
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    filteredCategories.forEach { cat ->
                        val isSelected = cat.id == selectedCategoryId
                        val itemColor = Color(cat.colorHex)
                        Surface(
                            shape = CircleShape,
                            color = if (isSelected) itemColor.copy(alpha = 0.22f) else BaryaTheme.colors.secondaryBackground,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { selectedCategoryId = cat.id }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(text = cat.emoji, fontSize = 15.sp)
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) itemColor else BaryaTheme.colors.primaryText
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = BaryaTheme.colors.secondaryBackground,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showNewCategoryDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_plus),
                                contentDescription = "New category",
                                tint = BaryaTheme.colors.subtitleText,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "New",
                                style = MaterialTheme.typography.labelMedium,
                                color = BaryaTheme.colors.subtitleText
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            DimeNumberPad(
                centsShiftMode = isCentsShift,
                showOperatorRow = settings.showCalculator && showOperatorRow,
                onKeyClick = ::appendDigit,
                onBackspaceClick = ::backspace,
                onOperatorClick = ::appendOperator,
                onEqualsClick = ::collapseExpression,
                onSubmit = {
                    val finalAmount = evaluatedAmount
                    if (finalAmount > 0.0 && selectedCategoryId != 0L) {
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
                                lastGeneratedEpochDay = if (
                                    editingTransaction != null &&
                                    editingTransaction.dateEpochDay == dateEpochDay &&
                                    editingTransaction.repeatCycle == repeatCycle
                                ) editingTransaction.lastGeneratedEpochDay else null
                            )
                        )
                        onDismiss()
                    }
                },
                submitEnabled = evaluatedAmount > 0.0 && selectedCategoryId != 0L,
                hapticsEnabled = settings.hapticsEnabled
            )
        }
    }

    if (showDeleteConfirm && editingTransaction != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = BaryaTheme.colors.primaryBackground,
            shape = MaterialTheme.shapes.large,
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
                Surface(
                    shape = CircleShape,
                    color = BaryaTheme.colors.alertRed,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            showDeleteConfirm = false
                            onDelete(editingTransaction.id)
                            onDismiss()
                        }
                ) {
                    Text(
                        text = "Delete",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = BaryaTheme.colors.primaryText)
                }
            }
        )
    }

    if (showCategoryPickerDialog) {
        AlertDialog(
            onDismissRequest = { showCategoryPickerDialog = false },
            containerColor = BaryaTheme.colors.primaryBackground,
            shape = MaterialTheme.shapes.large,
            title = { Text("Choose Category", color = BaryaTheme.colors.primaryText) },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filteredCategories.forEach { cat ->
                        val active = cat.id == selectedCategoryId
                        val itemColor = Color(cat.colorHex)
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (active) itemColor.copy(alpha = 0.24f) else BaryaTheme.colors.secondaryBackground,
                            border = if (active) BorderStroke(1.5.dp, itemColor) else null,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    selectedCategoryId = cat.id
                                    showCategoryPickerDialog = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(text = cat.emoji, fontSize = 16.sp)
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = BaryaTheme.colors.primaryText
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCategoryPickerDialog = false
                        showNewCategoryDialog = true
                    }
                ) {
                    Text("+ New Category", color = BaryaTheme.colors.primaryText)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCategoryPickerDialog = false }) {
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

        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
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
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = pickerState)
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
