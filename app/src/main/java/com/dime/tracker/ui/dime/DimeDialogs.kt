// Barya's Material dialogs, drawn as Dime's sheets (Dime's Android port, rafsoh/dimeApp, components/Sheet.kt). GPL-3.0.
package com.dime.tracker.ui.dime

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate

/** The gap between the fields and rows of every form in a pop-up. */
val FormSpacing = Arrangement.spacedBy(20.dp)

/** Whether a [DimeTextButton] is the sheet's main action (filled) or a secondary one (glass). */
private val LocalPrimaryAction = staticCompositionLocalOf { false }

/**
 * Material `AlertDialog`'s parameters, drawn as Dime's sheet: a centred 20 sp title with a glass close button,
 * the body, then the actions as full-width capsules (the confirm one filled).
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DimeAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape? = null,
    containerColor: Color = Color.Unspecified,
    iconContentColor: Color = Color.Unspecified,
    titleContentColor: Color = Color.Unspecified,
    textContentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(),
    /** The keyboard covers the sheet instead of moving it; the body is then always full height, so its top stays in view. */
    keyboardOver: Boolean = false,
) {
    val colors = Dime.colors
    // A form: a flick down while scrolling it mustn't throw away what was typed.
    DimeSheet(onDismiss = onDismissRequest, swipeToClose = false, keyboardOver = keyboardOver) { _ ->
        Column(
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = modifier.padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 12.dp),
        ) {
            Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(com.dime.tracker.R.drawable.ic_sf_xmark, "Close", onDismissRequest, Modifier.align(Alignment.CenterStart))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 52.dp)) {
                    if (icon != null) CompositionLocalProvider(LocalContentColor provides colors.primaryText) { icon() }
                    if (title != null) CompositionLocalProvider(
                        LocalContentColor provides colors.primaryText,
                        LocalTextStyle provides appFont(20, FontWeight.SemiBold).copy(textAlign = TextAlign.Center),
                    ) { title() }
                }
            }
            if (text != null) {
                val maxBody = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.7f).dp
                // Gives way when the keyboard leaves less room, so the buttons stay in view.
                Column(Modifier.weight(1f, fill = false).heightIn(min = if (keyboardOver) maxBody else 0.dp, max = maxBody)) {
                    CompositionLocalProvider(
                        LocalContentColor provides colors.subtitleText,
                        LocalTextStyle provides appFont(17, FontWeight.Medium),
                    ) { text() }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                if (dismissButton != null) Box(Modifier.weight(1f)) { dismissButton() }
                Box(Modifier.weight(1f)) {
                    CompositionLocalProvider(LocalPrimaryAction provides true) { confirmButton() }
                }
            }
        }
    }
}

/** One choice in a pop-up's list, 52 points tall, ticked when [selected]; [detail] is shown dimmed at its end. */
@Composable
fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit, detail: String? = null) {
    val c = Dime.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) c.primaryText.copy(alpha = 0.06f) else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp)
    ) {
        Text(
            label,
            style = appFont(17, if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = c.primaryText,
            modifier = Modifier.weight(1f)
        )
        if (detail != null) Text(detail, style = appFont(15, FontWeight.Medium), color = c.subtitleText)
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(com.dime.tracker.R.drawable.ic_sf_checkmark), null, tint = c.primaryText,
            modifier = Modifier.width(16.dp).alpha(if (selected) 1f else 0f)
        )
    }
}

/** Asks before deleting something; every delete in the app uses it. [extra] goes under the message. */
@Composable
fun DeleteDialog(title: String, message: String, onDismiss: () -> Unit, onDelete: () -> Unit, extra: (@Composable () -> Unit)? = null) {
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = FormSpacing) {
                Text(message)
                extra?.invoke()
            }
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            DimeTextButton(onClick = onDelete, colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = Dime.colors.alertRed)) { Text("Delete") }
        }
    )
}

/** Material `DatePickerDialog`'s parameters, drawn as a Dime sheet. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DimeDatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    shape: Shape? = null,
    properties: DialogProperties = DialogProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    DimeAlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        modifier = modifier,
        // A month is taller than a phone on its side.
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { content() } },
    )
}

/** [DimeCalendar] for one day, on Material's picker [state]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DimeDatePicker(state: DatePickerState, modifier: Modifier = Modifier, startWeekOnMonday: Boolean = false) {
    val day = state.selectedDateMillis?.let { LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MILLIS)) }
    DimeCalendar(day, day, onPick = { state.selectedDateMillis = it.toEpochDay() * DAY_MILLIS }, modifier = modifier, startWeekOnMonday = startWeekOnMonday)
}

private const val DAY_MILLIS = 86_400_000L

/**
 * Material `TextButton`'s parameters as Dime's capsule button: full width, 50 dp, 17 sp semibold. In a
 * [DimeAlertDialog]'s confirm slot it's filled; otherwise glass. A red content colour stays red.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DimeTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: ButtonColors? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    primary: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val c = Dime.colors
    val primary = primary || LocalPrimaryAction.current
    val custom = colors?.contentColor?.takeIf { it != Color.Unspecified && it != Color.Transparent }
    // A main button that can't be used yet turns pale with dark text, instead of faint text on the full colour.
    val waiting = !enabled && primary && custom == null
    val foreground = when {
        custom != null -> custom
        waiting -> c.primaryText.copy(alpha = 0.65f)
        primary -> c.lightIcon
        else -> c.primaryText
    }
    val fill = when {
        custom != null && primary -> custom.copy(alpha = 0.2f)
        waiting -> c.darkBackground.copy(alpha = 0.18f)
        primary -> c.darkBackground
        else -> null
    }
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .then(if (fill != null) Modifier.clip(CircleShape).background(fill) else Modifier.glass(CircleShape))
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled || waiting) 1f else 0.5f)
            .padding(contentPadding),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides foreground,
            LocalTextStyle provides appFont(17, FontWeight.SemiBold),
        ) { content() }
    }
}

/** Material `OutlinedTextField`'s parameters as Dime's field: a soft rounded fill, no outline. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DimeTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    textStyle: TextStyle = appFont(17, FontWeight.Medium),
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    shape: Shape? = null,
) {
    val c = Dime.colors
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        textStyle = textStyle,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        suffix = suffix,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        shape = RoundedCornerShape(16.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = c.primaryText.copy(alpha = 0.06f),
            unfocusedContainerColor = c.primaryText.copy(alpha = 0.06f),
            disabledContainerColor = c.primaryText.copy(alpha = 0.03f),
            errorContainerColor = c.alertRed.copy(alpha = 0.08f),
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent,
            focusedTextColor = c.primaryText,
            unfocusedTextColor = c.primaryText,
            cursorColor = c.primaryText,
            focusedLabelColor = c.subtitleText,
            unfocusedLabelColor = c.subtitleText,
            errorLabelColor = c.alertRed,
        ),
    )
}

/** Material `Switch`'s parameters as Dime's iOS-style toggle. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DimeSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: androidx.compose.material3.SwitchColors? = null,
) {
    Box(
        modifier
            .clip(CircleShape)
            .then(
                if (onCheckedChange != null) Modifier.clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
                else Modifier
            )
            .alpha(if (enabled) 1f else 0.5f)
    ) { DimeToggle(checked) }
}
