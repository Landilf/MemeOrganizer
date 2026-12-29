package ru.landilf.memeorganizer.data.logging

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.storage.dao.LightLogDao
import ru.landilf.memeorganizer.data.storage.entities.logging.LightLogEventEntity

@RunWith(AndroidJUnit4::class)
class LightLogStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun cancelledInsertPropagatesWithoutReportingDroppedEvent() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val context =
            object : ContextWrapper(app) {
                override fun getFilesDir() = folder.root
            }
        val cancellation = CancellationException("cancelled insert")
        val dao =
            object : LightLogDao {
                override suspend fun insert(event: LightLogEventEntity) = throw cancellation

                override suspend fun payloadBytes() = error("Unexpected size query")

                override suspend fun getAfterId(afterId: Long, limit: Int) =
                    error("Unexpected read")

                override suspend fun trimTo(maxEvents: Int) = error("Unexpected trim")

                override suspend fun clear() = error("Unexpected clear")
            }
        val log = LightLogStore(context, dao)
        val before = log.healthJson()
        try {
            log.record("test", JSONObject())
            fail("Expected cancellation")
        } catch (error: CancellationException) {
            assertEquals(cancellation.message, error.message)
        }
        assertEquals(before.toString(), log.healthJson().toString())
    }
}
