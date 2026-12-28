package ru.landilf.memeorganizer.data.backup

import android.system.Os
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import org.json.JSONArray
import org.json.JSONObject

/** Room's committed filenames decide whether a staged move needs rollback or cleanup. */
internal class LibraryMergeRecovery(private val files: File) {
    private val media = File(files, "memes")
    private val journal = File(files, ".pending-merge")

    data class Move(val name: String, val hash: String, val replaces: String? = null)

    fun publish(candidate: File, moves: List<Move>) {
        if (moves.isEmpty()) return
        check(media.isDirectory || media.mkdirs())
        check(!journal.exists())
        val records = JSONArray()
        for (move in moves) {
            val target = mediaFile(move.name)
            check(Files.notExists(target.toPath(), NOFOLLOW_LINKS))
            val record =
                JSONObject()
                    .put("name", move.name)
                    .put("hash", move.hash)
                    .put("inode", Os.lstat(File(candidate, move.name).path).st_ino)
            move.replaces?.let { name ->
                val old = mediaFile(name)
                if (!Files.notExists(old.toPath(), NOFOLLOW_LINKS)) {
                    check(Files.isRegularFile(old.toPath(), NOFOLLOW_LINKS))
                    record.put("old", name).put("oldInode", Os.lstat(old.path).st_ino)
                }
            }
            records.put(record)
        }
        // The staging directory and library are on the same private filesystem.
        val staged = File(candidate, "moves.json")
        staged.outputStream().use {
            it.write(records.toString().toByteArray())
            it.fd.sync()
        }
        check(staged.renameTo(journal))
        for (move in moves) {
            Files.move(File(candidate, move.name).toPath(), mediaFile(move.name).toPath())
        }
    }

    // Cleanup cannot change the transaction outcome. Keep the journal for the next attempt.
    fun tryCleanup(db: SupportSQLiteDatabase) {
        try {
            recover(db)
        } catch (error: Exception) {
            android.util.Log.w(
                "MediaRecovery",
                "Merge cleanup deferred type=${error.javaClass.simpleName}",
            )
        }
    }

    // A new restore must resolve the previous journal before moving any files.
    fun recover(db: SupportSQLiteDatabase) {
        if (Files.notExists(journal.toPath(), NOFOLLOW_LINKS)) return
        val records = JSONArray(journal.readText())
        val referenced = hashSetOf<String>()
        db.query("SELECT storedFileName FROM memes").use { rows ->
            while (rows.moveToNext()) referenced.add(rows.getString(0))
        }
        for (index in 0 until records.length()) {
            val record = records.getJSONObject(index)
            val file = mediaFile(record.getString("name"))
            if (file.name !in referenced) {
                // A name can be reused. Never remove a different file or changed bytes.
                if (
                    matches(file, record.getLong("inode")) &&
                        file.inputStream().use { it.digestBytes().hex() } ==
                            record.getString("hash")
                ) {
                    check(file.delete())
                }
            } else if (record.has("old")) {
                val old = mediaFile(record.getString("old"))
                if (old.name !in referenced && matches(old, record.getLong("oldInode"))) {
                    val damaged = File(files, "damaged-media")
                    check(damaged.isDirectory || damaged.mkdir())
                    Files.move(old.toPath(), File(damaged, file.name).toPath())
                }
            }
        }
        check(journal.delete())
    }

    private fun mediaFile(name: String): File {
        require(name.isNotEmpty() && name != "." && name != ".." && name == File(name).name)
        return File(media, name)
    }

    private fun matches(file: File, inode: Long): Boolean {
        if (Files.notExists(file.toPath(), NOFOLLOW_LINKS)) return false
        return Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) &&
            Os.lstat(file.path).st_ino == inode
    }
}
