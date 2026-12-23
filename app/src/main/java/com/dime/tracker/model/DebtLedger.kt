package com.dime.tracker.model

import com.dime.tracker.data.Account
import com.dime.tracker.data.Transfer
import kotlin.math.abs

/** What a transaction is to the debt it's linked to ([Transaction.debtId]). */
enum class DebtPart {
    /** How the debt began: the loan entry, or the expense a managed account paid for. */
    ORIGIN,

    /** Money paid on the debt, or taken back from it. */
    PAYMENT,

    /** The other side of a payment, on the managed account the debt is owed to. Alone when the payment wasn't logged. */
    RETURN
}

/**
 * Debts, transactions and transfers that change together. Saved in one step, so a debt and its entries never disagree.
 * An item with id 0 is new; one linked to [NEW_DEBT] belongs to the new debt in [debts].
 */
data class LedgerChange(
    val debts: List<Debt> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val transfers: List<Transfer> = emptyList(),
    val deletedDebtIds: Set<Long> = emptySet(),
    val deletedTransactionIds: Set<Long> = emptySet(),
    val deletedTransferIds: Set<Long> = emptySet()
) {
    val isEmpty: Boolean
        get() = debts.isEmpty() && transactions.isEmpty() && transfers.isEmpty() &&
            deletedDebtIds.isEmpty() && deletedTransactionIds.isEmpty() && deletedTransferIds.isEmpty()

    companion object {
        const val NEW_DEBT = -1L
    }
}

/** Everything a debt operation looks at, as it stands before it. */
data class Ledger(
    val debts: List<Debt>,
    val transactions: List<Transaction>,
    val transfers: List<Transfer>,
    val categories: List<Category>,
    val accounts: List<Account>
) {
    fun debt(id: Long?): Debt? = debts.firstOrNull { it.id == id }
    fun entriesOf(debtId: Long): List<Transaction> = transactions.filter { it.debtId == debtId }
    fun transfersOf(debtId: Long): List<Transfer> = transfers.filter { it.debtId == debtId }

    fun systemKey(tx: Transaction): String? = categories.firstOrNull { it.id == tx.categoryId }?.systemKey
    fun isLoan(tx: Transaction): Boolean = systemKey(tx) == Category.SYSTEM_KEY_DEBT

    /** What an entry is called: its note, or its category. */
    fun label(tx: Transaction): String =
        tx.note.ifBlank { categories.firstOrNull { it.id == tx.categoryId }?.name.orEmpty() }

    fun loanCategoryId(type: TransactionType): Long? = categories.filter { it.type == type }
        .let { list -> (list.firstOrNull { it.systemKey == Category.SYSTEM_KEY_DEBT } ?: list.firstOrNull())?.id }
}

/** How debts and their entries move together. Nothing here is saved: each function returns what to save. */
object DebtLedger {
    private fun same(a: Double, b: Double) = abs(a - b) <= 0.005

    private fun repayType(debt: Debt) =
        if (debt.direction == DebtDirection.I_OWE) TransactionType.EXPENSE else TransactionType.INCOME

    /** What a payment entry adds to what's been paid: negative when it's money taken back. */
    private fun paidBy(payment: Transaction, debt: Debt): Double {
        // Seen from the managed account, a repayment comes in and one taken back goes out.
        val repays = if (payment.debtPart == DebtPart.RETURN) payment.type != repayType(debt) else payment.type == repayType(debt)
        return if (repays) payment.amount else -payment.amount
    }

    /** The entry that stands for a payment among [entries]: the payment, or what the managed account got back for it. */
    private fun paymentIn(entries: List<Transaction>): Transaction? =
        entries.firstOrNull { it.debtPart == DebtPart.PAYMENT } ?: entries.firstOrNull { it.debtPart == DebtPart.RETURN }

