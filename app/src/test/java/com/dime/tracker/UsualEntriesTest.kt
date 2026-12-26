package com.dime.tracker

import com.dime.tracker.data.Account
import com.dime.tracker.model.Category
import com.dime.tracker.model.DebtPart
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.RepeatCycle
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.model.UsualEntry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** What the app offers for one tap, and which category a new entry starts on. */
class UsualEntriesTest {
    private val today = LocalDate.of(2026, 12, 26)
    private val food = Category(id = 1, name = "Food", emoji = "🍔", colorHex = 0, type = TransactionType.EXPENSE)
    private val transport = Category(id = 2, name = "Transport", emoji = "🚌", colorHex = 0, type = TransactionType.EXPENSE)
    private val loans = Category(id = 3, name = "Debts & Loans", emoji = "🤝", colorHex = 0, type = TransactionType.EXPENSE, systemKey = Category.SYSTEM_KEY_DEBT)
    private val salary = Category(id = 4, name = "Salary", emoji = "💰", colorHex = 0, type = TransactionType.INCOME)
    private val all = listOf(food, transport, loans, salary)
    private val categories = all.associateBy { it.id }

    private fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun entry(note: String, amount: Double, daysAgo: Long, category: Long = 1, hour: Int = 12, account: Long? = null) = today.minusDays(daysAgo).let {
        Transaction(amount = amount, note = note, categoryId = category, type = categories.getValue(category).type, dateEpochDay = it.toEpochDay(), createdAtMillis = at(it, hour), accountId = account)
    }

    private fun usual(entries: List<Transaction>, hour: Int = 12, type: TransactionType = TransactionType.EXPENSE, limit: Int = 4) =
        DimeAnalytics.usualEntries(entries, categories, type, at(today, hour), limit)

    @After
    fun showEveryAccount() {
        DimeAnalytics.hiddenAccountIds = emptySet()
    }

    @Test
    fun whatIsLoggedAgainAndAgainIsOffered() {
        val entries = listOf(
            entry("Jeep fare", 14.0, 1, category = 2, account = 5), entry("jeep fare ", 14.0, 2, category = 2), entry("Jeep fare", 13.0, 3, category = 2), entry("Jeep fare", 14.0, 4, category = 2),
            entry("Lunch", 80.0, 1), entry("Lunch", 95.0, 2), entry("Lunch", 120.0, 3),
            entry("Shoes", 1500.0, 2)
        )
        val offered = usual(entries)
        assertEquals(2, offered.size)
        // The amount is filled in only when it's nearly always the same, and the account is the last one used.
        assertTrue(UsualEntry("Jeep fare", 14.0, 2, 5) in offered)
        assertTrue(UsualEntry("Lunch", null, 1, null) in offered)
        assertEquals(1, usual(entries, limit = 1).size)
        assertTrue(usual(entries, type = TransactionType.INCOME).isEmpty())
    }

    @Test
    fun theHourAndTheLastDaysDecideTheOrder() {
        val entries = (1L..5L).flatMap { listOf(entry("Breakfast", 50.0, it, hour = 7), entry("Dinner", 90.0, it, hour = 19)) }
        assertEquals("Breakfast", usual(entries, hour = 7).first().note)
        assertEquals("Dinner", usual(entries, hour = 20).first().note)
        // Often, but long ago, comes after what is logged now.
        val old = (60L..66L).map { entry("Gym", 100.0, it) } + listOf(entry("Coffee", 60.0, 1), entry("Coffee", 60.0, 2))
        assertEquals("Coffee", usual(old).first().note)
    }

