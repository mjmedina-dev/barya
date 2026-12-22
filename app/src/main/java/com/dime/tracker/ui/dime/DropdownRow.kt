package com.dime.tracker.ui.dime

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.data.Account
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A form row showing [label] and the chosen [value] that opens a menu of choices: put [GlassPopoverRow]s in
 * [menu], calling `close` when one is picked. [keepKeyboard] leaves an open keyboard up while choosing.
 */
@Composable
fun DropdownRow(
    label: String,
    value: String,
    above: Boolean = false,
    keepKeyboard: Boolean = false,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    val colors = Dime.colors
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .formRow()
                .clickable(role = Role.DropdownList) {
                    if (!open && !keepKeyboard) {
                        focusManager.clearFocus(force = true)
                        (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                            ?.hideSoftInputFromWindow(view.windowToken, 0)
                    }
                    open = !open
                }
                .padding(horizontal = 16.dp)
                .heightIn(min = 56.dp)
        ) {
            Text(label, style = appFont(17, FontWeight.Medium), color = colors.subtitleText, maxLines = 1)
            Text(
                value,
                style = appFont(17, FontWeight.SemiBold).copy(textAlign = TextAlign.End),
                color = colors.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 12.dp)
            )
            Icon(painterResource(R.drawable.ic_sf_chevron_up_chevron_down), null, tint = colors.subtitleText, modifier = Modifier.padding(start = 6.dp).size(13.dp))
        }
        if (open) GlassPopoverMenu(onDismiss = { open = false }, alignment = Alignment.End, above = above, focusable = !keepKeyboard) {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) { menu { open = false } }
        }
    }
}

/** Writes an amount in the app's currency; provided by Plan for its forms. */
internal val LocalMoneyFormat = androidx.compose.runtime.staticCompositionLocalOf<((Double) -> String)?> { null }

/**
 * Which account money comes from or goes to, as a [DropdownRow]; [none] names the choice of no account ([NO_ACCOUNT]). Each shows
 * its [balance], if given.
 */
@Composable
internal fun AccountDropdown(
    label: String,
    accounts: List<Account>,
    selected: Long?,
    none: String = NO_ACCOUNT,
    /** Said beside [none] in the menu: what choosing it leaves out. */
    noneDetail: String? = null,
    balance: ((Double) -> String)? = LocalMoneyFormat.current,
    onSelect: (Long?) -> Unit,
) {
    val account = accounts.firstOrNull { it.id == selected }
    DropdownRow(label, account?.let { "${it.type.emoji} ${it.name}" } ?: none, above = true) { close ->
        accounts.forEach { a ->
            GlassPopoverRow(
                a.name,
                selected = a.id == account?.id,
                detail = balance?.invoke(a.balance),
                onClick = { close(); onSelect(a.id) },
                icon = { Text(a.type.emoji, style = appFont(17)) }
            )
        }
        GlassPopoverRow(none, selected = account == null, subtitle = noneDetail, onClick = { close(); onSelect(null) })
    }
}

/** The choice of no account, wherever money could come from or go to one. */
internal const val NO_ACCOUNT = "No Account"

/** A date in a form, in the look of a [DropdownRow]. With [onClear], a set date can be taken off again. */
@Composable
fun DateRow(label: String, date: LocalDate?, onClick: () -> Unit, onClear: (() -> Unit)? = null) {
    val colors = Dime.colors
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .formRow()
            .clickable(role = Role.Button) {
                focusManager.clearFocus(force = true)
                (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                    ?.hideSoftInputFromWindow(view.windowToken, 0)
                onClick()
            }
            .padding(start = 16.dp, end = if (date != null && onClear != null) 4.dp else 16.dp)
            .heightIn(min = 56.dp)
    ) {
        Text(label, style = appFont(17, FontWeight.Medium), color = colors.subtitleText, maxLines = 1)
        Text(
            date?.format(ROW_DATE) ?: "None",
            style = appFont(17, FontWeight.SemiBold).copy(textAlign = TextAlign.End),
            color = if (date != null) colors.primaryText else colors.subtitleText,
            maxLines = 1,
            modifier = Modifier.weight(1f).padding(start = 12.dp)
        )
        if (date != null && onClear != null) Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Clear date", onClick = onClear)
        ) { Icon(painterResource(R.drawable.ic_sf_xmark), "Clear date", tint = colors.subtitleText, modifier = Modifier.size(13.dp)) }
        else Icon(painterResource(R.drawable.ic_sf_calendar), null, tint = colors.subtitleText, modifier = Modifier.padding(start = 8.dp).size(16.dp))
    }
}

private val ROW_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