    /** [debt] with [paid] of it paid, settled when that's all of it. */
    fun withPaid(debt: Debt, paid: Double): Debt {
        val next = DimeAnalytics.roundToCents(paid.coerceIn(0.0, debt.totalAmount))
        val settled = debt.totalAmount - next <= 0.005
        return debt.copy(
            paidAmount = if (settled) debt.totalAmount else next,
            isSettled = settled,
            paidBeforeSettle = if (settled && debt.isSettled) debt.paidBeforeSettle else null
        )
    }

    /**
     * [payment] on [debt], with its other side when the debt is owed to a managed account that still exists. One on no
     * account isn't logged itself; the managed account still gets the money when [returned].
     */
    fun paymentEntries(ledger: Ledger, debt: Debt, payment: Transaction, pair: Long, returned: Boolean = true): List<Transaction> {
        if (payment.accountId == null && ledger.accounts.any { it.id == debt.managedAccountId }) {
            return if (returned) listOfNotNull(counterpart(ledger, debt, payment, pair, unlogged = true)?.copy(debtPair = null)) else emptyList()
        }
        val linked = payment.copy(debtId = debt.id, debtPart = DebtPart.PAYMENT, debtPair = null)
        val back = counterpart(ledger, debt, linked, pair) ?: return listOf(linked)
        return listOf(linked.copy(debtPair = pair), back)
    }

    /**
     * What saves a new [debt] to a managed account: the money moves to [intoId], or, with no account to log it to, just
     * leaves the managed one when [deduct].
     */
    fun borrow(ledger: Ledger, debt: Debt, intoId: Long?, deduct: Boolean): LedgerChange =
        moneyOut(ledger, debt, LedgerChange.NEW_DEBT, intoId, deduct).copy(debts = listOf(debt))

    /** Records how an existing [debt]'s money left its managed account anew. One that began with an expense stays as it is. */
    fun setBorrowed(ledger: Ledger, debt: Debt, intoId: Long?, deduct: Boolean): LedgerChange {
        val entry = ledger.entriesOf(debt.id).firstOrNull { it.debtPart == DebtPart.ORIGIN }
        if (entry != null && !ledger.isLoan(entry)) return LedgerChange()
        val moves = ledger.transfersOf(debt.id)
        val next = moneyOut(ledger, debt, debt.id, intoId, deduct)
        val nextEntry = next.transactions.map { if (entry != null) it.copy(id = entry.id, createdAtMillis = entry.createdAtMillis) else it }
        val nextMoves = next.transfers.map { t -> moves.firstOrNull()?.let { t.copy(id = it.id, createdAtMillis = it.createdAtMillis) } ?: t }
        return LedgerChange(
            transactions = nextEntry,
            transfers = nextMoves,
            deletedTransactionIds = if (nextEntry.isEmpty()) listOfNotNull(entry?.id).toSet() else emptySet(),
            deletedTransferIds = moves.mapTo(HashSet()) { it.id } - nextMoves.map { it.id }.toSet()
        )
    }

    private fun moneyOut(ledger: Ledger, debt: Debt, debtId: Long, intoId: Long?, deduct: Boolean): LedgerChange {
        val from = ledger.accounts.firstOrNull { it.id == debt.managedAccountId } ?: return LedgerChange()
        val amount = DimeAnalytics.roundToCents(debt.totalAmount)
        if (amount <= 0.0) return LedgerChange()
        if (intoId != null && intoId != from.id) return LedgerChange(
            transfers = listOf(Transfer(fromAccountId = from.id, toAccountId = intoId, amount = amount, dateEpochDay = debt.createdEpochDay, debtId = debtId))
        )
        val category = ledger.loanCategoryId(TransactionType.EXPENSE)
        if (!deduct || category == null) return LedgerChange()
        return LedgerChange(
            transactions = listOf(
                Transaction(
                    amount = amount, note = "Borrowed from ${debt.personName}" + if (debt.note.isNotBlank()) " (${debt.note})" else "",
                    categoryId = category, type = TransactionType.EXPENSE, dateEpochDay = debt.createdEpochDay,
                    accountId = from.id, debtId = debtId, debtPart = DebtPart.ORIGIN
                )
            )
        )
    }

