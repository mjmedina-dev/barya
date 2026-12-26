package com.dime.tracker.data

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.dime.tracker.reminders.BaryaReminderScheduler
import java.io.IOException
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Base64

/** The folder automatic backups go to, and how the last one went. */
data class AutoBackupState(
    val folderUri: String? = null,
    val folderName: String? = null,
    /** When the last copy was saved there (millis), or 0. */
    val lastAtMillis: Long = 0L,
    /** The last try didn't work: most often the folder is gone, or the permission for it. */
    val failed: Boolean = false
) {
    val isOn: Boolean get() = folderUri != null
}

/**
 * Backups that save themselves into a folder the user picked once, through Android's own file access: no internet and
 * no storage permission. The alarms in [BaryaReminderScheduler] call [runIfDue].
 */
object AutoBackup {
    private const val FOLDER = "auto_backup_folder"
    private const val FOLDER_NAME = "auto_backup_folder_name"
    /** The last copy: when it was saved, on which day, its file, and what tells its content from another. */
    private const val AT = "auto_backup_at"
    private const val DAY = "auto_backup_day"
    private const val FILE = "auto_backup_file"
    private const val HASH = "auto_backup_hash"
    /** A file being written. If it's still noted here at the next try, the app was closed halfway. */
    private const val UNFINISHED = "auto_backup_unfinished"
    private const val FAILED_SINCE = "auto_backup_failed_since"
    /** When the user was last told that it stopped (millis). */
    const val KEY_TOLD_AT = "auto_backup_told_at"

    private const val KEEP = 7
    private const val MIME = "application/json"
    private const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    private val OURS = Regex("""barya-auto-\d{4}-\d{2}-\d{2}\.json""")

    /** Held for as long as a save takes. [turnOn] and [turnOff] never wait for it. */
    private val saving = Any()

    fun state(context: Context): AutoBackupState {
        val prefs = SettingsStore.prefs(context)
        val folder = prefs.getString(FOLDER, null) ?: return AutoBackupState()
        return AutoBackupState(folder, prefs.getString(FOLDER_NAME, null), prefs.getLong(AT, 0L), prefs.contains(FAILED_SINCE))
    }

    /** Since when saving has failed (millis); null while it works or is off. */
    fun failedSince(context: Context): Long? {
        val prefs = SettingsStore.prefs(context)
        return if (prefs.contains(FOLDER) && prefs.contains(FAILED_SINCE)) prefs.getLong(FAILED_SINCE, 0L) else null
    }

    /** Remembers [folder], just picked, and keeps the permission for it. The first copy is up to [runIfDue]. */
    fun turnOn(context: Context, folder: Uri): AutoBackupState {
        // Refused, the first save fails and says so.
        runCatching { context.contentResolver.takePersistableUriPermission(folder, READ_WRITE) }
        return use(context, folder.toString(), folderName(context.contentResolver, folder))
    }

    /** Forgets the folder. The copies in it stay. */
    fun turnOff(context: Context): AutoBackupState = use(context, null, null)

