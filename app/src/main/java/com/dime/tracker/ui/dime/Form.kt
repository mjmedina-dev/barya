package com.dime.tracker.ui.dime

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.model.DimeAnalytics

/** Whether a row sits in a [FormCard], which then gives it its background. */
internal val LocalInFormCard = staticCompositionLocalOf { false }

/** A row's own background, unless it's in a [FormCard]. */
@Composable
internal fun Modifier.formRow(): Modifier =
    if (LocalInFormCard.current) this
    else clip(RoundedCornerShape(16.dp)).background(Dime.colors.primaryText.copy(alpha = 0.06f))

/** A form row with a switch, in the look of a [DropdownRow]. */
@Composable
fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().formRow().padding(horizontal = 16.dp).heightIn(min = 56.dp)
    ) {
        Text(label, style = appFont(17, FontWeight.Medium), color = Dime.colors.subtitleText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 12.dp))
        DimeSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** Rows that belong together, in one rounded card; put a [FormDivider] between them. */
@Composable
fun FormCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Dime.colors.primaryText.copy(alpha = 0.06f))) {
        CompositionLocalProvider(LocalInFormCard provides true) { content() }
    }
}

@Composable
fun FormDivider() {
    Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Dime.colors.primaryText.copy(alpha = 0.1f)))
}

/** A small explanation under a [FormCard], or a problem when [error]. */
@Composable
fun FormNote(text: String, error: Boolean = false) {
    Text(
        text,
        style = appFont(15, FontWeight.Medium),
        color = if (error) Dime.colors.alertRed else Dime.colors.subtitleText,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

/** Shows "12500" as "12,500" while it's typed; the text itself stays plain. */
private val ThousandsMarked = VisualTransformation { typed ->
    val shown = DimeAnalytics.groupThousands(typed.text)
    // Where each typed position lands once the commas are in. A typed comma is a decimal mark, so it isn't skipped.
    val places = IntArray(typed.length + 1)
    var at = 0
    typed.text.forEachIndexed { i, c ->
        while (shown[at] != c) at++
        places[i] = at++
    }
    places[typed.length] = shown.length
    TransformedText(AnnotatedString(shown), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = places[offset]
        override fun transformedToOriginal(offset: Int) = places.indexOfFirst { it >= offset }
    })
}

/** The amount a form is about: large and centred, the currency [symbol] dimmed before it. */
@Composable
fun AmountField(
    label: String,
    value: String,
    symbol: String,
    onValueChange: (String) -> Unit,
    allowNegative: Boolean = false,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
    keyboardActions: KeyboardActions? = null,
) {
    val colors = Dime.colors
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val resolvedActions = keyboardActions ?: KeyboardActions(
        onNext = { focusManager.moveFocus(FocusDirection.Down) },
        onDone = {
            focusManager.clearFocus(force = true)
            (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
        }
    )
    val size = when {
        value.length + symbol.length <= 8 -> 56
        value.length + symbol.length <= 12 -> 40
        else -> 26
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(remember { MutableInteractionSource() }, indication = null) { focus.requestFocus() }
            .padding(vertical = 8.dp)
    ) {
        Text(label, style = appFont(15, FontWeight.Medium), color = colors.subtitleText)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(72.dp)) {
            Text(symbol, style = appFont(size, FontWeight.Bold), color = colors.subtitleText, maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = { if (DimeAnalytics.isAmountInput(it, allowNegative)) onValueChange(it) },
                singleLine = true,
                textStyle = appFont(size, FontWeight.Bold).copy(color = colors.primaryText),
                visualTransformation = ThousandsMarked,
                cursorBrush = SolidColor(colors.primaryText),
                keyboardOptions = keyboardOptions,
                keyboardActions = resolvedActions,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .width(IntrinsicSize.Min)
                    .widthIn(min = 30.dp)
                    .focusRequester(focus)
                    .semantics { contentDescription = label },
                decorationBox = { field ->
                    Box {
                        if (value.isEmpty()) Text("0", style = appFont(size, FontWeight.Bold), color = colors.primaryText.copy(alpha = 0.3f))
                        field()
                    }
                }
            )
        }
        if (error != null) Text(error, style = appFont(15, FontWeight.Medium).copy(textAlign = TextAlign.Center), color = colors.alertRed)
    }
}

/** A typed value in a form: its [label] on the left, the text on the right, like a [DropdownRow]. */
@Composable
fun TextRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
    keyboardActions: KeyboardActions? = null,
) {
    val colors = Dime.colors
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val resolvedActions = keyboardActions ?: KeyboardActions(
        onNext = { focusManager.moveFocus(FocusDirection.Down) },
        onDone = {
            focusManager.clearFocus(force = true)
            (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
        }
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .formRow()
            .clickable(remember { MutableInteractionSource() }, indication = null) { focus.requestFocus() }
            .padding(horizontal = 16.dp)
            .heightIn(min = 56.dp)
    ) {
        Text(label, style = appFont(17, FontWeight.Medium), color = colors.subtitleText, maxLines = 1)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = appFont(17, FontWeight.SemiBold).copy(color = colors.primaryText, textAlign = TextAlign.End),
            visualTransformation = if (keyboardOptions.keyboardType == KeyboardType.Decimal) ThousandsMarked else VisualTransformation.None,
            cursorBrush = SolidColor(colors.primaryText),
            keyboardOptions = keyboardOptions,
            keyboardActions = resolvedActions,
            modifier = Modifier.weight(1f).padding(start = 16.dp).focusRequester(focus).semantics { contentDescription = label },
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) Text(placeholder, style = appFont(17, FontWeight.Medium), color = colors.subtitleText.copy(alpha = 0.75f), maxLines = 1)
                    field()
                }
            }
        )
    }
}

/** The icon of something, opening into the [EmojiPicker] when tapped. */
@Composable
fun EmojiRow(emoji: String, choices: List<String>, onPick: (String) -> Unit) {
    val colors = Dime.colors
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    var open by remember { mutableStateOf(false) }
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .formRow()
                .clickable(role = Role.Button, onClickLabel = "Choose icon") {
                    if (!open) {
                        focusManager.clearFocus(force = true)
                        (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                            ?.hideSoftInputFromWindow(view.windowToken, 0)
                    }
                    open = !open
                }
                .padding(horizontal = 16.dp)
                .heightIn(min = 56.dp)
        ) {
            Text("Icon", style = appFont(17, FontWeight.Medium), color = colors.subtitleText, modifier = Modifier.weight(1f))
            Text(emoji, style = appFont(20))
            Icon(
                painterResource(R.drawable.ic_sf_chevron_down), null, tint = colors.subtitleText,
                modifier = Modifier.padding(start = 8.dp).size(13.dp).rotate(if (open) 180f else 0f)
            )
        }
        AnimatedVisibility(open) {
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)) { EmojiPicker(emoji, choices, onPick) }
        }
    }
}

/** The days of a month to pick one from, for a [DropdownRow]'s menu. */
@Composable
fun MonthDayGrid(selected: Int, onPick: (Int) -> Unit) {
    val colors = Dime.colors
    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        (1..31).chunked(7).forEach { week ->
            Row {
                week.forEach { day ->
                    val picked = day == selected
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(2.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (picked) colors.darkBackground else Color.Transparent)
                            .clickable(role = Role.RadioButton) { onPick(day) }
                            .semantics { this.selected = picked }
                    ) { Text(day.toString(), style = appFont(17, FontWeight.Medium), color = if (picked) colors.lightIcon else colors.primaryText) }
                }
            }
        }
    }
}
