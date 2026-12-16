// Adapted from Dime's Android port (rafsoh/dimeApp, settings/SettingsComponents.kt, commit 9eb8de5). GPL-3.0.
package com.dime.tracker.ui.dime

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal val RowHeight = 48.dp

/** The iOS toggle's tint, `.green`. */
private val ToggleOn get() = Color(0xFF34C759)
private val ToggleOnDark get() = Color(0xFF30D158)

/** A title and an iOS toggle; the whole row toggles it. */
@Composable
internal fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, icon: @Composable () -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = RowHeight).toggleable(checked, role = Role.Switch, onValueChange = onChange),
    ) {
        icon()
        Text(title, style = appFont(17, weight), color = Dime.colors.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        DimeToggle(checked)
    }
}

/** iOS 26's toggle: a 63 by 28 point track with a 38 by 24 point thumb. */
@Composable
fun DimeToggle(checked: Boolean) {
    val colors = Dime.colors
    val on = if (colors.isDark) ToggleOnDark else ToggleOn
    val off = if (colors.isDark) Color(0xFF5A5A5E) else Color(0xFFC2C2C4)
    val track by animateColorAsState(if (checked) on else off, label = "track")
    val thumb by animateDpAsState(if (checked) 63.dp - 38.dp - 2.dp else 2.dp, label = "thumb")
    Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.size(63.dp, 28.dp).background(track, CircleShape)) {
        Box(Modifier.offset(x = thumb).size(38.dp, 24.dp).background(Color.White, CircleShape))
    }
}