    private fun counterpart(ledger: Ledger, debt: Debt, payment: Transaction, pair: Long, unlogged: Boolean = false): Transaction? {
        if (ledger.accounts.none { it.id == debt.managedAccountId }) return null
        val opposite = if (payment.type == TransactionType.EXPENSE) TransactionType.INCOME else TransactionType.EXPENSE
        val category = ledger.loanCategoryId(opposite) ?: return null
        return DimeAnalytics.managedCounterpart(payment, debt, category, unlogged)
            ?.copy(debtId = debt.id, debtPart = DebtPart.RETURN, debtPair = pair)
    }

    /** A payment's entries: the payment and its other side. */
    private fun paired(ledger: Ledger, tx: Transaction): List<Transaction> =
        if (tx.debtPair == null) listOf(tx)
        else ledger.transactions.filter { it.debtId == tx.debtId && it.debtPair == tx.debtPair }.ifEmpty { listOf(tx) }

    /**
     * Deleting an entry. A payment goes with its other side, and what it paid is owed again. The entry a debt began
     * with goes with the debt and everything recorded for it.
     */
    fun deleteEntry(ledger: Ledger, tx: Transaction): LedgerChange {
        val debt = ledger.debt(tx.debtId) ?: return LedgerChange(deletedTransactionIds = setOf(tx.id))
        if (tx.debtPart == DebtPart.ORIGIN) return removeWithEntries(ledger, debt)
        val entries = paired(ledger, tx)
        val payment = paymentIn(entries)
        return LedgerChange(
            debts = if (payment != null) listOf(withPaid(debt, debt.paidAmount - paidBy(payment, debt))) else emptyList(),
            deletedTransactionIds = entries.mapTo(HashSet()) { it.id }
        )
    }

    /** Undoing a transfer: one made by borrowing takes its debt with it. */
    fun deleteTransfer(ledger: Ledger, transfer: Transfer): LedgerChange {
        val debt = ledger.debt(transfer.debtId) ?: return LedgerChange(deletedTransferIds = setOf(transfer.id))
        return removeWithEntries(ledger, debt)
    }

    private fun removeWithEntries(ledger: Ledger, debt: Debt) = LedgerChange(
        deletedDebtIds = setOf(debt.id),
        deletedTransactionIds = ledger.entriesOf(debt.id).mapTo(HashSet()) { it.id },
        deletedTransferIds = ledger.transfersOf(debt.id).mapTo(HashSet()) { it.id }
    )

    /**
     * Deleting a debt. With [undoEntries] its loan entry or transfer and its payments go too; an expense it was
     * recorded from did happen, so it stays. Entries that stay are no longer linked.
     */
    fun deleteDebt(ledger: Ledger, debt: Debt, undoEntries: Boolean): LedgerChange {
        val (gone, kept) = ledger.entriesOf(debt.id).partition {
            undoEntries && (it.debtPart != DebtPart.ORIGIN || ledger.isLoan(it))
        }
        val moves = ledger.transfersOf(debt.id)
        return LedgerChange(
            // An expense a managed account paid for keeps its part, so it goes on counting as the user's spending.
            transactions = kept.map {
                it.copy(debtId = null, debtPart = it.debtPart.takeIf { part -> part == DebtPart.ORIGIN && !ledger.isLoan(it) }, debtPair = null)
            },
            transfers = if (undoEntries) emptyList() else moves.map { it.copy(debtId = null) },
            deletedDebtIds = setOf(debt.id),
            deletedTransactionIds = gone.mapTo(HashSet()) { it.id },
            deletedTransferIds = if (undoEntries) moves.mapTo(HashSet()) { it.id } else emptySet()
        )
    }

