package ru.landilf.memeorganizer.core.logging

import android.content.Context
import android.net.Uri
import android.provider.MediaStore.MediaColumns
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_PATH

@SdkSuppress(minSdkVersion = 29)
class LogExportFolderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val resolver = context.contentResolver
    private val folder = LogExportFolder(context)

    private fun pending(uri: Uri): Int? =
        resolver
            .query(
                uri,
                arrayOf(MediaColumns.IS_PENDING, MediaColumns.RELATIVE_PATH),
                null,
                null,
                null,
            )
            ?.use {
                if (!it.moveToFirst()) return@use null
                assertEquals(DEFAULT_LOG_PATH, it.getString(1).trimEnd('/'))
                it.getInt(0)
            }

    @Test
    fun publishesBothFormatsAndRemovesOnlyInterruptedFiles() = runBlocking {
        val created = mutableListOf<Uri>()
        suspend fun publish(full: Boolean, failure: Exception? = null): String {
            return folder.publish(DEFAULT_LOG_LOCATION, LogArchive(full)) { uri ->
                created.add(uri)
                assertEquals(1, pending(uri))
                requireNotNull(resolver.openOutputStream(uri)).use { it.write(42) }
                if (failure != null) throw failure
            }
        }
        try {
            assertTrue(publish(true).endsWith(".zip"))
            assertTrue(publish(false).endsWith(".jsonl.gz"))
            assertNotEquals(created[0], created[1])
            for (failure in listOf(IOException("failed"), CancellationException("cancelled"))) {
                try {
                    publish(false, failure)
                    fail("Expected export interruption")
                } catch (error: Exception) {
                    assertEquals(failure.javaClass, error.javaClass)
                }
                assertNull(pending(created.last()))
                for (uri in created.take(2)) {
                    assertEquals(0, pending(uri))
                    assertEquals(42, resolver.openInputStream(uri)?.use { it.read() })
                }
            }
        } finally {
            created.forEach { resolver.delete(it, null, null) }
        }
    }
}
