package ru.landilf.memeorganizer.presentation.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_PATH
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_PATH

private fun primaryFolder(directory: String) =
    DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents",
        "primary:$directory",
    )

// Android 11+ disallows granting tree access to the primary volume root.
internal fun initialDocumentsFolder() = primaryFolder(Environment.DIRECTORY_DOCUMENTS)

internal object CreateLibraryBackup : ActivityResultContracts.CreateDocument("application/zip") {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input)
            .putExtra(DocumentsContract.EXTRA_INITIAL_URI, primaryFolder(DEFAULT_BACKUP_PATH))
}

internal object OpenModelArchive : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input)
            .putExtra(
                DocumentsContract.EXTRA_INITIAL_URI,
                primaryFolder(Environment.DIRECTORY_DOWNLOADS),
            )
}

internal fun openFolderIntent(location: String): Intent {
    val intent = Intent(Intent.ACTION_VIEW)
    val folder: Uri =
        when (location) {
            DEFAULT_BACKUP_LOCATION -> primaryFolder(DEFAULT_BACKUP_PATH)
            DEFAULT_LOG_LOCATION -> primaryFolder(DEFAULT_LOG_PATH)
            else -> {
                val tree = location.toUri()
                require(tree.scheme == "content" && DocumentsContract.isTreeUri(tree))
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                DocumentsContract.buildDocumentUriUsingTree(
                    tree,
                    DocumentsContract.getTreeDocumentId(tree),
                )
            }
        }
    return intent.setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR)
}
