// First launch: choosing a theme, with the real Log screen previewing it on a small phone.
package com.dime.tracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dime.tracker.PreviewTabBar
import com.dime.tracker.data.DimeDatabase
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.LogSummaryMode
import com.dime.tracker.model.ThemeMode
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.ui.dime.DropdownRow
import com.dime.tracker.ui.dime.FormCard
import com.dime.tracker.ui.dime.GlassPopoverRow
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.theme.BaryaTheme
import java.time.LocalDate

@Composable
internal fun ThemePage(selected: ThemeMode, onSelect: (ThemeMode) -> Unit, onNext: () -> Unit) {
    val colors = BaryaTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.primaryBackground)
            .padding(WindowInsets.systemBars.asPaddingValues())
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
        ) {
            Text("Choose your look", style = appFont(28, FontWeight.SemiBold), color = colors.primaryText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
            Text(
                "System follows your phone. You can change this in Settings anytime.",
                style = appFont(17),
                color = colors.subtitleText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, start = 8.dp, end = 8.dp, bottom = 20.dp)
            )
            FormCard {
                DropdownRow("Theme", selected.label) { close ->
                    ThemeMode.entries.forEach { mode ->
                        GlassPopoverRow(mode.label, selected = mode == selected, onClick = { close(); onSelect(mode) })
                    }
                }
            }
            ThemePreview(selected, Modifier.padding(top = 24.dp, bottom = 28.dp))
        }
        WhiteButton("Continue", onClick = onNext)
    }
}

private const val SCALE = 0.52f

/**
 * The real Log screen with made-up entries, drawn small. Picking a theme changes the whole app, so this only has
 * to use the colours around it. Nothing in it can be tapped, and nothing in it is saved.
 */
@Composable
private fun ThemePreview(mode: ThemeMode, modifier: Modifier = Modifier) {
    val colors = BaryaTheme.colors
    val today = remember { LocalDate.now() }
    val categories = remember { DimeDatabase.defaultCategories().mapIndexed { i, c -> c.copy(id = i + 1L) } }
    val entries = remember {
        val now = System.currentTimeMillis()
        listOf(
            Triple(0L, "Coffee", "Iced latte" to 165.0),
            Triple(0L, "Food", "Lunch with friends" to 320.0),
            Triple(0L, "Transport", "Ride home" to 48.0),
            Triple(1L, "Paycheck", "Salary" to 18500.0),
            Triple(1L, "Groceries", "Weekly groceries" to 1240.5),
            Triple(1L, "Subscriptions", "Music" to 149.0),
        ).mapIndexed { i, (ago, name, entry) ->
            val category = categories.first { it.name == name }
            Transaction(
                id = i + 1L, amount = entry.second, note = entry.first, categoryId = category.id, type = category.type,
                dateEpochDay = today.toEpochDay() - ago, createdAtMillis = now - i * 3_600_000L
            )
        }
    }
    val frame = RoundedCornerShape(34.dp)
    Box(
        modifier
            .shadow(20.dp, frame)
            .background(Color(0xFF17181B), frame)
            .border(1.dp, Color(0x738C8C96), frame)
            .padding(5.dp)
            .size(width = (375 * SCALE).dp, height = (740 * SCALE).dp)
            .clip(RoundedCornerShape(29.dp))
            .background(colors.primaryBackground)
            .clearAndSetSemantics { contentDescription = "Preview of the ${mode.label} theme" }
    ) {
        // A smaller density shrinks everything alike, and stays sharp.
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * SCALE, fontScale = 1f)) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().height(46.dp).padding(start = 30.dp, end = 30.dp, top = 10.dp)
                ) {
                    Text("9:41", style = appFont(17, FontWeight.SemiBold), color = colors.primaryText)
                    Box(Modifier.size(14.dp).background(Color.Black, CircleShape))
                    Box(Modifier.size(width = 26.dp, height = 13.dp).background(colors.primaryText, RoundedCornerShape(4.dp)))
                }
                LogScreen(
                    transactions = entries,
                    transactionsById = remember { entries.associateBy { it.id } },
                    categories = categories,
                    categoriesById = remember { categories.associateBy { it.id } },
                    selectedPeriod = TimePeriod.TODAY,
                    onSelectPeriod = {},
                    settings = remember { AppSettings(logSummaryMode = LogSummaryMode.TOTAL_SPENT) },
                    onSelectSummaryMode = {},
                    onAddClick = {},
                    onEditTransaction = {},
                    today = today,
                    modifier = Modifier.weight(1f)
                )
            }
            PreviewTabBar(Modifier.align(Alignment.BottomCenter))
        }
        // On top of it all, so touches stop here; dragging still scrolls the page.
        Box(Modifier.fillMaxSize().pointerInput(Unit) {})
    }
}
