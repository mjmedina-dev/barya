package com.dime.tracker.ui.dime

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MONTH_TITLE = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private val DAY_NAME = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.US)
private val CalendarRowHeight = 44.dp

/**
 * The app's calendar, in the look of the budget editor's day grid. Highlights [start] to [end] (the same day, or
 * no [end], for a single one); days after [maxDate] can't be picked. Tapping the month's name lists the years.
 */
@Composable
fun DimeCalendar(
    start: LocalDate?,
    end: LocalDate?,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    maxDate: LocalDate? = null,
    startWeekOnMonday: Boolean = false,
) {
    val colors = Dime.colors
    val today = remember { LocalDate.now() }
    var monthKey by rememberSaveable { mutableStateOf((start ?: today).toString().take(7)) }
    var choosingYear by rememberSaveable { mutableStateOf(false) }
    val month = YearMonth.parse(monthKey)
    val maxMonth = maxDate?.let(YearMonth::from)
    val panel = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.glassTint)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClickLabel = "Choose year") { choosingYear = !choosingYear }
                    .padding(horizontal = 6.dp, vertical = 10.dp)
            ) {
                Text(month.format(MONTH_TITLE), style = appFont(17, FontWeight.SemiBold), color = colors.primaryText, maxLines = 1)
                Icon(painterResource(R.drawable.ic_sf_chevron_down), null, tint = colors.subtitleText, modifier = Modifier.size(12.dp))
            }
            Spacer(Modifier.weight(1f))
            if (!choosingYear) {
                val canGoOn = maxMonth == null || month < maxMonth
                GlassIconButton(R.drawable.ic_sf_chevron_left, "Previous month", { monthKey = month.minusMonths(1).toString() })
                GlassIconButton(
                    R.drawable.ic_sf_chevron_right, "Next month", { monthKey = month.plusMonths(1).toString() },
                    modifier = Modifier.alpha(if (canGoOn) 1f else 0.4f), enabled = canGoOn
                )
            }
        }

        // Always six weeks tall, and as tall for the years, so nothing jumps.
        Box(panel.height(CalendarRowHeight * 6 + 44.dp)) {
            if (choosingYear) {
                val years = remember(maxDate) {
                    // Twelve, so they fit without scrolling: the latest ones, or around today when the future can be picked.
                    val last = maxDate?.year ?: (today.year + 6)
                    ((last - 11)..last).toList().let { if (month.year in it) it else (it + month.year).sorted() }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = rememberLazyGridState(initialFirstVisibleItemIndex = (years.indexOf(month.year) - 7).coerceAtLeast(0)),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp)
                ) {
                    items(years, key = { it }) { year ->
                        val picked = year == month.year
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(horizontal = 6.dp, vertical = 16.dp)
                                .height(40.dp)
                                .clip(CircleShape)
                                .background(if (picked) colors.darkBackground else Color.Transparent)
                                .clickable(role = Role.Button) {
                                    val moved = month.withYear(year)
                                    monthKey = (if (maxMonth != null && moved > maxMonth) maxMonth else moved).toString()
                                    choosingYear = false
                                }
                                .semantics { selected = picked }
                        ) { Text(year.toString(), style = appFont(17, FontWeight.Medium), color = if (picked) colors.lightIcon else colors.primaryText) }
                    }
                }
            } else {
                Column(Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                    Row(Modifier.height(28.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                        (if (startWeekOnMonday) "MTWTFSS" else "SMTWTFS").forEach {
                            Text(it.toString(), style = appFont(13, FontWeight.Medium).copy(textAlign = TextAlign.Center), color = colors.subtitleText, modifier = Modifier.weight(1f))
                        }
                    }
                    val first = month.atDay(1)
                    val lead = if (startWeekOnMonday) first.dayOfWeek.value - 1 else first.dayOfWeek.value % 7
                    for (week in 0 until 6) Row(Modifier.fillMaxWidth()) {
                        for (column in 0 until 7) {
                            val number = week * 7 + column - lead + 1
                            if (number !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f).height(CalendarRowHeight))
                            else {
                                val day = month.atDay(number)
                                val last = end ?: start
                                val picked = day == start || day == last
                                val between = start != null && last != null && day > start && day < last
                                val enabled = maxDate == null || day <= maxDate
                                Box(Modifier.weight(1f).height(CalendarRowHeight), contentAlignment = Alignment.Center) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    picked -> colors.darkBackground
                                                    between -> colors.primaryText.copy(alpha = 0.12f)
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .then(if (day == today && !picked) Modifier.border(1.5.dp, colors.primaryText, CircleShape) else Modifier)
                                            .clickable(enabled = enabled, role = Role.Button) { onPick(day) }
                                            .semantics { selected = picked; contentDescription = day.format(DAY_NAME) }
                                    ) {
                                        Text(
                                            number.toString(),
                                            style = appFont(15, if (picked || day == today) FontWeight.SemiBold else FontWeight.Medium),
                                            color = when {
                                                picked -> colors.lightIcon
                                                !enabled -> colors.subtitleText.copy(alpha = 0.45f)
                                                else -> colors.primaryText
                                            },
                                            modifier = Modifier.clearAndSetSemantics {}
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
