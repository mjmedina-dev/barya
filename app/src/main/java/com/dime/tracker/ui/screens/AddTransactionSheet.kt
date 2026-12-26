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
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.graphics.compositeOver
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
import com.dime.tracker.model.Series
import com.dime.tracker.model.SeriesScope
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
import com.dime.tracker.ui.theme.readableOn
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
    onSave: (Transaction, SeriesScope) -> Unit,
    onDelete: ((Long) -> Unit)?,
    onCreateCategory: (Category, (Long) -> Unit) -> Unit,
    accounts: List<com.dime.tracker.data.Account> = emptyList(),
    /** Ends the series that repeats from this entry. */
    onStopRepeating: (Transaction) -> Unit = {},
    /** Saves a new entry on a managed account and records it as owed back to that account: a new debt, or more on the one with this id. */
    onSaveAsDebt: (Transaction, com.dime.tracker.data.Account, Long?) -> Unit = { tx, _, _ -> onSave(tx, SeriesScope.THIS) },
    debts: List<com.dime.tracker.model.Debt> = emptyList(),
    /** Whether deleting an entry takes its debt with it. */
    deletesDebt: (Transaction) -> Boolean = { it.debtPart == com.dime.tracker.model.DebtPart.ORIGIN },
    /** Whether deleting an entry ends its repeating series. */
    endsSeries: (Transaction) -> Boolean = { false }
) {
    // The entry this one's series repeats from, itself or the one it was logged by, while it still repeats.
    val series = remember(editingTransaction, allTransactions) {
        editingTransaction?.let { Series.rootOf(it, allTransactions) }
    }
    var confirmStop by remember { mutableStateOf(false) }
    // Set once it's saved or deleted: the sheet takes a moment to slide away, and a second tap must not save it again.
    var done by remember { mutableStateOf(false) }
    // Which account the money moves through. An edited entry keeps its own (none stays none, so
    // fixing an old entry never moves money); a new one takes the last one used, else the first.
    fun usualAccount(): Long? {
        // Managed accounts are only ever picked on purpose, so personal spending never lands on one by default: with
        // no account of the user's own, it's on none.
        val own = accounts.filter { !it.isHeld }
        val ownIds = own.mapTo(HashSet()) { it.id }
        return allTransactions.firstOrNull { it.accountId in ownIds }?.accountId
            ?: own.firstOrNull()?.id
    }
    var accountId by rememberSaveable(editingTransaction?.id) {
        mutableStateOf(if (editingTransaction != null) editingTransaction.accountId else usualAccount())
    }
    var accountPicked by rememberSaveable(editingTransaction?.id) { mutableStateOf(false) }
    // Opened from the tile, a widget or a shortcut, the sheet can be up before the accounts have loaded.
    LaunchedEffect(accounts, allTransactions) {
        if (editingTransaction == null && !accountPicked && !done) accountId = usualAccount()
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

    // An entry that belongs to a debt keeps its type, and a loan or payment its category too.
    val categoriesById = remember(categories) { categories.associateBy { it.id } }
    val typeLocked = editingTransaction?.debtId != null
    val categoryLocked = typeLocked && categoriesById[editingTransaction?.categoryId]?.systemKey == Category.SYSTEM_KEY_DEBT
    val canRepeat = !categoryLocked &&
        editingTransaction?.debtPart != com.dime.tracker.model.DebtPart.PAYMENT &&
        editingTransaction?.debtPart != com.dime.tracker.model.DebtPart.RETURN
    val onManaged = remember(accounts, accountId) { accounts.any { it.id == accountId && it.isHeld } }
    // A new expense on a managed account, waiting for "is this a debt?".
    var askDebt by remember { mutableStateOf<Pair<Transaction, com.dime.tracker.data.Account>?>(null) }
    // An edited entry in a repeating series, waiting for "only this one or later ones too?".
    var askScope by remember { mutableStateOf<Transaction?>(null) }
    // Built-in categories are only set by their own flows: anything picked into them by hand would silently drop out of
    // budgets and insights. Managed Funds is there for managed accounts, and an entry that already has one keeps it.
    val filteredCategories = remember(categories, type, editingTransaction?.categoryId, onManaged) {
        categories.filter {
            it.type == type && (it.systemKey == null || it.id == editingTransaction?.categoryId ||
                (onManaged && it.systemKey == Category.SYSTEM_KEY_HELD))
        }.sortedByDescending { onManaged && it.systemKey == Category.SYSTEM_KEY_HELD }
    }
    val today = remember { LocalDate.now() }
    val todayEpoch = remember(today) { today.toEpochDay() }
    fun defaultCategoryId(): Long =
        DimeAnalytics.usualCategoryId(allTransactions, filteredCategories, type, today)
            ?.takeIf { id -> filteredCategories.any { it.id == id } }
            ?: filteredCategories.firstOrNull { it.systemKey == null }?.id
            ?: 0L

    var categoryPicked by rememberSaveable(editingTransaction?.id, type) { mutableStateOf(false) }

    var selectedCategoryId by rememberSaveable(editingTransaction?.id, type) {
        val initialId = editingTransaction?.takeIf { it.type == type }?.categoryId
            ?: defaultCategoryId()
        mutableLongStateOf(initialId)
    }

    LaunchedEffect(filteredCategories, allTransactions, note, onManaged, type) {
        if (done) return@LaunchedEffect
        if (filteredCategories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = defaultCategoryId()
        }
        if (editingTransaction != null || categoryPicked) return@LaunchedEffect
        // Money coming into a managed account is managed funds, unless another category was chosen.
        if (onManaged && type == TransactionType.INCOME) {
            filteredCategories.firstOrNull { it.systemKey == Category.SYSTEM_KEY_HELD }?.let {
                selectedCategoryId = it.id
                return@LaunchedEffect
            }
        }
        val fromNote = DimeAnalytics.categoryForNote(note, allTransactions, type)
            ?.takeIf { id -> filteredCategories.any { it.id == id } }
        selectedCategoryId = fromNote ?: defaultCategoryId()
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
    val hasInput = if (usingCentsShiftNow) centsBuffer > 0L else expression.isNotEmpty()

    val selectedCategory = remember(filteredCategories, selectedCategoryId) {
        filteredCategories.firstOrNull { it.id == selectedCategoryId }
    }

    val usualEntries = remember(editingTransaction, allTransactions, categoriesById, type) {
        if (editingTransaction != null) emptyList()
        else DimeAnalytics.usualEntries(allTransactions, categoriesById, type)
    }

    fun applySuggestedAccount(id: Long?) {
        if (!accountPicked && id != null && accounts.any { it.id == id && !it.isHeld }) {
            accountId = id
        }
    }

    val anchorEpochDay = series?.takeIf { repeatCycle == it.repeatCycle }?.let { it.repeatFromEpochDay ?: it.dateEpochDay } ?: dateEpochDay
    val twiceMonthlyDay = LocalDate.ofEpochDay(anchorEpochDay).dayOfMonth.let { if (it <= 15) it else it - 15 }
    fun repeatLabel(cycle: RepeatCycle): String =
        if (cycle == RepeatCycle.TWICE_MONTHLY) "Repeats on the ${DimeAnalytics.twiceMonthlyLabel(twiceMonthlyDay)}"
        else cycle.label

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
        // Wider than the page behind it, so none of that shows at the sides on a tablet or with the phone on its side.
        sheetMaxWidth = 760.dp,
        dragHandle = null,
        containerColor = BaryaTheme.colors.primaryBackground,
        shape = RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp)
    ) {
        // Typing a note draws the keyboard over the number pad, and nothing moves.
        com.dime.tracker.ui.dime.KeyboardOverSheet()
        val noteFocus = androidx.compose.ui.platform.LocalFocusManager.current
        val noteKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val topBar: @Composable () -> Unit = {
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

                if (!typeLocked && (settings.incomeTracking || editingTransaction?.type == TransactionType.INCOME)) {
                    GlassSegmentedPicker(
                        selection = type,
                        options = TransactionType.entries.map { it to it.label },
                        onSelect = { type = it }
                        )
                } else {
                    Text(
                        text = type.label,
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

                    // Keeps the Expense/Income pill in the middle.
                    if (editingTransaction == null) Spacer(Modifier.size(44.dp))
                }
            }
        }
        val amountAndNote: @Composable (Modifier) -> Unit = { area ->
            // 1:1 Dime Number Display + Swipe Horizontal to toggle Expense/Income + Note input
            Column(
                modifier = area
                    .fillMaxWidth()
                    .pointerInput(settings.incomeTracking) {
                        if (!settings.incomeTracking || typeLocked) return@pointerInput
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                            onDragEnd = {
                                if (totalDrag > 90f) type = TransactionType.INCOME
                                else if (totalDrag < -90f) type = TransactionType.EXPENSE
                            }
                        )
                    }
                    // Centred while it fits; on a short screen it scrolls instead of being cut.
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // The amount takes only the room left beside the Delete button, shrinking to fit, so a long sum never
                // pushes the button off the screen.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                ) {
                    Spacer(Modifier.width(56.dp))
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
                        ).copy(textAlign = TextAlign.Center),
                        digitColor = BaryaTheme.colors.primaryText.copy(alpha = if (hasInput) 1f else 0.3f),
                        // A long sum goes onto a second line before it gets small.
                        maxLines = if (hasOperator) 2 else 1,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (!usingCentsShiftNow && expression.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(12.dp))
                        DimeGlassCircleButton(
                            iconRes = R.drawable.ic_sf_delete_left_fill,
                            contentDescription = "Delete last digit",
                            size = 44.dp,
                            iconSize = 20.dp,
                            repeatOnHold = true,
                            onClick = ::backspace
                        )
                    } else Spacer(Modifier.width(56.dp)) // As wide as the button, so the amount stays in the middle.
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
                        .height(46.dp)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (note.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_sf_pencil), null, tint = BaryaTheme.colors.primaryText, modifier = Modifier.size(16.dp))
                            Text("Add a note", style = appFont(17, FontWeight.Medium), color = BaryaTheme.colors.primaryText.copy(alpha = 0.75f))
                        }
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
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (settings.showCalculator) DimeGlassCircleButton(
                        iconRes = R.drawable.ic_sf_calculator,
                        contentDescription = "Toggle calculator operators",
                        size = 44.dp,
                        iconSize = 18.dp,
                        containerColor = if (showOperatorRow) BaryaTheme.colors.darkBackground else BaryaTheme.colors.glassTint,
                        iconTint = if (showOperatorRow) BaryaTheme.colors.lightIcon else BaryaTheme.colors.primaryText,
                        onClick = { showOperatorRow = !showOperatorRow }
                    )
                    if (canRepeat) Box {
                        val repeats = repeatCycle != RepeatCycle.NONE
                        DimeGlassCircleButton(
                            iconRes = R.drawable.ic_sf_repeat,
                            contentDescription = "Repeat cycle",
                            size = 44.dp,
                            iconSize = 18.dp,
                            containerColor = if (repeats) BaryaTheme.colors.darkBackground else BaryaTheme.colors.glassTint,
                            iconTint = if (repeats) BaryaTheme.colors.lightIcon else BaryaTheme.colors.primaryText,
                            onClick = { showRepeatMenu = true }
                        )
                        if (showRepeatMenu) GlassPopoverMenu(onDismiss = { showRepeatMenu = false }, alignment = Alignment.Start) {
                            RepeatCycle.entries.forEach { cycle ->
                                GlassPopoverRow(
                                    title = if (cycle == RepeatCycle.NONE) "Never" else cycle.shortLabel,
                                    subtitle = if (cycle == RepeatCycle.TWICE_MONTHLY) DimeAnalytics.twiceMonthlyLabel(twiceMonthlyDay) else null,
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
        }
        val details: @Composable ColumnScope.() -> Unit = {
            if (suggestedNotes.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    suggestedNotes.forEach { suggestion ->
                        val cat = categoriesById[suggestion.categoryId]
                        val catColor = Color(cat?.colorHex ?: DimeColorPalette.categoryColors.first())
                        QuickEntryChip(
                            label = cat?.let { "${it.emoji} ${suggestion.note}" } ?: suggestion.note,
                            amountText = DimeAnalytics.formatCurrency(suggestion.amount, currency),
                            catColor = catColor,
                            onClick = {
                                note = suggestion.note
                                if (evaluatedAmount <= 0.0) {
                                    centsBuffer = kotlin.math.round(suggestion.amount * 100.0).toLong()
                                    expression = DimeAnalytics.amountInputText(suggestion.amount)
                                }
                                if (filteredCategories.any { it.id == suggestion.categoryId }) {
                                    selectedCategoryId = suggestion.categoryId
                                    categoryPicked = true
                                }
                                applySuggestedAccount(suggestion.accountId)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            } else if (editingTransaction == null && note.isBlank() && !hasInput && usualEntries.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    usualEntries.forEach { usual ->
                        val cat = categoriesById[usual.categoryId]
                        val catColor = Color(cat?.colorHex ?: DimeColorPalette.categoryColors.first())
                        val text = usual.note.ifBlank { cat?.name.orEmpty() }
                        QuickEntryChip(
                            label = cat?.let { "${it.emoji} $text" } ?: text,
                            amountText = usual.amount?.let { DimeAnalytics.formatCurrency(it, currency) },
                            catColor = catColor,
                            onClick = {
                                note = usual.note
                                usual.amount?.let { amt ->
                                    centsBuffer = kotlin.math.round(amt * 100.0).toLong()
                                    expression = DimeAnalytics.amountInputText(amt)
                                }
                                if (filteredCategories.any { it.id == usual.categoryId }) {
                                    selectedCategoryId = usual.categoryId
                                    categoryPicked = true
                                }
                                applySuggestedAccount(usual.accountId)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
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
                        .clip(RoundedCornerShape(12.dp))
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
                        color = if (selectedCategory != null) catColor.readableOn(BaryaTheme.colors.primaryBackground) else BaryaTheme.colors.subtitleText,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 160.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !categoryLocked) { showCategoryPickerDialog = true }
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
                    Box(Modifier.weight(1f, fill = false)) {
                        Text(
                            text = account?.let { "${it.type.emoji} ${it.name}" } ?: com.dime.tracker.ui.dime.NO_ACCOUNT,
                            style = appFont(17, FontWeight.SemiBold),
                            color = BaryaTheme.colors.subtitleText,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { accountMenu = true }
                                .padding(horizontal = 4.dp, vertical = 12.dp)
                        )
                        if (accountMenu) {
                            com.dime.tracker.ui.dime.GlassPopoverMenu(onDismiss = { accountMenu = false }, alignment = Alignment.End, above = true) {
                                accounts.forEach { a ->
                                    com.dime.tracker.ui.dime.GlassPopoverRow("${a.type.emoji} ${a.name}", selected = a.id == accountId, detail = DimeAnalytics.formatCurrency(a.balance, currency), onClick = {
                                        accountId = a.id
                                        accountPicked = true
                                        accountMenu = false
                                    })
                                }
                                // Logged in the totals, but no account's balance changes: money already counted elsewhere.
                                com.dime.tracker.ui.dime.GlassPopoverRow(com.dime.tracker.ui.dime.NO_ACCOUNT, selected = accountId == null, subtitle = "Balances unchanged", onClick = {
                                    accountId = null
                                    accountPicked = true
                                    accountMenu = false
                                })
                            }
                        }
                    }
                }
            }
            // Spending more than an account has: said before saving, never stopped (credit cards hold debt).
            val entryAccount = accounts.firstOrNull { it.id == accountId }
            val overdrawn = entryAccount?.takeIf { type == TransactionType.EXPENSE && DimeAnalytics.canHoldMoney(it) }?.let { a ->
                val counted = editingTransaction?.takeIf {
                    it.accountId == a.id && it.type == TransactionType.EXPENSE && it.dateEpochDay <= todayEpoch
                }?.amount ?: 0.0
                evaluatedAmount > a.balance + counted + 0.005
            } == true
            if (overdrawn) Text(
                "This brings ${entryAccount?.name} below ${DimeAnalytics.formatCurrency(0.0, currency)}.",
                style = appFont(14, FontWeight.Medium),
                color = BaryaTheme.colors.alertRed,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
            if (repeatCycle != RepeatCycle.NONE || series != null) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (repeatCycle != RepeatCycle.NONE) repeatLabel(repeatCycle) else repeatLabel(series!!.repeatCycle),
                    style = appFont(15, FontWeight.Medium),
                    color = BaryaTheme.colors.subtitleText
                )
                if (series != null) Text(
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
        val numberPad: @Composable (keysHeight: androidx.compose.ui.unit.Dp?) -> Unit = { keysHeight ->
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
                        val resolvedAccountId = accountId?.takeIf { id -> accounts.any { it.id == id } }
                        val entry = if (editingTransaction != null) {
                            editingTransaction.copy(
                                amount = finalAmount,
                                note = note.trim(),
                                categoryId = selectedCategoryId,
                                type = type,
                                dateEpochDay = dateEpochDay,
                                repeatCycle = repeatCycle,
                                // A series goes on from where it was; one that was stopped, from today.
                                lastGeneratedEpochDay = editingTransaction.lastGeneratedEpochDay
                                    // Moved to another day before it repeated, it starts over; after, what it logged isn't logged again.
                                    ?.takeIf { editingTransaction.dateEpochDay == dateEpochDay || allTransactions.any { it.templateId == editingTransaction.id } }
                                    ?.let { if (editingTransaction.repeatCycle == RepeatCycle.NONE) maxOf(it, LocalDate.now().toEpochDay()) else it },
                                accountId = resolvedAccountId
                            )
                        } else {
                            Transaction(
                                amount = finalAmount,
                                note = note.trim(),
                                categoryId = selectedCategoryId,
                                type = type,
                                dateEpochDay = dateEpochDay,
                                repeatCycle = repeatCycle,
                                accountId = resolvedAccountId
                            )
                        }
                        // A new expense on a managed account: asked whether it's a debt before it's saved. Income there is money
                        // coming in, and Managed Funds spending (paying it out, its own costs) is the owner's, so neither is owed.
                        val heldAccount = accounts.firstOrNull { it.id == entry.accountId && it.isHeld }
                        if (heldAccount != null && editingTransaction == null && entry.type == TransactionType.EXPENSE &&
                            selectedCategory?.systemKey != Category.SYSTEM_KEY_HELD
                        ) {
                            askDebt = entry to heldAccount
                        } else if (editingTransaction != null && Series.asksScope(editingTransaction, entry, allTransactions)) {
                            askScope = entry
                        } else {
                            onSave(entry, SeriesScope.THIS)
                            closeSheet()
                        }
                    }
                },
                submitEnabled = !done && evaluatedAmount > 0.0 && selectedCategoryId != 0L,
                hapticsEnabled = settings.hapticsEnabled,
                keysHeight = keysHeight
            )
        }
        val window = androidx.compose.ui.platform.LocalConfiguration.current
        val onItsSide = window.screenWidthDp > window.screenHeightDp && window.screenHeightDp < 600
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            topBar()
            Spacer(modifier = Modifier.height(8.dp))
            if (onItsSide) {
                // Too short to stack: the number pad goes beside the amount, as tall as there's room for.
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        amountAndNote(Modifier.weight(1f))
                        Spacer(modifier = Modifier.height(4.dp))
                        details()
                    }
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                        val operators = if (settings.showCalculator && showOperatorRow) 54.dp else 0.dp
                        numberPad(maxHeight - operators)
                    }
                }
            } else {
                amountAndNote(Modifier.weight(1f))
                Spacer(modifier = Modifier.height(4.dp))
                details()
                Spacer(modifier = Modifier.height(12.dp))
                numberPad(null)
            }
        }
    }

    askDebt?.let { (entry, held) ->
        // Several expenses can be owed as one debt.
        val open = remember(debts, held.id) { com.dime.tracker.model.DebtLedger.openDebtsTo(debts, held.id) }
        var ontoId by remember { mutableStateOf<Long?>(null) }
        val onto = open.firstOrNull { it.id == ontoId }
        fun money(amount: Double) = DimeAnalytics.formatCurrency(amount, currency)
        DimeAlertDialog(
            onDismissRequest = { askDebt = null; done = false },
            title = { Text("Record as Debt?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        "${held.name} is a managed account. Record this expense of " +
                            "${money(entry.amount)} as an amount owed to ${held.name}?" +
                            (if (open.isEmpty()) " It will be added to Debts." else "") +
                            if (entry.repeatCycle != RepeatCycle.NONE) " Each later one is also added to the debt while it is open." else ""
                    )
                    if (open.isNotEmpty()) Column {
                        com.dime.tracker.ui.dime.ChoiceRow("New Debt", selected = onto == null, onClick = { ontoId = null })
                        open.forEach { debt ->
                            com.dime.tracker.ui.dime.ChoiceRow(
                                debt.note.ifBlank { "Debt from ${LocalDate.ofEpochDay(debt.createdEpochDay).format(SHEET_DATE_FMT)}" },
                                selected = onto?.id == debt.id, onClick = { ontoId = debt.id }, detail = money(debt.remainingAmount)
                            )
                        }
                    }
                    if (onto != null) Text("You will owe ${money(DimeAnalytics.roundToCents(onto.remainingAmount + entry.amount))} on this debt.")
                }
            },
            confirmButton = {
                DimeTextButton(onClick = {
                    askDebt = null
                    onSaveAsDebt(entry, held, onto?.id)
                    closeSheet()
                }) { Text(if (onto == null) "Record as Debt" else "Add to Debt") }
            },
            dismissButton = {
                DimeTextButton(onClick = {
                    askDebt = null
                    onSave(entry, SeriesScope.THIS)
                    closeSheet()
                }) { Text("No") }
            }
        )
    }

    askScope?.let { entry ->
        val rhythm = (series?.repeatCycle ?: entry.repeatCycle).shortLabel.lowercase(Locale.US)
        DimeAlertDialog(
            onDismissRequest = { askScope = null; done = false },
            title = { Text("Change Later Ones Too?") },
            text = { Text("This repeats $rhythm. Change only this one, or this one and the ones after it?") },
            confirmButton = {
                DimeTextButton(onClick = {
                    askScope = null
                    onSave(entry, SeriesScope.LATER)
                    closeSheet()
                }) { Text("This and Later Ones") }
            },
            dismissButton = {
                DimeTextButton(onClick = {
                    askScope = null
                    onSave(entry, SeriesScope.THIS)
                    closeSheet()
                }) { Text("Only This One") }
            }
        )
    }

    if (confirmStop && series != null) {
        DimeAlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop Repeating?") },
            text = { Text("Future occurrences will not be recorded. Existing transactions are kept.") },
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
                val base = when (editingTransaction.debtPart.takeIf { editingTransaction.debtId != null }) {
                    com.dime.tracker.model.DebtPart.ORIGIN -> if (!deletesDebt(editingTransaction)) "This amount will also be removed from the debt it belongs to."
                    else "The debt recorded with this transaction and its payments will also be deleted."
                    null -> ""
                    else -> "This payment will be removed from the debt, along with its matching transaction if there is one."
                }
                val seriesNote = if (endsSeries(editingTransaction)) "It will no longer repeat." else ""
                val undo = "You can undo this right after deleting."
                Text(
                    text = listOf(base, seriesNote, undo).filter { it.isNotEmpty() }.joinToString(" "),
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
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BaryaTheme.colors.darkBackground,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                showCategoryPickerDialog = false
                                showNewCategoryDialog = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_sf_plus), null, tint = BaryaTheme.colors.lightIcon, modifier = Modifier.size(14.dp))
                            Text("New Category", style = appFont(17, FontWeight.Medium), color = BaryaTheme.colors.lightIcon)
                        }
                    }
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
                                    categoryPicked = true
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
                DimeTextButton(onClick = { showCategoryPickerDialog = false }) {
                    Text("Close")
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
                    categoryPicked = true
                }
            }
        )
    }
}

@Composable
private fun QuickEntryChip(
    label: String,
    amountText: String?,
    catColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = Color.Transparent,
        modifier = Modifier
            .glass(CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = appFont(15, FontWeight.Medium),
                color = BaryaTheme.colors.primaryText,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp)
            )
            if (amountText != null) {
                Box(
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(catColor.copy(alpha = 0.23f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = amountText,
                        style = appFont(13, FontWeight.Medium),
                        color = catColor.readableOn(catColor.copy(alpha = 0.23f).compositeOver(BaryaTheme.colors.primaryBackground))
                    )
                }
            }
        }
    }
}
