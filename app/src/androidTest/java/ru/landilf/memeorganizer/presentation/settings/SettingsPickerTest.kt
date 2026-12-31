package ru.landilf.memeorganizer.presentation.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_PATH
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_PATH

class SettingsPickerTest {
    @Test
    fun manualBackupStartsInBackupsAndKeepsZipNameAndType() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = CreateLibraryBackup.createIntent(context, "manual.zip")
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent.action)
        assertEquals("application/zip", intent.type)
        assertEquals("manual.zip", intent.getStringExtra(Intent.EXTRA_TITLE))
        @Suppress("DEPRECATION")
        val folder =
            requireNotNull(intent.getParcelableExtra<Uri>(DocumentsContract.EXTRA_INITIAL_URI))
        assertEquals("com.android.externalstorage.documents", folder.authority)
        assertEquals("primary:$DEFAULT_BACKUP_PATH", DocumentsContract.getDocumentId(folder))
    }

    @Test
    fun manualModelPickerStartsInDownloadsAndKeepsDocumentFilters() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val types = arrayOf("application/gzip", "application/octet-stream", "*/*")
        val intent = OpenModelArchive.createIntent(context, types)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
        assertArrayEquals(types, intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))
        @Suppress("DEPRECATION")
        val folder =
            requireNotNull(intent.getParcelableExtra<Uri>(DocumentsContract.EXTRA_INITIAL_URI))
        assertEquals("com.android.externalstorage.documents", folder.authority)
        assertEquals("primary:Download", DocumentsContract.getDocumentId(folder))
        assertEquals("primary:Documents", DocumentsContract.getDocumentId(initialDocumentsFolder()))
    }

    @Test
    fun standardFoldersUseTheirOwnDocumentsPaths() {
        val locations =
            mapOf(
                DEFAULT_BACKUP_LOCATION to DEFAULT_BACKUP_PATH,
                DEFAULT_LOG_LOCATION to DEFAULT_LOG_PATH,
            )
        for ((location, path) in locations) {
            val intent = openFolderIntent(location)
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals(DocumentsContract.Document.MIME_TYPE_DIR, intent.type)
            assertEquals(
                "primary:$path",
                DocumentsContract.getDocumentId(requireNotNull(intent.data)),
            )
            assertEquals(0, intent.flags)
        }
    }

    @Test
    fun chosenFolderPreservesProviderAndTreeWithoutGrantingWriteAccess() {
        val id = "card:My backups/Мемы"
        val tree = DocumentsContract.buildTreeDocumentUri("example.documents", id)
        val intent = openFolderIntent(tree.toString())
        assertEquals(DocumentsContract.buildDocumentUriUsingTree(tree, id), intent.data)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonTreeLocations() {
        openFolderIntent("content://example.documents/document/unrelated")
    }
}
