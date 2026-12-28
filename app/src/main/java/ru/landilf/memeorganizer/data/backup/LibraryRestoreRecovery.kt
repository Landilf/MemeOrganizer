package ru.landilf.memeorganizer.data.backup

import android.content.Context
import android.util.AtomicFile
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.util.UUID
import org.json.JSONObject

/** Coordinates the filesystem swap with a marker committed in the library transaction. */
internal class LibraryRestoreRecovery(context: Context) {
    private val files = context.filesDir
    private val media = File(files, "memes")
    private val previous = File(files, ".memes-before-restore")
    private val journal = AtomicFile(File(files, ".library-restore.json"))

    private val mirror = AtomicFile(File(files, ".library-restore-mirror.json"))

    fun begin(hadPrevious: Boolean): String {
        check(!journal.baseFile.exists() && !mirror.baseFile.exists() && !previous.exists()) {
            "A previous restore needs recovery"
        }
        val id = UUID.randomUUID().toString()
        val data = JSONObject().put("id", id).put("had_previous", hadPrevious).toString()
        write(journal, data)
        write(mirror, data)
        return id
    }

    private fun write(file: AtomicFile, data: String) {
        val output = file.startWrite()
        try {
            output.write(data.toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
        check(file.openRead().bufferedReader().use { it.readText() } == data)
    }

    fun movePrevious() {
        check(media.renameTo(previous)) { "Cannot prepare current library for restore" }
    }

    fun markCommitted(db: SupportSQLiteDatabase, id: String) {
        db.execSQL(
            "INSERT OR REPLACE INTO library_restore_marker (id, token) VALUES (1, ?)",
            arrayOf(id),
        )
    }

    fun recover(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS library_restore_marker (id INTEGER PRIMARY KEY NOT NULL, token TEXT NOT NULL)"
        )
        fun exists(file: AtomicFile) =
            file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()
        if (!exists(journal) && !exists(mirror)) return
        fun read(file: AtomicFile): Pair<String, Boolean> {
            val record = file.openRead().bufferedReader().use { JSONObject(it.readText()) }
            return UUID.fromString(record.getString("id")).toString() to
                record.getBoolean("had_previous")
        }
        val primary = runCatching { read(journal) }
        val fallback = runCatching { read(mirror) }.getOrNull()
        val (id, hadPrevious) = primary.getOrNull() ?: fallback ?: primary.getOrThrow()
        check(fallback == null || fallback == (id to hadPrevious)) { "Restore records disagree" }
        val committed =
            db.query("SELECT token FROM library_restore_marker WHERE id = 1").use {
                it.moveToFirst() && it.getString(0) == id
            }
        if (committed) {
            check(media.isDirectory) { "Restored media directory is missing" }
            check(!previous.exists() || previous.deleteRecursively()) {
                "Cannot remove previous library"
            }
        } else if (hadPrevious && previous.exists()) {
            check(!media.exists() || media.deleteRecursively()) {
                "Cannot remove interrupted restore"
            }
            check(previous.renameTo(media)) { "Cannot recover previous library" }
        } else if (!hadPrevious) {
            check(!media.exists() || media.deleteRecursively()) {
                "Cannot remove interrupted restore"
            }
        }
        mirror.delete()
        journal.delete()
    }
}
