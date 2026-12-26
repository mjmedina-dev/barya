package com.dime.tracker.model

import com.dime.tracker.data.Account
import com.dime.tracker.data.Transfer
import java.time.LocalDate
import kotlin.math.abs

/** What a transaction is to the debt it's linked to ([Transaction.debtId]). */
enum class DebtPart {
    /** What the debt is made of: the loan entry, or the expenses a managed account paid for, as more can be added to it. */
    ORIGIN,

    /** Money paid on the debt, or taken back from it. */
    PAYMENT,

    /** The other side of a payment, on the managed account the debt is owed to. Alone when the payment wasn't logged. */
    RETURN
}

/**
 * Debts, transactions and transfers that change together. Saved in one step, so a debt and its entries never disagree.
 * An item with id 0 is new; one linked to [NEW_DEBT] belongs to the new debt in [debts]. Several new debts at once have
 * ids below zero instead, each its own, and what is linked to that id belongs to it.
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

    /** This change and then [next], as one. */
    operator fun plus(next: LedgerChange): LedgerChange {
        fun <T> kept(items: List<T>, later: List<T>, gone: Set<Long>, id: (T) -> Long): List<T> {
            val replaced = later.mapTo(HashSet(gone)) { id(it) }
            return items.filter { id(it) == 0L || id(it) !in replaced } + later
        }
        return LedgerChange(
            debts = kept(debts, next.debts, next.deletedDebtIds) { it.id },
            transactions = kept(transactions, next.transactions, next.deletedTransactionIds) { it.id },
            transfers = kept(transfers, next.transfers, next.deletedTransferIds) { it.id },
            deletedDebtIds = deletedDebtIds + next.deletedDebtIds - next.debts.map { it.id }.toSet(),
            deletedTransactionIds = deletedTransactionIds + next.deletedTransactionIds - next.transactions.map { it.id }.toSet(),
            deletedTransferIds = deletedTransferIds + next.deletedTransferIds - next.transfers.map { it.id }.toSet()
        )
    }

    /** The same with its one new debt under [id], below zero, so it can be put together with others. */
    internal fun numbered(id: Long): LedgerChange = copy(
        debts = debts.map { if (it.id == 0L) it.copy(id = id) else it },
        transactions = transactions.map { if (it.debtId == NEW_DEBT) it.copy(debtId = id) else it },
        transfers = transfers.map { if (it.debtId == NEW_DEBT) it.copy(debtId = id) else it }
    )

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

    /** Everything the debt is made of that was logged: a loan entry or transfer, and the expenses. */
    fun originsOf(debtId: Long): List<Transaction> = entriesOf(debtId).filter { it.debtPart == DebtPart.ORIGIN }
    fun startsOf(debtId: Long): Int = originsOf(debtId).size + transfersOf(debtId).size

    /** The entry the debt began with. Null when that was a transfer, or wasn't logged. */
    fun originOf(debtId: Long): Transaction? {
        val origins = originsOf(debtId)
        return origins.firstOrNull(::isLoan)
            ?: if (transfersOf(debtId).isNotEmpty()) null else origins.minWithOrNull(compareBy({ it.dateEpochDay }, { it.createdAtMillis }, { it.id }))
    }

    fun systemKey(tx: Transaction): String? = categories.firstOrNull { it.id == tx.categoryId }?.systemKey
    fun isLoan(tx: Transaction): Boolean = systemKey(tx) == Category.SYSTEM_KEY_DEBT

    /** Everything as it is once [change] is saved. Its new debts have to be [numbered][LedgerChange.numbered]. */
    internal fun after(change: LedgerChange): Ledger {
        fun <T> merged(items: List<T>, saved: List<T>, gone: Set<Long>, id: (T) -> Long): List<T> {
            val replaced = saved.mapTo(HashSet(gone)) { id(it) } - 0L
            return items.filter { id(it) !in replaced } + saved
        }
        return copy(
            debts = merged(debts, change.debts, change.deletedDebtIds) { it.id },
            transactions = merged(transactions, change.transactions, change.deletedTransactionIds) { it.id },
            transfers = merged(transfers, change.transfers, change.deletedTransferIds) { it.id }
        )
    }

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

    /** [debt] owing [total] in all, never less than what's been paid. */
    private fun withTotal(debt: Debt, total: Double): Debt =
        withPaid(debt.copy(totalAmount = DimeAnalytics.roundToCents(total).coerceAtLeast(maxOf(debt.paidAmount, 0.01))), debt.paidAmount)

    /** The unsettled debts to the managed account [accountId], which more can be added to. Newest first. */
    fun openDebtsTo(debts: List<Debt>, accountId: Long): List<Debt> = debts
        .filter { it.direction == DebtDirection.I_OWE && it.managedAccountId == accountId && !it.isSettled }
        .sortedWith(compareByDescending<Debt> { it.createdEpochDay }.thenByDescending { it.id })

    private fun debtFor(ledger: Ledger, expense: Transaction, held: Account) = Debt(
        personName = held.name, note = ledger.label(expense), emoji = held.type.emoji,
        totalAmount = DimeAnalytics.roundToCents(expense.amount), direction = DebtDirection.I_OWE,
        createdEpochDay = expense.dateEpochDay, managedAccountId = held.id
    )

    /**
     * What saves a new [expense] that the managed account [held] paid for: owed back to it as a new debt, or added to
     * the one with id [ontoId] while that is still open.
     */
    fun spend(ledger: Ledger, expense: Transaction, held: Account, ontoId: Long? = null): LedgerChange {
        val onto = openDebtsTo(ledger.debts, held.id).firstOrNull { it.id == ontoId }
        return LedgerChange(
            debts = listOf(if (onto != null) withTotal(onto, onto.totalAmount + expense.amount) else debtFor(ledger, expense, held)),
            transactions = listOf(expense.copy(debtId = onto?.id ?: LedgerChange.NEW_DEBT, debtPart = DebtPart.ORIGIN, debtPair = null))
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

    /**
     * Records how an existing [debt]'s money left its managed account anew. One that began with an expense stays as it
     * is, and expenses added to it since aren't part of what was borrowed.
     */
    fun setBorrowed(ledger: Ledger, debt: Debt, intoId: Long?, deduct: Boolean): LedgerChange {
        val entry = ledger.originOf(debt.id)
        if (entry != null && !ledger.isLoan(entry)) return LedgerChange()
        val moves = ledger.transfersOf(debt.id)
        val added = ledger.originsOf(debt.id).filterNot(ledger::isLoan).sumOf { it.amount }
        val next = moneyOut(ledger, debt.copy(totalAmount = debt.totalAmount - added), debt.id, intoId, deduct)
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
     * Deleting an entry. A payment goes with its other side, and what it paid is owed again. One of several things a
     * debt is made of is no longer owed; the only one goes with the debt and everything recorded for it.
     */
    fun deleteEntry(ledger: Ledger, tx: Transaction): LedgerChange {
        val debt = ledger.debt(tx.debtId) ?: return LedgerChange(deletedTransactionIds = setOf(tx.id))
        if (tx.debtPart == DebtPart.ORIGIN) {
            // More may be owed than was logged: an expense added to a debt recorded without an entry is only a part of it.
            val part = ledger.startsOf(debt.id) > 1 || (!ledger.isLoan(tx) && debt.totalAmount - tx.amount > 0.005)
            return if (part) LedgerChange(debts = listOf(withTotal(debt, debt.totalAmount - tx.amount)), deletedTransactionIds = setOf(tx.id))
            else removeWithEntries(ledger, debt)
        }
        val entries = paired(ledger, tx)
        val payment = paymentIn(entries)
        return LedgerChange(
            debts = if (payment != null) listOf(withPaid(debt, debt.paidAmount - paidBy(payment, debt))) else emptyList(),
            deletedTransactionIds = entries.mapTo(HashSet()) { it.id }
        )
    }

    /** Undoing a transfer: one made by borrowing takes its debt with it, except for expenses added to that since. */
    fun deleteTransfer(ledger: Ledger, transfer: Transfer): LedgerChange {
        val debt = ledger.debt(transfer.debtId) ?: return LedgerChange(deletedTransferIds = setOf(transfer.id))
        if (ledger.startsOf(debt.id) > 1) return LedgerChange(debts = listOf(withTotal(debt, debt.totalAmount - transfer.amount)), deletedTransferIds = setOf(transfer.id))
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
     * amount, day, note and account; one of several, only its amount, and moved to another account it leaves the debt. [pair] links a payment to an other side it gains.
     */
    fun editEntry(ledger: Ledger, edited: Transaction, pair: Long): LedgerChange {
        val old = ledger.transactions.firstOrNull { it.id == edited.id } ?: return LedgerChange(transactions = listOf(edited))
        val tx = edited.copy(debtId = old.debtId, debtPart = old.debtPart, debtPair = old.debtPair)
        val debt = ledger.debt(old.debtId) ?: return LedgerChange(transactions = listOf(tx))
        if (old.debtPart == DebtPart.ORIGIN) {
            val alone = ledger.startsOf(debt.id) <= 1 && (ledger.isLoan(old) || debt.totalAmount - old.amount <= 0.005)
            if (!alone && tx.accountId != old.accountId && !ledger.isLoan(old)) {
                // The rest is still owed to the account that paid for it; this is owed to the new one, if that's managed.
                val rest = withTotal(debt, debt.totalAmount - old.amount)
                val held = ledger.accounts.firstOrNull { it.id == tx.accountId && it.isHeld }
                    ?: return LedgerChange(debts = listOf(rest), transactions = listOf(tx.copy(debtId = null, debtPart = null)))
                return LedgerChange(debts = listOf(rest, debtFor(ledger, tx, held)), transactions = listOf(tx.copy(debtId = LedgerChange.NEW_DEBT)))
            }
            val total = DimeAnalytics.roundToCents(debt.totalAmount + tx.amount - old.amount).coerceAtLeast(maxOf(debt.paidAmount, 0.01))
            var next = debt.copy(
                totalAmount = total,
                createdEpochDay = if (alone) tx.dateEpochDay else debt.createdEpochDay,
                note = if (alone && !ledger.isLoan(old) && debt.note == ledger.label(old)) ledger.label(tx) else debt.note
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

    /** Saves [edits] one after the other, each with what is linked to it. */
    fun editEntries(ledger: Ledger, edits: List<Transaction>, newPair: () -> Long): LedgerChange {
        var now = ledger
        var change = LedgerChange()
        edits.forEachIndexed { i, tx ->
            val step = editEntry(now, tx, newPair()).numbered(LedgerChange.NEW_DEBT - 1 - i)
            now = now.after(step)
            change += step
        }
        return change
    }

    // ------------------------------------------------------------ repeating debts

    /**
     * [debt] coming back every [cycle], [howMany] times with this one (null: no end), or not at all. Set on a debt from
     * some time ago, it goes on from [today]: the days gone by aren't filled in.
     */
    fun withRepeat(debt: Debt, cycle: RepeatCycle, howMany: Int?, today: LocalDate): Debt {
        val rule = debt.repeat
        if (cycle == RepeatCycle.NONE || (howMany != null && howMany <= 1)) {
            // The first of a series that never went on is a debt like any other.
            return if (rule == null) debt else debt.copy(repeat = null, inSeries = debt.inSeries && debt.createdEpochDay != rule.fromEpochDay)
        }
        val left = howMany?.minus(1)
        if (rule?.cycle == cycle) return debt.copy(repeat = rule.copy(left = left))
        val from = LocalDate.ofEpochDay(debt.createdEpochDay)
        val next = DimeAnalytics.firstOccurrenceIndexAfter(from, cycle, today) ?: 1L
        return debt.copy(
            repeat = DebtRepeat(cycle, DimeAnalytics.roundToCents(debt.totalAmount), debt.createdEpochDay, debt.dueEpochDay, (next - 1).toInt(), left),
            inSeries = true
        )
    }

    /** How many are still to come, this one included; null: no end. */
    fun howMany(debt: Debt): Int? = debt.repeat?.left?.plus(1)

    private fun DebtRepeat.day(fromEpochDay: Long, n: Int): LocalDate? = DimeAnalytics.nthOccurrence(LocalDate.ofEpochDay(fromEpochDay), cycle, n.toLong())

    /** The day the next debt of its series is added. */
    fun nextRepeat(debt: Debt): LocalDate? = debt.repeat?.let { it.day(it.fromEpochDay, it.count + 1) }

    /** The day the last debt of its series is added, when it ends. */
    fun lastRepeat(debt: Debt): LocalDate? = debt.repeat?.let { rule -> rule.left?.let { rule.day(rule.fromEpochDay, rule.count + it) } }

    /** The days debts of its series are still to be added, later than [after] and no later than [until]. */
    fun repeatDays(debt: Debt, after: Long, until: Long): List<Long> {
        val rule = debt.repeat ?: return emptyList()
        return generateSequence(rule.count + 1) { it + 1 }
            .take(minOf(rule.left ?: MAX_REPEATS, MAX_REPEATS))
            .map { rule.day(rule.fromEpochDay, it)?.toEpochDay() ?: Long.MAX_VALUE }
            .takeWhile { it <= until }.filter { it > after }.toList()
    }

    /** [edited] as saved over [old]: with [SeriesScope.LATER], the debts after it take its new amount and due date too. */
    fun withLater(old: Debt, edited: Debt, scope: SeriesScope): Debt {
        val rule = edited.repeat ?: return edited
        // A rhythm just picked already starts from what the debt is now.
        if (scope == SeriesScope.THIS || old.repeat?.cycle != rule.cycle) return edited
        var next = rule
        if (!same(edited.totalAmount, old.totalAmount)) next = next.copy(amount = DimeAnalytics.roundToCents(edited.totalAmount))
        if (edited.dueEpochDay != old.dueEpochDay) next = dueFrom(edited, next)
        return edited.copy(repeat = next)
    }

    /** Whether to ask if later debts change too. */
    fun asksScope(old: Debt, edited: Debt): Boolean = withLater(old, edited, SeriesScope.LATER) != edited

    private fun dueFrom(debt: Debt, rule: DebtRepeat): DebtRepeat {
        val due = debt.dueEpochDay ?: return rule.copy(dueFromEpochDay = null)
        // How many steps from the rule's first day this debt is; the due date it goes with is that many back.
        val own = if (debt.createdEpochDay == rule.fromEpochDay) 0 else rule.count
        val first = rule.day(due, -own)?.toEpochDay() ?: due
        return if (rule.day(first, own)?.toEpochDay() == due) rule.copy(dueFromEpochDay = first)
        // No such day that far back (the 31st): count from this debt on instead.
        else rule.copy(fromEpochDay = debt.createdEpochDay, dueFromEpochDay = due, count = 0)
    }

    /** The debt after [debt] in its series, new and with nothing paid. */
    private fun nextOf(debt: Debt): Debt? {
        val rule = debt.repeat ?: return null
        val n = rule.count + 1
        val left = rule.left?.minus(1)
        return debt.copy(
            id = 0L, totalAmount = rule.amount, paidAmount = 0.0, isSettled = false, paidBeforeSettle = null,
            createdEpochDay = rule.day(rule.fromEpochDay, n)?.toEpochDay() ?: return null,
            dueEpochDay = rule.dueFromEpochDay?.let { rule.day(it, n)?.toEpochDay() },
            repeat = rule.copy(count = n, left = left).takeIf { left == null || left > 0 },
            inSeries = true
        )
    }

    /** What the money of [debt] was recorded with, again for [next]: its loan entry, or the transfer it was borrowed with. */
    private fun recordedAgain(ledger: Ledger, debt: Debt, next: Debt): LedgerChange {
        fun exists(accountId: Long?) = ledger.accounts.any { it.id == accountId }
        val now = System.currentTimeMillis()
        ledger.transfersOf(debt.id).firstOrNull()?.let { move ->
            if (!exists(move.fromAccountId) || !exists(move.toAccountId)) return LedgerChange()
            return LedgerChange(transfers = listOf(move.copy(id = 0L, amount = next.totalAmount, dateEpochDay = next.createdEpochDay, createdAtMillis = now, debtId = LedgerChange.NEW_DEBT)))
        }
        val entry = ledger.originsOf(debt.id).firstOrNull(ledger::isLoan) ?: return LedgerChange()
        return LedgerChange(
            transactions = listOf(
                Transaction(
                    amount = next.totalAmount, note = entry.note, categoryId = entry.categoryId, type = entry.type, dateEpochDay = next.createdEpochDay,
                    createdAtMillis = now, accountId = entry.accountId.takeIf(::exists), debtId = LedgerChange.NEW_DEBT, debtPart = DebtPart.ORIGIN
                )
            )
        )
    }

    /** A [charge] a repeating entry logs by itself: one a managed account pays for is owed back to it, as [root] was. */
    private fun charged(ledger: Ledger, root: Transaction, charge: Transaction): LedgerChange {
        if (root.debtPart != DebtPart.ORIGIN || root.type != TransactionType.EXPENSE || ledger.systemKey(root) != null) return LedgerChange(transactions = listOf(charge))
        val held = ledger.accounts.firstOrNull { it.id == root.accountId && it.isHeld } ?: return LedgerChange(transactions = listOf(charge))
        // Its debt was deleted: still the user's spending, no longer owed.
        if (root.debtId == null) return LedgerChange(transactions = listOf(charge.copy(debtPart = DebtPart.ORIGIN)))
        val series = ledger.transactions.filter { it.id == root.id || it.templateId == root.id }.mapNotNullTo(HashSet()) { it.debtId }
        return spend(ledger, charge, held, openDebtsTo(ledger.debts, held.id).firstOrNull { it.id in series }?.id)
    }

    /**
     * What the app adds by itself up to [today]: the charges of repeating entries, and the debts that come back, each with
     * what records its money. Every new debt has its own id below zero.
     */
    fun repeatsDue(ledger: Ledger, today: LocalDate): LedgerChange {
        var now = ledger
        var change = LedgerChange()
        var newest = LedgerChange.NEW_DEBT
        fun add(step: LedgerChange) {
            now = now.after(step)
            change += step
        }
        val charges = DimeAnalytics.findDueRecurringInstances(ledger.transactions, today).sortedBy { it.dateEpochDay }
        val roots = ledger.transactions.filter { it.repeatCycle != RepeatCycle.NONE }.associateBy { it.id }
        charges.forEach { charge -> add(charged(now, roots.getValue(charge.templateId!!), charge).numbered(--newest)) }
        ledger.debts.filter { it.repeat != null }.forEach { first ->
            var last = first
            repeat(MAX_REPEATS) {
                val next = nextOf(last)?.takeIf { it.createdEpochDay <= today.toEpochDay() } ?: return@forEach
                val id = --newest
                add(recordedAgain(now, last, next).copy(debts = listOf(last.copy(repeat = null), next)).numbered(id))
                last = next.copy(id = id)
            }
        }
        return change
    }

    /** A daily one left alone for years stops filling in here. */
    private const val MAX_REPEATS = 1_000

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
