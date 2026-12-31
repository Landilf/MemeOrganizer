package ru.landilf.memeorganizer.data.storage.repository

import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.ml.TextModelPackage
import ru.landilf.memeorganizer.data.storage.database.AppDatabase

internal class SearchCorpusCache(private val database: AppDatabase) {
    private val lock = Mutex()
    private var screens = 0
    private var cached: Snapshot? = null

    private class Snapshot(
        val model: TextModelPackage,
        val revision: Long,
        val symbols: Boolean,
        val corpus: SearchCorpus,
    )

    suspend fun enter() = lock.withLock { screens++ }

    suspend fun leave() =
        withContext(NonCancellable) {
            lock.withLock {
                screens--
                if (screens == 0) cached = null
            }
        }

    suspend fun get(
        model: TextModelPackage,
        timings: SearchTimings,
        symbols: Boolean,
        load: suspend () -> List<IndexedDocument>,
    ): SearchCorpus =
        lock.withLock {
            // Room pins this transaction to the writer connection. Read the marker and all input
            // tables together, then release the transaction before tokenizing or scoring.
            val started = android.os.SystemClock.elapsedRealtimeNanos()
            var revision = 0L
            val rows =
                database.withTransaction {
                    revision = searchRevision(database.openHelper.writableDatabase)
                    val previous = cached
                    if (
                        previous != null &&
                            previous.model === model &&
                            previous.revision == revision &&
                            previous.symbols == symbols
                    ) {
                        null
                    } else {
                        cached = null
                        load()
                    }
                }
            timings.databaseMs = elapsedMs(started)
            if (rows == null) {
                AppLogger.ml { "search.corpus hit=true" }
                return@withLock requireNotNull(cached).corpus
            }
            val corpus = timings.prepare.measure { SearchCorpus(rows) }
            val budget = minOf(Runtime.getRuntime().maxMemory() / 8, 32L * 1024 * 1024)
            if (screens > 0 && corpus.fitsBudget(model.dimension, budget)) {
                cached = Snapshot(model, revision, symbols, corpus)
            }
            AppLogger.ml {
                "search.corpus hit=false retained=${cached != null} documents=${rows.size}"
            }
            corpus
        }
}

// Asynchronous Room observers can lag behind a committed edit. TEMP triggers update this marker
// in the same transaction, including cascades and rollbacks. Reopening gets a fresh random marker.
internal fun searchRevision(db: SupportSQLiteDatabase): Long {
    val installed =
        db.query("SELECT 1 FROM sqlite_temp_master WHERE type='table' AND name='search_revision'")
            .use { it.moveToFirst() }
    if (!installed) {
        db.execSQL("CREATE TEMP TABLE search_revision (revision INTEGER NOT NULL)")
        db.execSQL("INSERT INTO search_revision VALUES (random())")
        for (table in
            listOf("memes", "meme_tags", "tags", "extracted_text_chunks", "text_embeddings")) {
            for (event in listOf("INSERT", "DELETE", "UPDATE")) {
                val change =
                    if (table == "memes" && event == "UPDATE")
                        "UPDATE OF description, trashedAtMillis"
                    else event
                db.execSQL(
                    "CREATE TEMP TRIGGER search_${table}_$event AFTER $change ON main.$table " +
                        "BEGIN UPDATE search_revision SET revision = revision + 1; END"
                )
            }
        }
    }
    return db.query("SELECT revision FROM search_revision").use {
        check(it.moveToFirst())
        it.getLong(0)
    }
}
