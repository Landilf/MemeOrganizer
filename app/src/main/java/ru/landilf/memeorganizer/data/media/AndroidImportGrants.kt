package ru.landilf.memeorganizer.data.media

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.repository.ImportGrants

internal class AndroidImportGrants @Inject constructor(@ApplicationContext context: Context) :
    ImportGrants {
    private val resolver = context.contentResolver
    // One instance per import ViewModel. Never release a grant that predates this draft.
    private val acquired = mutableSetOf<String>()

    override suspend fun retain(sources: Set<String>) {
        withContext(Dispatchers.IO) {
            val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
            for (source in acquired - sources) {
                currentCoroutineContext().ensureActive()
                attempt("release") {
                    resolver.releasePersistableUriPermission(source.toUri(), read)
                    acquired.remove(source)
                }
            }
            val pending = sources - acquired
            if (pending.isEmpty()) return@withContext
            val existing =
                attempt("list") {
                    resolver.persistedUriPermissions
                        .filter { it.isReadPermission }
                        .mapTo(hashSetOf()) { it.uri.toString() }
                } ?: return@withContext
            for (source in pending - existing) {
                currentCoroutineContext().ensureActive()
                attempt("take") {
                    resolver.takePersistableUriPermission(source.toUri(), read)
                    acquired.add(source)
                }
            }
        }
    }

    // Temporary access may still allow import when a provider refuses persistence.
    private inline fun <T> attempt(operation: String, block: () -> T): T? =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: RuntimeException) {
            AppLogger.app {
                "import.grant.failed operation=$operation type=${error.javaClass.simpleName}"
            }
            null
        }
}
