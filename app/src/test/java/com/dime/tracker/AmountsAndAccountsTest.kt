package com.dime.tracker

import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.Transaction
import com.dime.tracker.model.TransactionType
import com.dime.tracker.model.TransactionType.EXPENSE
import com.dime.tracker.model.TransactionType.INCOME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Amount fields, cent rounding and account balances: what the editors and "Move money" rely on. */
class AmountsAndAccountsTest {
    private val today = LocalDate.of(2026, 12, 14)

    private fun tx(amount: Double, type: TransactionType, account: Long?, date: LocalDate = today) =
        Transaction(amount = amount, note = "", categoryId = 1, type = type, dateEpochDay = date.toEpochDay(), accountId = account)

    @Test
    fun amountsShowInFieldsWithoutNoiseOrExponents() {
        assertEquals("99.9", DimeAnalytics.amountInputText(99.89999999999999))
        assertEquals("10000000", DimeAnalytics.amountInputText(1.0E7))
        assertEquals("1250", DimeAnalytics.amountInputText(1250.0))
        assertEquals("0.5", DimeAnalytics.amountInputText(0.5))
        assertEquals("12.35", DimeAnalytics.amountInputText(12.345))
        assertEquals("-250.75", DimeAnalytics.amountInputText(-250.75))
        assertEquals("0", DimeAnalytics.amountInputText(0.0))
        assertEquals("", DimeAnalytics.amountInputText(Double.NaN))
        // What an editor starts with can be edited: the old toString() text could not.
        assertTrue(DimeAnalytics.isAmountInput(DimeAnalytics.amountInputText(99.89999999999999)))
        assertTrue(DimeAnalytics.isAmountInput(DimeAnalytics.amountInputText(1.0E7)))
        assertFalse(DimeAnalytics.isAmountInput(99.89999999999999.toString()))
        assertFalse(DimeAnalytics.isAmountInput(1.0E7.toString()))
    }

    @Test
    fun amountFieldsTakeOneDecimalMarkAndTwoDecimals() {
        assertTrue(DimeAnalytics.isAmountInput(""))
        assertTrue(DimeAnalytics.isAmountInput("1250"))
        assertTrue(DimeAnalytics.isAmountInput("12.5"))
        assertTrue(DimeAnalytics.isAmountInput("12,50"))
        assertFalse(DimeAnalytics.isAmountInput("12.345"))
        // A thousands comma can't be typed, so "1,000" is never read as 1.00.
        assertFalse(DimeAnalytics.isAmountInput("1,000"))
        assertFalse(DimeAnalytics.isAmountInput("1.2.3"))
        assertFalse(DimeAnalytics.isAmountInput("-5"))
        assertTrue(DimeAnalytics.isAmountInput("-5", allowNegative = true))
        assertEquals(12.5, DimeAnalytics.parseAmountInput("12,5")!!, 0.0)
        assertEquals(12.5, DimeAnalytics.parseAmountInput("12.5")!!, 0.0)
        assertNull(DimeAnalytics.parseAmountInput(""))
        assertNull(DimeAnalytics.parseAmountInput("."))
    }

    @Test
    fun centsRoundingRemovesBinaryNoise() {
        assertEquals(0.3, DimeAnalytics.roundToCents(0.1 + 0.2), 0.0)
        assertEquals(99.9, DimeAnalytics.roundToCents(99.89999999999999), 0.0)
        assertEquals(1250.0, DimeAnalytics.roundToCents(1250.0), 0.0)
        // Halves go the same way as in the fields.
        assertEquals(12.35, DimeAnalytics.roundToCents(12.345), 0.0)
        assertEquals(-12.35, DimeAnalytics.roundToCents(-12.345), 0.0)
    }

    @Test
    fun accountBalancesMoveWithTheirOwnEntriesOnly() {
        val flows = DimeAnalytics.accountNetFlows(
            listOf(
                tx(250.5, EXPENSE, 1),
                tx(1000.0, INCOME, 1),
                tx(80.0, EXPENSE, 2),
                tx(500.0, EXPENSE, null), // no account: moves no balance
                tx(300.0, EXPENSE, 1, today.plusDays(1)) // scheduled: counts once its day comes
            ),
            today
        )
        assertEquals(749.5, flows.getValue(1L), 1e-9)
        assertEquals(-80.0, flows.getValue(2L), 1e-9)
        assertEquals(2, flows.size)

        val tomorrow = DimeAnalytics.accountNetFlows(listOf(tx(300.0, EXPENSE, 1, today.plusDays(1))), today.plusDays(1))
        assertEquals(-300.0, tomorrow.getValue(1L), 1e-9)
    }

    @Test
    fun editingABalanceStoresTheStartThatLeadsToIt() {
        // Started with 1000 and spent 0.10 and 0.20 from it, so it shows 999.70. The user corrects it to 1500.
        val flow = DimeAnalytics.accountNetFlows(listOf(tx(0.1, EXPENSE, 7), tx(0.2, EXPENSE, 7)), today).getValue(7L)
        val start = DimeAnalytics.startingBalance(1500.0, flow)
        assertEquals(1500.3, start, 0.0)
        assertEquals(1500.0, start + flow, 1e-9)
    }

    @Test
    fun movingMoneyKeepsTheTotal() {
        // What "Move money" saves: from minus the amount, to plus the amount, each stored as a starting balance.
        val flows = DimeAnalytics.accountNetFlows(listOf(tx(120.25, EXPENSE, 1), tx(40.0, INCOME, 2)), today)
        val shownA = 1000.0 + flows.getValue(1L)
        val shownB = 200.0 + flows.getValue(2L)
        val amount = 79.75
        val afterA = DimeAnalytics.startingBalance(shownA - amount, flows.getValue(1L)) + flows.getValue(1L)
        val afterB = DimeAnalytics.startingBalance(shownB + amount, flows.getValue(2L)) + flows.getValue(2L)
        assertEquals(800.0, afterA, 1e-9)
        assertEquals(319.75, afterB, 1e-9)
        assertEquals(shownA + shownB, afterA + afterB, 1e-9)
    }
}