    /** Reopening a settled debt: the payment that settled it goes, with its other side. Earlier payments stay. */
    fun reopen(ledger: Ledger, debt: Debt): LedgerChange {
        val settling = debt.paidBeforeSettle?.let { DimeAnalytics.roundToCents(debt.paidAmount - it) }
        val payment = ledger.entriesOf(debt.id)
            .filter { it.debtPart != DebtPart.ORIGIN && paymentIn(paired(ledger, it)) == it && paidBy(it, debt) > 0.0 }
            .filter { if (settling != null) same(it.amount, settling) else it.amount <= debt.paidAmount + 0.005 }
            .maxWithOrNull(compareBy({ it.dateEpochDay }, { it.createdAtMillis }, { it.id }))
        return LedgerChange(
            debts = listOf(
                debt.copy(
                    paidAmount = DimeAnalytics.reopenedPaidAmount(debt, payment?.amount),
                    isSettled = false,
                    paidBeforeSettle = null
                )
            ),
            deletedTransactionIds = payment?.let { p -> paired(ledger, p).mapTo(HashSet()) { it.id } }.orEmpty()
        )
    }

    /**
     * Saving a changed entry: [edited] replaces the one with its id, and what is linked to it follows. A payment's
     * other side takes its amount and day, and the debt what it paid. The entry a debt began with passes on its
     * amount, day, note and account. [pair] links a payment to an other side it gains.
     */
    fun editEntry(ledger: Ledger, edited: Transaction, pair: Long): LedgerChange {
        val old = ledger.transactions.firstOrNull { it.id == edited.id } ?: return LedgerChange(transactions = listOf(edited))
        val tx = edited.copy(debtId = old.debtId, debtPart = old.debtPart, debtPair = old.debtPair)
        val debt = ledger.debt(old.debtId) ?: return LedgerChange(transactions = listOf(tx))
        if (old.debtPart == DebtPart.ORIGIN) {
            val total = DimeAnalytics.roundToCents(debt.totalAmount + tx.amount - old.amount).coerceAtLeast(maxOf(debt.paidAmount, 0.01))
            var next = debt.copy(
                totalAmount = total,
                createdEpochDay = tx.dateEpochDay,
                note = if (!ledger.isLoan(old) && debt.note == ledger.label(old)) ledger.label(tx) else debt.note
            )
            if (!same(total, debt.totalAmount)) next = withPaid(next, debt.paidAmount)
            // An expense is owed back to the account that paid for it, if that one is managed.
            if (tx.accountId != old.accountId && !ledger.isLoan(old)) next = owedTo(ledger, next, old.accountId, tx.accountId)
            return LedgerChange(debts = if (next != debt) listOf(next) else emptyList(), transactions = listOf(tx))
        }
        val others = paired(ledger, old).filter { it.id != old.id }
        if (old.debtPart == DebtPart.RETURN) {
            val payment = others.firstOrNull { it.debtPart == DebtPart.PAYMENT }
                ?: return LedgerChange(debts = repaid(debt, old, tx), transactions = listOf(tx))
            val moved = payment.copy(amount = tx.amount, dateEpochDay = tx.dateEpochDay)
            return LedgerChange(debts = repaid(debt, payment, moved), transactions = listOf(tx, moved))
        }
        val back = others.firstOrNull { it.debtPart == DebtPart.RETURN }
        val wanted = counterpart(ledger, debt, tx, old.debtPair ?: pair)
        return LedgerChange(
            debts = repaid(debt, old, tx),
            transactions = listOfNotNull(
                tx.copy(debtPair = if (wanted != null) old.debtPair ?: pair else null),
                wanted?.let { back?.copy(amount = tx.amount, dateEpochDay = tx.dateEpochDay) ?: it }
            ),
            deletedTransactionIds = if (wanted == null && back != null) setOf(back.id) else emptySet()
        )
    }

    private fun repaid(debt: Debt, before: Transaction, after: Transaction): List<Debt> {
        val change = paidBy(after, debt) - paidBy(before, debt)
        return if (abs(change) <= 0.005) emptyList() else listOf(withPaid(debt, debt.paidAmount + change))
    }

    private fun owedTo(ledger: Ledger, debt: Debt, fromId: Long?, toId: Long?): Debt {
        val from = ledger.accounts.firstOrNull { it.id == fromId }
        val to = ledger.accounts.firstOrNull { it.id == toId && it.isHeld }
        return debt.copy(
            managedAccountId = to?.id,
            personName = if (to != null && debt.personName == from?.name) to.name else debt.personName
        )
    }

