package com.dime.tracker.model

import java.time.LocalDate
import kotlin.math.abs

/** What a change to one entry or debt of a repeating series applies to. */
enum class SeriesScope { THIS, LATER }

/**
 * A repeating entry and the charges logged from it. The series repeats from one of its entries, the root: that one
 * carries the rhythm, later charges copy it, and each points to it ([Transaction.templateId]). Changing or deleting one
 * entry must leave the rest of the series right, so the root can pass that on to another entry.
 */
object Series {
    /** The entry the series of [tx] repeats from, maybe itself. Null when it's in no series, or in one that stopped. */
    fun rootOf(tx: Transaction, all: List<Transaction>): Transaction? =
        if (tx.templateId == null) tx.takeIf { it.repeatCycle != RepeatCycle.NONE }
        else all.firstOrNull { it.id == tx.templateId && it.templateId == null && it.repeatCycle != RepeatCycle.NONE }

    private fun sameAmount(a: Transaction, b: Transaction) = abs(a.amount - b.amount) <= 0.005

    /** Whether two entries have the same of everything a later charge copies. */
    private fun sameValues(a: Transaction, b: Transaction) = sameAmount(a, b) && a.note.trim() == b.note.trim() &&
        a.categoryId == b.categoryId && a.type == b.type && a.accountId == b.accountId

    private val byDay = compareBy<Transaction>({ it.dateEpochDay }, { it.id })

    /** The newest charge that can take over from [root]: later ones will copy it, so it has to have the same values. */
    private fun heir(root: Transaction, all: List<Transaction>): Transaction? =
        all.filter { it.templateId == root.id && sameValues(it, root) }.maxWithOrNull(byDay)

    /**
     * Whether to ask if later charges change too. Not when only the day changed, which says nothing about the others; when
     * the rhythm did, which is about them; or when no other entry could carry the old values on.
     */
    fun asksScope(old: Transaction, edited: Transaction, all: List<Transaction>): Boolean {
        val root = rootOf(old, all) ?: return false
        if (edited.repeatCycle != root.repeatCycle || sameValues(old, edited)) return false
        return old.id != root.id || heir(root, all) != null
    }

    /** What saving [edited] writes: the entry first, then the others of its series that change with it. */
    fun edit(all: List<Transaction>, edited: Transaction, scope: SeriesScope, today: LocalDate): List<Transaction> {
        val old = all.firstOrNull { it.id == edited.id && edited.id != 0L } ?: return listOf(edited)
        val root = rootOf(old, all)
        if (root == null || edited.repeatCycle == RepeatCycle.NONE) {
            val (entry, changed) = DimeAnalytics.repeatEdit(edited, all.firstOrNull { it.id == edited.templateId }, today)
            // A series that was stopped goes on from today when it's started again.
            val again = root == null && entry.templateId == null && entry.repeatCycle != RepeatCycle.NONE && all.any { it.templateId == entry.id }
            return listOfNotNull(if (again) entry.copy(lastGeneratedEpochDay = maxOf(entry.lastGeneratedEpochDay ?: entry.dateEpochDay, today.toEpochDay())) else entry, changed)
        }
        val changed = !sameValues(old, edited)
        val sameRhythm = edited.repeatCycle == root.repeatCycle
        if (old.id == root.id) {
            val heir = heir(root, all)
            if (scope == SeriesScope.THIS && changed && sameRhythm && heir != null) {
                return listOf(edited.copy(templateId = heir.id, repeatCycle = RepeatCycle.NONE, lastGeneratedEpochDay = null, repeatFromEpochDay = null)) +
                    handOver(all, root, heir, root.repeatCycle).filter { it.id != edited.id }
            }
            val others = all.filter { it.templateId == root.id }
            val kept = edited.copy(
                // With charges logged already, moving this one doesn't move the days of the next ones.
                repeatFromEpochDay = if (others.isEmpty()) edited.repeatFromEpochDay else root.repeatFromEpochDay ?: root.dateEpochDay.takeIf { it != edited.dateEpochDay },
                // Nor does a new rhythm fill in the days gone by.
                lastGeneratedEpochDay = if (sameRhythm || others.isEmpty()) edited.lastGeneratedEpochDay else maxOf(edited.lastGeneratedEpochDay ?: edited.dateEpochDay, today.toEpochDay())
            )
            return listOf(kept) + if (scope == SeriesScope.LATER) carriedOn(others, old, edited) else emptyList()
        }
        // A new rhythm is for the charges to come, and so is what was changed together with it.
        if (!changed || (scope == SeriesScope.THIS && sameRhythm)) {
            val (entry, next) = DimeAnalytics.repeatEdit(edited, root, today)
            return listOfNotNull(entry, next)
        }
        val written = handOver(all, root, edited, edited.repeatCycle)
        val first = written.first { it.id == edited.id }.let {
            if (sameRhythm) it else it.copy(lastGeneratedEpochDay = maxOf(it.lastGeneratedEpochDay ?: it.dateEpochDay, today.toEpochDay()))
        }
        val others = written.filter { it.id != edited.id }
        val later = carriedOn(others, old, edited).associateBy { it.id }
        return listOf(first) + others.map { later[it.id] ?: it }
    }

    /**
     * The other entries as they are once [gone] is deleted: when the series repeated from it, its newest charge takes over.
     * With none that can, the series ends. See [endsWith].
     */
    fun without(all: List<Transaction>, gone: Transaction): List<Transaction> {
        if (gone.templateId != null || gone.repeatCycle == RepeatCycle.NONE) return emptyList()
        val heir = heir(gone, all) ?: return emptyList()
        return handOver(all, gone, heir, gone.repeatCycle).filter { it.id != gone.id }
    }

    /** Whether the series ends when [tx] is deleted. */
    fun endsWith(tx: Transaction, all: List<Transaction>): Boolean =
        tx.templateId == null && tx.repeatCycle != RepeatCycle.NONE && heir(tx, all) == null

    /** The series with [heir] as the entry it repeats from, in place of [root], on the same days as before. */
    private fun handOver(all: List<Transaction>, root: Transaction, heir: Transaction, cycle: RepeatCycle): List<Transaction> {
        val charges = all.filter { it.templateId == root.id }
        val logged = maxOf(root.lastGeneratedEpochDay ?: root.dateEpochDay, charges.maxOfOrNull { it.dateEpochDay } ?: Long.MIN_VALUE, heir.dateEpochDay)
        return listOf(
            heir.copy(
                templateId = null, repeatCycle = cycle, lastGeneratedEpochDay = logged,
                repeatFromEpochDay = root.repeatFromEpochDay ?: root.dateEpochDay
            )
        ) + (charges + root).filter { it.id != heir.id }.map {
            it.copy(templateId = heir.id, repeatCycle = RepeatCycle.NONE, lastGeneratedEpochDay = null, repeatFromEpochDay = null)
        }
    }

    /** The charges after [old] with what [edited] changed, where they still had the old value. */
    private fun carriedOn(others: List<Transaction>, old: Transaction, edited: Transaction): List<Transaction> =
        others.filter { byDay.compare(it, old) > 0 }.mapNotNull { tx ->
            tx.copy(
                amount = if (sameAmount(tx, old)) edited.amount else tx.amount,
                note = if (tx.note.trim() == old.note.trim()) edited.note else tx.note,
                categoryId = if (tx.categoryId == old.categoryId) edited.categoryId else tx.categoryId,
                type = if (tx.categoryId == old.categoryId) edited.type else tx.type,
                accountId = if (tx.accountId == old.accountId) edited.accountId else tx.accountId
            ).takeIf { it != tx }
        }
}
