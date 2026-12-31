package ru.landilf.memeorganizer.data.backup

import android.content.Context
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

@SdkSuppress(minSdkVersion = 29)
class PublishedBackupTest {
    @Test
    fun failedReplacementKeepsThePreviousPublicArchive() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "test-backup-" + UUID.randomUUID()
        val state = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val store = PublishedBackup(context, state)
        val resolver = context.contentResolver
        fun publish() =
            store.publish { output ->
                ZipOutputStream(output).use {
                    it.putNextEntry(ZipEntry("manifest.json"))
                    it.write("{}".toByteArray())
                    it.closeEntry()
                }
            }
        try {
            publish()
            val nameOnDisk = requireNotNull(state.getString("name", null))
            assertTrue(
                nameOnDisk.startsWith("meme-organizer-library-backup-auto-") &&
                    nameOnDisk.endsWith(".zip")
            )
            val old = requireNotNull(state.getString("uri", null)).toUri()
            val bytes = requireNotNull(resolver.openInputStream(old)).use { it.readBytes() }
            store.prepareFolderViaMediaStore()
            assertEquals(old.toString(), state.getString("uri", null))
            assertTrue(store.exists(verify = true))
            assertThrows(IOException::class.java) {
                store.publish {
                    it.write(1)
                    throw IOException("Interrupted")
                }
            }
            assertTrue(store.exists())
            assertArrayEquals(
                bytes,
                requireNotNull(resolver.openInputStream(old)).use { it.readBytes() },
            )
            publish()
            assertNotEquals(old.toString(), state.getString("uri", null))
            assertTrue(store.exists())
            assertEquals(
                0,
                resolver.query(old, arrayOf("_id"), null, null, null)?.use { it.count } ?: 0,
            )
        } finally {
            state.getString("uri", null)?.let { resolver.delete(it.toUri(), null, null) }
            context.deleteSharedPreferences(name)
        }
    }
}
