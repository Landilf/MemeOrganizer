package ru.landilf.memeorganizer.core.storage

import android.content.Context
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaFileProviderTest {
    @Test
    fun extensionlessFilesExposeMediaTypeNameAndContents() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(context.filesDir, "memes").apply { mkdirs() }
        val file = File(directory, UUID.randomUUID().toString())
        val bytes = byteArrayOf(1, 2, 3)
        file.writeBytes(bytes)
        try {
            for ((type, name) in
                listOf(
                    "image/jpeg" to "photo.jpg",
                    "image/gif" to "animation.gif",
                    "video/mp4" to "clip.mp4",
                )) {
                val uri = mediaContentUri(context, file, name, type)
                assertEquals(type, context.contentResolver.getType(uri))
                context.contentResolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!
                    .use {
                        it.moveToFirst()
                        assertEquals(name, it.getString(0))
                    }
                assertArrayEquals(
                    bytes,
                    context.contentResolver.openInputStream(uri)!!.use { it.readBytes() },
                )
            }
            val noExtension = mediaContentUri(context, file, "animation", "image/gif")
            context.contentResolver
                .query(noExtension, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!
                .use {
                    it.moveToFirst()
                    assertEquals("animation.gif", it.getString(0))
                }
            val plainUri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            assertEquals("application/octet-stream", context.contentResolver.getType(plainUri))
        } finally {
            file.delete()
        }
    }
}