    @Test
    fun whatTheAppOrAnotherPlaceLogsIsNotOffered() {
        fun twice(change: (Transaction) -> Transaction) = listOf(entry("X", 10.0, 1), entry("X", 10.0, 2)).map(change)
        assertEquals(1, usual(twice { it }).size)
        assertTrue(usual(twice { it.copy(templateId = 9) }).isEmpty())
        assertTrue(usual(twice { it.copy(repeatCycle = RepeatCycle.MONTHLY) }).isEmpty())
        assertTrue(usual(twice { it.copy(categoryId = 3, debtId = 1, debtPart = DebtPart.ORIGIN) }).isEmpty())
        assertTrue("dated ahead", usual(twice { it.copy(dateEpochDay = today.plusDays(1).toEpochDay()) }).isEmpty())
        assertTrue("three months ago", usual(twice { it.copy(dateEpochDay = it.dateEpochDay - 90) }).isEmpty())
        assertTrue("its category is gone", usual(twice { it.copy(categoryId = 99) }).isEmpty())
        DimeAnalytics.hiddenAccountIds = setOf(7L)
        assertTrue(usual(twice { it.copy(accountId = 7) }).isEmpty())
        // Without a note there is only the amount to offer.
        assertEquals(10.0, usual(twice { it.copy(note = "") }).single().amount!!, 0.0)
        assertTrue(usual(listOf(entry("", 10.0, 1), entry("", 25.0, 2))).isEmpty())
    }

    @Test
    fun aNewEntryStartsOnTheCategoryUsedMostLately() {
        val entries = listOf(entry("a", 1.0, 1, category = 2), entry("b", 1.0, 2, category = 2), entry("c", 1.0, 1), entry("d", 1.0, 40), entry("e", 1.0, 41), entry("f", 1.0, 0, category = 3))
        assertEquals(2L, DimeAnalytics.usualCategoryId(entries, all, TransactionType.EXPENSE, today))
        assertNull(DimeAnalytics.usualCategoryId(entries, all, TransactionType.INCOME, today))
        assertNull(DimeAnalytics.usualCategoryId(emptyList(), all, TransactionType.EXPENSE, today))
        assertNull("only from long ago", DimeAnalytics.usualCategoryId(listOf(entry("a", 1.0, 61)), all, TransactionType.EXPENSE, today))
    }

    @Test
    fun aNoteSeenBeforeBringsItsCategory() {
        val entries = listOf(entry("Grab", 1.0, 9), entry("Grab", 1.0, 3, category = 2), entry("Grab food", 1.0, 1))
        assertEquals(2L, DimeAnalytics.categoryForNote(" grab ", entries, TransactionType.EXPENSE))
        assertNull(DimeAnalytics.categoryForNote("Gra", entries, TransactionType.EXPENSE))
        assertNull(DimeAnalytics.categoryForNote(" ", entries, TransactionType.EXPENSE))
        assertNull(DimeAnalytics.categoryForNote("Grab", entries, TransactionType.INCOME))
    }

    @Test
    fun loansAndPaymentsAreNotLoggedAgain() {
        assertTrue(DimeAnalytics.canLogAgain(entry("Lunch", 80.0, 1), categories))
        assertTrue("a charge of a series can", DimeAnalytics.canLogAgain(entry("Water", 80.0, 1).copy(templateId = 4), categories))
        assertFalse(DimeAnalytics.canLogAgain(entry("Lent", 80.0, 1, category = 3), categories))
        assertFalse(DimeAnalytics.canLogAgain(entry("Lunch", 80.0, 1).copy(debtId = 1, debtPart = DebtPart.ORIGIN), categories))
    }

    @Test
    fun theSpreadsheetNamesEachAccount() {
        val entries = listOf(entry("Lunch", 80.0, 1, account = 5), entry("Fare", 14.0, 2, category = 2))
        val lines = DimeAnalytics.exportToCsv(entries, categories, "PHP", listOf(Account(id = 5, name = "GCash, main", balance = 0.0))).trim().lines()
        assertTrue(lines[0].endsWith(",Account"))
        assertTrue(lines[1].endsWith(",\"GCash, main\""))
        assertTrue(lines[2].endsWith(",\"\""))
        // Without accounts the file is as it was.
        assertFalse("Account" in DimeAnalytics.exportToCsv(entries, categories, "PHP"))
    }
}
