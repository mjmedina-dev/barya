// Adapted from Dime's Android port (rafsoh/dimeApp, settings/SettingsComponents.kt, commit 9eb8de5). GPL-3.0.
// The sections and rows follow Receiptify's Settings.
package com.dime.tracker.ui.dime

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.R

private val RowHeight = 52.dp
internal val SettingsCardRadius = 24.dp

/** A small heading over a card of rows, with an optional explanation under it. */
@Composable
internal fun SettingsSection(title: String, footer: String? = null, content: @Composable ColumnScope.() -> Unit) = Column {
    SettingsHeading(title)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(SettingsCardRadius)).background(Dime.colors.settings).padding(vertical = 2.dp),
        content = content
    )
    if (footer != null) Text(
        footer,
        style = appFont(13).copy(lineHeight = 18.sp),
        color = Dime.colors.subtitleText,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
    )
}

@Composable
internal fun SettingsHeading(title: String) = Text(
    title,
    style = appFont(15, FontWeight.SemiBold),
    color = Dime.colors.subtitleText,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).semantics { heading() }
)

/** The line between two rows, from the title's edge to the card's inset. */
@Composable
internal fun SettingsHairline(start: Dp = 58.dp) = HorizontalDivider(
    Modifier.padding(start = start, end = 16.dp), 0.5.dp,
    if (Dime.colors.isDark) Color(0x99545458) else Color(0x4A3C3C43)
)

/** A white symbol on a coloured square. */
@Composable
private fun SettingsBadge(@DrawableRes icon: Int, color: Color) = Box(
    Modifier.size(30.dp).background(color, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center
) { Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(18.dp)) }

/** A title with its [value] at the end, or under it when a narrow screen or large text leaves no room beside it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowScope.TitleAndValue(title: String, value: String?) = FlowRow(
    horizontalArrangement = Arrangement.SpaceBetween,
    modifier = Modifier.weight(1f).padding(vertical = 6.dp)
) {
    Text(title, style = appFont(17), color = Dime.colors.primaryText, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 12.dp))
    if (value != null) Text(value, style = appFont(17), color = Dime.colors.subtitleText, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Opens something: a badge, the title, its current [value] and a chevron. */
@Composable
internal fun SettingsLinkRow(@DrawableRes icon: Int, color: Color, title: String, value: String? = null, enabled: Boolean = true, onClick: () -> Unit) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = RowHeight)
        .alpha(if (enabled) 1f else 0.4f)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp)
) {
    SettingsBadge(icon, color)
    TitleAndValue(title, value)
    Icon(painterResource(R.drawable.ic_sf_chevron_right), null, tint = Dime.colors.darkIcon.copy(alpha = 0.6f), modifier = Modifier.size(8.dp, 14.dp))
}

/** Turns something on or off; the whole row toggles it. */
@Composable
internal fun SettingsSwitchRow(@DrawableRes icon: Int, color: Color, title: String, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = RowHeight)
        .toggleable(checked, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 16.dp)
) {
    SettingsBadge(icon, color)
    // Long names wrap on a narrow phone instead of being cut.
    Text(title, style = appFont(17), color = Dime.colors.primaryText, modifier = Modifier.weight(1f).padding(vertical = 6.dp))
    DimeToggle(checked)
}

/** Only tells something; it can't be tapped. */
@Composable
internal fun SettingsInfoRow(@DrawableRes icon: Int, color: Color, title: String, value: String) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier.fillMaxWidth().heightIn(min = RowHeight).padding(horizontal = 16.dp).semantics(mergeDescendants = true) {}
) {
    SettingsBadge(icon, color)
    TitleAndValue(title, value)
}

/** Something that can't be undone, in red and without a badge. */
@Composable
internal fun SettingsActionRow(title: String, onClick: () -> Unit) = Box(
    contentAlignment = Alignment.CenterStart,
    modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = RowHeight)
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 6.dp)
) { Text(title, style = appFont(17), color = Dime.colors.alertRed) }

/** iOS 26's toggle: a 63 by 28 point track with a 38 by 24 point thumb. */
@Composable
fun DimeToggle(checked: Boolean) {
    val colors = Dime.colors
    val off = if (colors.isDark) Color(0xFF5A5A5E) else Color(0xFFC2C2C4)
    val track by animateColorAsState(if (checked) colors.switchGreen else off, label = "track")
    val thumb by animateDpAsState(if (checked) 63.dp - 38.dp - 2.dp else 2.dp, label = "thumb")
    // Both are read while drawing and placing, so the animation doesn't recompose the row.
    Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.size(63.dp, 28.dp).clip(CircleShape).drawBehind { drawRect(track) }) {
        Box(Modifier.offset { IntOffset(thumb.roundToPx(), 0) }.size(38.dp, 24.dp).background(Color.White, CircleShape))
    }
}
