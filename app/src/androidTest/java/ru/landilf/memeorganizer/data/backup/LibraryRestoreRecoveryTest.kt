package ru.landilf.memeorganizer.data.backup

import android.content.ContextWrapper
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryRestoreRecoveryTest {
    private lateinit var root: File
    private lateinit var helper: SupportSQLiteOpenHelper
    private lateinit var recovery: LibraryRestoreRecovery

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        root = File(app.cacheDir, "restore-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context =
            object : ContextWrapper(app) {
                override fun getFilesDir(): File = root
            }
        helper =
            FrameworkSQLiteOpenHelperFactory()
                .create(
                    SupportSQLiteOpenHelper.Configuration.builder(app)
                        .callback(
                            object : SupportSQLiteOpenHelper.Callback(1) {
                                override fun onCreate(
                                    db: androidx.sqlite.db.SupportSQLiteDatabase
                                ) = Unit

                                override fun onUpgrade(
                                    db: androidx.sqlite.db.SupportSQLiteDatabase,
                                    oldVersion: Int,
                                    newVersion: Int,
                                ) = Unit
                            }
                        )
                        .build()
                )
        recovery = LibraryRestoreRecovery(context)
        recovery.recover(helper.writableDatabase)
    }

    @After
    fun tearDown() {
        helper.close()
        root.deleteRecursively()
    }

    @Test
    fun interruptedSwapRestoresPreviousMedia() {
        val media = File(root, "memes").apply { mkdirs() }
        File(media, "old").writeText("old")
        recovery.begin(hadPrevious = true)
        recovery.movePrevious()
        media.mkdirs()
        File(media, "new").writeText("new")

        recovery.recover(helper.writableDatabase)
        recovery.recover(helper.writableDatabase)

        assertEquals("old", File(media, "old").readText())
        assertFalse(File(media, "new").exists())
    }

    @Test
    fun committedSwapKeepsRestoredMedia() {
        val media = File(root, "memes").apply { mkdirs() }
        File(media, "old").writeText("old")
        val id = recovery.begin(hadPrevious = true)
        recovery.movePrevious()
        media.mkdirs()
        File(media, "new").writeText("new")
        recovery.markCommitted(helper.writableDatabase, id)

        recovery.recover(helper.writableDatabase)

        assertEquals("new", File(media, "new").readText())
        assertFalse(File(root, ".memes-before-restore").exists())
    }

    @Test
    fun interruptionBeforeSwapKeepsOriginalMedia() {
        val media = File(root, "memes").apply { mkdirs() }
        File(media, "old").writeText("old")
        recovery.begin(hadPrevious = true)

        recovery.recover(helper.writableDatabase)

        assertEquals("old", File(media, "old").readText())
    }

    @Test
    fun interruptedFirstRestoreRemovesCandidateAndCanBeRetried() {
        val media = File(root, "memes")
        recovery.begin(hadPrevious = false)
        media.mkdirs()
        File(media, "new").writeText("incomplete")

        recovery.recover(helper.writableDatabase)

        assertFalse(media.exists())
        recovery.begin(hadPrevious = false)
        recovery.recover(helper.writableDatabase)
        assertFalse(media.exists())
    }

    @Test
    fun committedFirstRestoreKeepsNewMediaAfterRepeatedRecovery() {
        val media = File(root, "memes").apply { mkdirs() }
        val id = recovery.begin(hadPrevious = false)
        File(media, "new").writeText("new")
        recovery.markCommitted(helper.writableDatabase, id)

        recovery.recover(helper.writableDatabase)
        recovery.recover(helper.writableDatabase)

        assertEquals("new", File(media, "new").readText())
    }

    @Test
    fun staleCommitMarkerDoesNotConfirmAnotherRestore() {
        val media = File(root, "memes").apply { mkdirs() }
        File(media, "old").writeText("old")
        recovery.markCommitted(helper.writableDatabase, "previous-transaction")
        recovery.begin(hadPrevious = true)
        recovery.movePrevious()
        media.mkdirs()
        File(media, "new").writeText("new")

        recovery.recover(helper.writableDatabase)

        assertEquals("old", File(media, "old").readText())
        assertFalse(File(media, "new").exists())
    }

    @Test
    fun committedRestoreWithMissingMediaKeepsJournalAndPreviousCopy() {
        val media = File(root, "memes").apply { mkdirs() }
        File(media, "old").writeText("old")
        val id = recovery.begin(hadPrevious = true)
        recovery.movePrevious()
        recovery.markCommitted(helper.writableDatabase, id)

        assertThrows(IllegalStateException::class.java) {
            recovery.recover(helper.writableDatabase)
        }
        assertEquals("old", File(root, ".memes-before-restore/old").readText())
        assertTrue(File(root, ".library-restore.json").exists())
    }

    @Test
    fun unfinishedRestoreBlocksNewJournalUntilRecovery() {
        val media = File(root, "memes").apply { mkdirs() }
        File(media, "old").writeText("old")
        recovery.begin(hadPrevious = true)
        recovery.movePrevious()

        assertThrows(IllegalStateException::class.java) { recovery.begin(hadPrevious = false) }
        assertEquals("old", File(root, ".memes-before-restore/old").readText())
        recovery.recover(helper.writableDatabase)
        recovery.begin(hadPrevious = true)
        assertEquals("old", File(media, "old").readText())
    }

    @Test
    fun mirrorRecoversDamagedPrimaryJournal() {
        val media = File(root, "memes").apply { mkdirs() }
        File(media, "old").writeText("old")
        recovery.begin(true)
        recovery.movePrevious()
        media.mkdirs()
        File(root, ".library-restore.json").writeText("{")
        recovery.recover(helper.writableDatabase)
        assertEquals("old", File(media, "old").readText())
    }

    @Test
    fun damagedJournalLeavesBothMediaCopiesUntouched() {
        val media = File(root, "memes").apply { mkdirs() }
        File(media, "old").writeText("old")
        recovery.begin(hadPrevious = true)
        recovery.movePrevious()
        media.mkdirs()
        File(media, "new").writeText("new")
        File(root, ".library-restore.json").writeText("{")

        File(root, ".library-restore-mirror.json").writeText("{")
        assertThrows(org.json.JSONException::class.java) {
            recovery.recover(helper.writableDatabase)
        }
        assertEquals("old", File(root, ".memes-before-restore/old").readText())
        assertEquals("new", File(media, "new").readText())
        assertTrue(File(root, ".library-restore.json").exists())
    }

    @Test
    fun backupJournalIsRecoveredWhenPrimaryJournalIsMissing() {
        val media = File(root, "memes").apply { mkdirs() }
        File(media, "old").writeText("old")
        recovery.begin(hadPrevious = true)
        recovery.movePrevious()
        val journal = File(root, ".library-restore.json")
        assertTrue(journal.renameTo(File(root, ".library-restore.json.bak")))
        media.mkdirs()
        File(media, "new").writeText("new")

        recovery.recover(helper.writableDatabase)

        assertEquals("old", File(media, "old").readText())
        assertFalse(File(media, "new").exists())
    }
}