    private fun use(context: Context, folder: String?, name: String?): AutoBackupState {
        val prefs = SettingsStore.prefs(context)
        val before = synchronized(this) {
            val edit = prefs.edit().putString(FOLDER, folder).putString(FOLDER_NAME, name)
                .remove(FAILED_SINCE).remove(KEY_TOLD_AT)
            // The same folder picked again still has its copies. Another one has none yet.
            if (folder != null && prefs.getString(FILE, null)?.startsWith("$folder/") != true) {
                edit.remove(AT).remove(DAY).remove(FILE).remove(HASH)
            }
            prefs.getString(FOLDER, null).also { edit.apply() }
        }
        if (before != null && before != folder) {
            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(before), READ_WRITE) }
        }
        runCatching { BaryaReminderScheduler.syncDailyDigest(context, SettingsStore.load(context)) }
        return state(context)
    }

    /**
     * Saves a copy when one is due: once a day at most, and only when something changed since the last one or that one
     * is gone. With [force], one is saved now. Off the main thread only.
     */
    fun runIfDue(context: Context, force: Boolean = false): AutoBackupState {
        synchronized(saving) {
            val prefs = SettingsStore.prefs(context)
            val folder = prefs.getString(FOLDER, null)?.let(Uri::parse) ?: return state(context)
            try {
                saveIfDue(context, prefs, folder, force)
            } catch (_: Throwable) {
                val now = System.currentTimeMillis()
                // From the first failure in a row, but never later than now, whatever the clock said then.
                note(prefs, folder) { putLong(FAILED_SINCE, minOf(prefs.getLong(FAILED_SINCE, now), now)) }
            }
        }
        return state(context)
    }

    private fun saveIfDue(context: Context, prefs: SharedPreferences, folder: Uri, force: Boolean) {
        val resolver = context.contentResolver
        val today = LocalDate.now()
        val savedToday = prefs.getLong(DAY, -1L) == today.toEpochDay()
        // The first copy in a folder, and one that failed, don't wait for tomorrow or for a change.
        val now = force || !prefs.contains(HASH) || prefs.contains(FAILED_SINCE)
        if (savedToday && !now) return
        val snapshot = read(context)
        if (snapshot.transactions.isEmpty() && snapshot.debts.isEmpty() && snapshot.accounts.isNullOrEmpty() && snapshot.goals.isNullOrEmpty()) return
        val hash = hashOf(snapshot)
        val last = prefs.getString(FILE, null)?.let(Uri::parse)
        if (!now && hash == prefs.getString(HASH, null) && last != null && displayName(resolver, last) != null) return

        val at = System.currentTimeMillis()
        val name = "barya-auto-$today.json"
        val file = write(resolver, prefs, folder, name, BackupCodec.encode(snapshot, at).toByteArray())
        note(prefs, folder) {
            putString(FILE, file.toString()).putString(HASH, hash).putLong(DAY, today.toEpochDay()).putLong(AT, at)
                .putLong(SettingsStore.KEY_LAST_BACKUP_AT, at).remove(FAILED_SINCE).remove(UNFINISHED).remove(KEY_TOLD_AT)
        }
        runCatching {
            // Only a copy saved from here is replaced: today's file can also be an earlier install's, with more in it.
            if (savedToday && last != null && delete(resolver, last) && displayName(resolver, file) != name) {
                DocumentsContract.renameDocument(resolver, file, name)?.let { note(prefs, folder) { putString(FILE, it.toString()) } }
            }
            deleteOldest(resolver, folder, name)
        }
    }

    /** Notes how a save went, unless it was turned off or another folder was picked meanwhile. */
    @Synchronized
    private fun note(prefs: SharedPreferences, folder: Uri, change: SharedPreferences.Editor.() -> Unit) {
        if (prefs.getString(FOLDER, null) == folder.toString()) prefs.edit().apply(change).apply()
    }

    /**
     * Everything as it is at one moment, even while the app is saving something. The two locks are taken in the same
     * order as in [DimeDatabase.materializeDueRecurring].
     */
    private fun read(context: Context): BackupCodec.Snapshot {
        val db = DimeDatabase.get(context)
        val settings = SettingsStore.load(context)
        return synchronized(db) {
            db.inTransaction {
                BackupCodec.Snapshot(
                    categories = db.getAllCategories(), transactions = db.getAllTransactions(), budgets = db.getAllBudgets(),
                    debts = db.getAllDebts(), settings = settings, accounts = db.getAllAccounts(), goals = db.getAllGoals(),
                    transfers = db.getAllTransfers(), goalMoves = db.getAllGoalMoves()
                )
            }
        }
    }

    /**
     * What tells one state of the records from another. How far repeating entries were looked at moves on every day by
     * itself, so it doesn't count: copies with nothing new in them would push out the older ones.
     */
    private fun hashOf(snapshot: BackupCodec.Snapshot): String {
        val entries = snapshot.transactions.map { it.copy(lastGeneratedEpochDay = null) }
        val text = BackupCodec.encode(snapshot.copy(transactions = entries), exportedAtMillis = 0L)
        return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))
    }

    // --------------------------------------------------------------------- files

    /** A new file with [bytes] in it, read back to be sure. While another has its [name], Android gives it a number. */
    @SuppressLint("ApplySharedPref")
    private fun write(resolver: ContentResolver, prefs: SharedPreferences, folder: Uri, name: String, bytes: ByteArray): Uri {
        // Without a lasting permission today's copy could still be saved, and tomorrow's couldn't.
        if (resolver.persistedUriPermissions.none { it.uri == folder && it.isWritePermission }) throw IOException("No permission for the folder")
        prefs.getString(UNFINISHED, null)?.let { delete(resolver, Uri.parse(it)) }
        val file = DocumentsContract.createDocument(resolver, documentOf(folder), MIME, name) ?: throw IOException("No file was made")
        prefs.edit().putString(UNFINISHED, file.toString()).commit()
        try {
            val out = runCatching { resolver.openOutputStream(file, "wt") }.getOrNull() ?: resolver.openOutputStream(file, "w")
            (out ?: throw IOException("The file can't be written")).use { it.write(bytes) }
            val saved = resolver.openInputStream(file)?.use { it.readBytes() }
            if (!bytes.contentEquals(saved)) throw IOException("The file is incomplete")
        } catch (e: Throwable) {
            if (delete(resolver, file)) prefs.edit().remove(UNFINISHED).apply()
            throw e
        }
        return file
    }

    /** Leaves the newest [KEEP] copies. A file with any other name isn't Barya's to delete, and neither is a folder. */
    private fun deleteOldest(resolver: ContentResolver, folder: Uri, todaysName: String) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        val copies = mutableListOf<Pair<String, String>>()
        resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            val id = c.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
            val name = c.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
            val type = c.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)
            while (c.moveToNext()) {
                val called = c.getString(name) ?: continue
                if (OURS.matches(called) && c.getString(type) != Document.MIME_TYPE_DIR) copies += called to c.getString(id)
            }
        }
        // One dated ahead was saved while the phone's clock was wrong, so it goes before the others.
        copies.sortedWith(compareBy<Pair<String, String>> { it.first > todaysName }.thenByDescending { it.first }).drop(KEEP)
            .forEach { (_, id) -> delete(resolver, DocumentsContract.buildDocumentUriUsingTree(folder, id)) }
    }

    private fun delete(resolver: ContentResolver, file: Uri): Boolean =
        runCatching { DocumentsContract.deleteDocument(resolver, file) }.getOrDefault(false)

    private fun documentOf(folder: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))

    /** The name of a file or folder; null when it isn't there anymore. */
    private fun displayName(resolver: ContentResolver, document: Uri): String? = runCatching {
        resolver.query(document, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)) else null
        }
    }.getOrNull()

    /** The folder's name as the user knows it. The top of a storage, which older Android versions let them pick, only has a number. */
    private fun folderName(resolver: ContentResolver, folder: Uri): String? = runCatching {
        val id = DocumentsContract.getTreeDocumentId(folder)
        when {
            id == "primary:" -> "Internal storage"
            id.endsWith(":") -> "SD card"
            else -> displayName(resolver, documentOf(folder))?.takeIf { it.isNotBlank() } ?: id.substringAfterLast('/').substringAfterLast(':')
        }
    }.getOrNull()
}
