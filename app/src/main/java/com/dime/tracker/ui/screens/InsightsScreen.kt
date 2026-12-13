package com.dime.tracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Category
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.DimeColorPalette
import com.dime.tracker.model.TimePeriod
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.ui.components.CategoryEmojiTile
import com.dime.tracker.ui.components.DimeBudgetMeter
import com.dime.tracker.ui.components.DimeDonutChart
import com.dime.tracker.ui.components.DimeDualAmountText
import com.dime.tracker.ui.components.DimeEmptyState
import com.dime.tracker.ui.components.DimeFloatingPeriodStepper
import com.dime.tracker.ui.components.DimeInsightsCard
import com.dime.tracker.ui.components.DimeTrendBarChart
import com.dime.tracker.ui.components.SectionHeader
import com.dime.tracker.ui.theme.BaryaTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.max

private val INSIGHTS_DATE_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val INSIGHTS_YEAR_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

@Composable
fun InsightsScreen(
    transactions: List<Transaction>,
    categoriesById: Map<Long, Category>,
    selectedPeriod: TimePeriod,
    onSelectPeriod: (TimePeriod) -> Unit,
    settings: AppSettings,
    onEditTransaction: (Transaction) -> Unit,
    today: LocalDate = LocalDate.now(),
    modifier: Modifier = Modifier
) {
    var activeType by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    var periodOffset by rememberSaveable(selectedPeriod) { mutableIntStateOf(0) }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }

    val effectiveType = if (!settings.incomeTracking) TransactionType.EXPENSE else activeType
    val effectivePeriod = if (selectedPeriod == TimePeriod.TODAY) TimePeriod.MONTH else selectedPeriod
    val currency = settings.currency
    val todayEpoch = today.toEpochDay()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val pastTransactions = remember(transactions, todayEpoch) {
        transactions.filter { it.dateEpochDay <= todayEpoch }
    }

    val periodTransactions = remember(pastTransactions, effectivePeriod, settings.startWeekOnMonday, periodOffset, todayEpoch) {
        DimeAnalytics.filterByPeriod(
            transactions = pastTransactions,
            period = effectivePeriod,
            referenceDate = today,
            startWeekOnMonday = settings.startWeekOnMonday,
            periodOffset = periodOffset
        )
    }

    val breakdown = remember(periodTransactions, categoriesById, effectiveType) {
        DimeAnalytics.calculateCategoryBreakdown(periodTransactions, categoriesById, effectiveType)
    }

    val trendBars = remember(pastTransactions, effectivePeriod, settings.startWeekOnMonday, periodOffset, todayEpoch) {
        DimeAnalytics.calculateTrendBars(
            allTransactions = pastTransactions,
            period = effectivePeriod,
            referenceDate = today,
            startWeekOnMonday = settings.startWeekOnMonday,
            periodOffset = periodOffset
        )
    }

    val totalForType = remember(breakdown) { breakdown.sumOf { it.totalAmount } }

    val elapsedDays = remember(effectivePeriod, periodTransactions, settings.startWeekOnMonday, periodOffset, todayEpoch) {
        val range = DimeAnalytics.periodRange(effectivePeriod, today, settings.startWeekOnMonday, periodOffset)
        if (range != null) {
            val effectiveEnd = if (periodOffset == 0 && today < range.second) today else range.second
            max(1, ChronoUnit.DAYS.between(range.first, effectiveEnd).toInt() + 1)
        } else {
            val minDay = periodTransactions.minOfOrNull { it.dateEpochDay } ?: todayEpoch
            max(1, (todayEpoch - minDay).toInt() + 1)
        }
    }
    val dailyAverage = totalForType / elapsedDays

    val largestEntries = remember(periodTransactions, effectiveType) {
        periodTransactions
            .filter { it.type == effectiveType }
            .sortedByDescending { it.amount }
            .take(3)
    }

    val stepperTitle = remember(effectivePeriod, settings.startWeekOnMonday, periodOffset, todayEpoch) {
        DimeAnalytics.formatPeriodStepperTitle(
            period = effectivePeriod,
            referenceDate = today,
            startWeekOnMonday = settings.startWeekOnMonday,
            periodOffset = periodOffset
        )
    }

    val selectedItem = breakdown.firstOrNull { it.category.id == selectedCategoryId }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BaryaTheme.colors.primaryBackground)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Header ("Insights" + Dime's Spent / Income segmented pill)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.insights_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = BaryaTheme.colors.primaryText,
                    modifier = Modifier.semantics { heading() }
                )

                if (settings.incomeTracking) {
                    Surface(
                        shape = CircleShape,
                        color = BaryaTheme.colors.secondaryBackground
                    ) {
                        Row(modifier = Modifier.padding(3.dp)) {
                            listOf(
                                TransactionType.EXPENSE to "Spent",
                                TransactionType.INCOME to "Income"
                            ).forEach { (type, label) ->
                                val selected = effectiveType == type
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) BaryaTheme.colors.primaryBackground
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            activeType = type
                                            selectedCategoryId = null
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) BaryaTheme.colors.primaryText else BaryaTheme.colors.subtitleText
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (pastTransactions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = navBottom + 72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    DimeEmptyState(
                        iconRes = R.drawable.ic_dime_piechart,
                        title = stringResource(R.string.insights_empty_title)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = navBottom + 148.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "trend_card") {
                        DimeInsightsCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Column {
                                    Text(
                                        text = if (effectiveType == TransactionType.INCOME) "Total Earned" else "Total Spent",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = BaryaTheme.colors.subtitleText
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    DimeDualAmountText(
                                        parts = DimeAnalytics.splitCurrency(
                                            amount = totalForType,
                                            currency = currency,
                                            showCents = settings.showCents
                                        ),
                                        style = MaterialTheme.typography.displaySmall,
                                        digitColor = if (effectiveType == TransactionType.INCOME) {
                                            BaryaTheme.colors.incomeGreen
                                        } else {
                                            BaryaTheme.colors.primaryText
                                        }
                                    )
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Daily Avg",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = BaryaTheme.colors.subtitleText
                                    )
                                    Text(
                                        text = DimeAnalytics.formatCurrency(dailyAverage, currency, settings.showCents),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = BaryaTheme.colors.primaryText
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(18.dp))

                            DimeTrendBarChart(
                                bars = trendBars,
                                currency = currency,
                                showCents = settings.showCents,
                                isIncomeMode = effectiveType == TransactionType.INCOME
                            )
                        }
                    }

                    item(key = "donut_card") {
                        DimeInsightsCard {
                            Text(
                                text = "Breakdown",
                                style = MaterialTheme.typography.labelLarge,
                                color = BaryaTheme.colors.subtitleText,
                                modifier = Modifier.semantics { heading() }
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                DimeDonutChart(
                                    items = breakdown,
                                    selectedCategoryId = selectedCategoryId,
                                    onSelectCategory = { selectedCategoryId = it },
                                    centerTitle = selectedItem?.let { "${it.category.emoji} ${it.category.name}" }
                                        ?: stepperTitle,
                                    centerParts = DimeAnalytics.splitCurrency(
                                        amount = selectedItem?.totalAmount ?: totalForType,
                                        currency = currency,
                                        showCents = settings.showCents
                                    ),
                                    centerSubtitle = selectedItem?.let {
                                        "${"%.0f".format(Locale.US, it.percentage)}%"
                                    } ?: if (breakdown.isNotEmpty()) "${breakdown.size} categories" else "No logs",
                                    animated = settings.animatedCharts
                                )
                            }
                        }
                    }

                    if (breakdown.isNotEmpty()) {
                        items(breakdown, key = { it.category.id }) { item ->
                            val isSelected = selectedCategoryId == item.category.id
                            val catColor = Color(item.category.colorHex)
                            DimeInsightsCard(
                                onClick = {
                                    selectedCategoryId = if (isSelected) null else item.category.id
                                },
                                padding = PaddingValues(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CategoryEmojiTile(
                                        emoji = item.category.emoji,
                                        colorHex = item.category.colorHex,
                                        size = 42.dp,
                                        isSelected = isSelected
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = item.category.name,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = BaryaTheme.colors.primaryText
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .clip(MaterialTheme.shapes.extraSmall)
                                                        .background(catColor.copy(alpha = 0.22f))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = "${"%.0f".format(Locale.US, item.percentage)}%",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = catColor
                                                    )
                                                }
                                            }
                                            Text(
                                                text = DimeAnalytics.formatCurrency(item.totalAmount, currency, settings.showCents),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = BaryaTheme.colors.primaryText
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        DimeBudgetMeter(
                                            progressRatio = item.percentage / 100f,
                                            fillColor = catColor,
                                            elapsedRatio = null,
                                            height = 8.dp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (largestEntries.isNotEmpty()) {
                        item(key = "largest_header") {
                            SectionHeader(
                                title = if (effectiveType == TransactionType.INCOME) "Largest Income" else "Largest Expenses"
                            )
                        }
                        item(key = "largest_card") {
                            DimeInsightsCard(padding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)) {
                                largestEntries.forEach { tx ->
                                    val cat = categoriesById[tx.categoryId]
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(MaterialTheme.shapes.small)
                                            .clickable { onEditTransaction(tx) }
                                            .padding(vertical = 8.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CategoryEmojiTile(
                                            emoji = cat?.emoji ?: "📌",
                                            colorHex = cat?.colorHex ?: DimeColorPalette.categoryColors.first(),
                                            size = 38.dp
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tx.note.ifBlank { cat?.name ?: "Entry" },
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = BaryaTheme.colors.primaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (tx.localDate.year == today.year) {
                                                    tx.localDate.format(INSIGHTS_DATE_FMT)
                                                } else {
                                                    tx.localDate.format(INSIGHTS_YEAR_DATE_FMT)
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = BaryaTheme.colors.subtitleText
                                            )
                                        }
                                        Text(
                                            text = DimeAnalytics.formatCurrency(tx.amount, currency, settings.showCents),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = BaryaTheme.colors.primaryText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (pastTransactions.isNotEmpty()) {
            DimeFloatingPeriodStepper(
                title = stepperTitle,
                selectedPeriod = effectivePeriod,
                canStepForward = periodOffset < 0,
                onStepBackward = {
                    periodOffset -= 1
                    selectedCategoryId = null
                },
                onStepForward = {
                    if (periodOffset < 0) {
                        periodOffset += 1
                        selectedCategoryId = null
                    }
                },
                onSelectPeriod = { next ->
                    periodOffset = 0
                    selectedCategoryId = null
                    onSelectPeriod(next)
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 72.dp)
            )
        }
    }
}
