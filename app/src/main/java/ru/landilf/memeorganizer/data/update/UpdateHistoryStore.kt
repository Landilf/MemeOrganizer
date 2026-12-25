package ru.landilf.memeorganizer.data.update

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

enum class UpdateHistoryResult {
    Success,
    Failed,
    Cancelled,
}

data class UpdateHistoryEntry(
    val id: Long,
    val kind: UpdateKind,
    val version: String,
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val result: UpdateHistoryResult,
)

@Singleton
class UpdateHistoryStore @Inject constructor(@param:ApplicationContext context: Context) :
    SQLiteOpenHelper(context, "update_history.db", null, 1) {
    private val changes = MutableStateFlow(0L)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE updates (id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, version TEXT NOT NULL, started INTEGER NOT NULL, finished INTEGER NOT NULL, result TEXT NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun observe() = changes.map { withContext(Dispatchers.IO) { readEntries() } }

    private fun readEntries(): List<UpdateHistoryEntry> =
        readableDatabase
            .rawQuery(
                "SELECT id, kind, version, started, finished, result FROM updates ORDER BY started DESC, id DESC LIMIT 100",
                null,
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val kind =
                            UpdateKind.entries.firstOrNull { it.name == cursor.getString(1) }
                                ?: continue
                        val result =
                            UpdateHistoryResult.entries.firstOrNull {
                                it.name == cursor.getString(5)
                            } ?: continue
                        add(
                            UpdateHistoryEntry(
                                cursor.getLong(0),
                                kind,
                                cursor.getString(2),
                                cursor.getLong(3),
                                cursor.getLong(4),
                                result,
                            )
                        )
                    }
                }
            }

    suspend fun record(
        kind: UpdateKind,
        version: String,
        started: Long,
        result: UpdateHistoryResult,
    ) =
        withContext(Dispatchers.IO) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                val values =
                    ContentValues().apply {
                        put("kind", kind.name)
                        put("version", version)
                        put("started", started)
                        put("finished", System.currentTimeMillis())
                        put("result", result.name)
                    }
                db.insertOrThrow("updates", null, values)
                db.execSQL(
                    "DELETE FROM updates WHERE id NOT IN (SELECT id FROM updates ORDER BY started DESC, id DESC LIMIT 100)"
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            changes.update { it + 1 }
        }

    suspend fun clear() =
        withContext(Dispatchers.IO) {
            writableDatabase.delete("updates", null, null)
            changes.update { it + 1 }
        }
}