    /** What puts [change] back as it was in [ledger], for Undo after a delete. */
    fun undo(ledger: Ledger, change: LedgerChange): LedgerChange {
        val debtIds = change.deletedDebtIds + change.debts.map { it.id }
        val txIds = change.deletedTransactionIds + change.transactions.map { it.id }
        val transferIds = change.deletedTransferIds + change.transfers.map { it.id }
        return LedgerChange(
            debts = ledger.debts.filter { it.id in debtIds },
            transactions = ledger.transactions.filter { it.id in txIds },
            transfers = ledger.transfers.filter { it.id in transferIds }
        )
    }

    /**
     * Links debts recorded before entries were linked, by what they have in common: names in the notes, amounts and
     * days. Oldest debt first, and an entry belongs to one debt only. Debts that already have links are left alone.
     */
    fun linkExisting(ledger: Ledger): LedgerChange {
        val linkedDebts = (ledger.transactions.mapNotNull { it.debtId } + ledger.transfers.mapNotNull { it.debtId }).toSet()
        val free = ledger.transactions.filter { it.debtId == null }.sortedWith(compareBy({ it.dateEpochDay }, { it.createdAtMillis }, { it.id })).toMutableList()
        val freeMoves = ledger.transfers.filter { it.debtId == null }.sortedBy { it.id }.toMutableList()
        val outTx = mutableListOf<Transaction>()
        val outMoves = mutableListOf<Transfer>()
        fun take(tx: Transaction, debt: Debt, part: DebtPart, pair: Long? = null) {
            free.remove(tx)
            outTx += tx.copy(debtId = debt.id, debtPart = part, debtPair = pair)
        }
        for (debt in ledger.debts.sortedBy { it.id }) {
            if (debt.id in linkedDebts) continue
            val day = free.filter { it.dateEpochDay == debt.createdEpochDay && it.templateId == null }
            val owedToMe = debt.direction == DebtDirection.OWED_TO_ME
            val loanNote = (if (owedToMe) "Lent to " else "Borrowed from ") + debt.personName +
                if (debt.note.isNotBlank()) " (${debt.note})" else ""
            val spent = day.filter {
                !owedToMe && debt.managedAccountId != null && it.accountId == debt.managedAccountId &&
                    it.type == TransactionType.EXPENSE && ledger.systemKey(it) == null && same(it.amount, debt.totalAmount)
            }
            val origin = day.firstOrNull { ledger.isLoan(it) && it.note == loanNote }
                ?: spent.firstOrNull { ledger.label(it) == debt.note }
            if (origin != null) take(origin, debt, DebtPart.ORIGIN)
            else freeMoves.firstOrNull {
                debt.managedAccountId != null && it.fromAccountId == debt.managedAccountId &&
                    it.dateEpochDay == debt.createdEpochDay && same(it.amount, debt.totalAmount)
            }?.let { freeMoves.remove(it); outMoves += it.copy(debtId = debt.id) }

            val payNote = (if (owedToMe) "Paid back by " else "Debt payment to ") + debt.personName
            var left = debt.paidAmount
            free.filter {
                ledger.isLoan(it) && it.note == payNote && it.type == repayType(debt) && it.dateEpochDay >= debt.createdEpochDay
            }.forEach { payment ->
                if (left <= 0.005 || payment.amount > left + 0.005) return@forEach
                left -= payment.amount
                val back = free.firstOrNull {
                    debt.managedAccountId != null && it.accountId == debt.managedAccountId && it.id > payment.id &&
                        it.type == TransactionType.INCOME && it.dateEpochDay == payment.dateEpochDay &&
                        it.note == DimeAnalytics.managedRepaymentNote(debt) && same(it.amount, payment.amount)
                }
                val pair = payment.id.takeIf { back != null }
                take(payment, debt, DebtPart.PAYMENT, pair)
                if (back != null) take(back, debt, DebtPart.RETURN, pair)
            }
        }
        return LedgerChange(transactions = outTx, transfers = outMoves)
    }
}
