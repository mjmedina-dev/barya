package com.dime.tracker.ui.dime

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dime.tracker.R

/** A page's title that says what it's showing, [title], in line with the buttons beside it; [page] is only read out. Tapping it opens the [options] to switch to. */
@Composable
fun <T> TitleMenu(page: String, title: String, selection: T, options: List<Pair<T, String>>, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = Dime.colors
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .height(44.dp)
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Switch") { open = true }
                .semantics(mergeDescendants = true) { heading(); contentDescription = "$page, $title" }
        ) {
            Text(title, style = appFont(28, FontWeight.SemiBold), color = colors.primaryText, maxLines = 1)
            Icon(painterResource(R.drawable.ic_sf_chevron_down), null, tint = colors.primaryText, modifier = Modifier.size(16.dp))
        }
        if (open) GlassPopoverMenu(onDismiss = { open = false }, alignment = Alignment.Start) {
            options.forEach { (value, label) ->
                GlassPopoverRow(label, selected = value == selection, onClick = { open = false; onSelect(value) })
            }
        }
    }
}
