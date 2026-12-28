package ru.landilf.memeorganizer.core.logging

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.util.BitSet
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.landilf.memeorganizer.BuildConfig
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.storage.dao.ExtractedTextChunkDao
import ru.landilf.memeorganizer.data.storage.dao.LightLogDao
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity
import ru.landilf.memeorganizer.domain.model.ml.ExtractedTextSource

@Singleton
class DebugLogExporter
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val memeDao: MemeDao,
    private val extractedTextChunkDao: ExtractedTextChunkDao,
    private val lightLogDao: LightLogDao,
    private val lightLog: LightLogStore,
    private val installer: LocalModelInstaller,
) {
    suspend fun clearLogs() =
        withContext(Dispatchers.IO) {
            lightLog.clear()
            AppLogger.clearPersistedEvents()
        }

    suspend fun deleteCancelledExport(destination: Uri): Boolean =
        withContext(NonCancellable + Dispatchers.IO) {
            try {
                DocumentsContract.deleteDocument(context.contentResolver, destination)
            } catch (error: Exception) {
                AppLogger.app { "debug.export.cleanup_failed type=${error.javaClass.simpleName}" }
                false
            }
        }

    suspend fun exportLogs(destination: Uri) =
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(destination)?.buffered()?.use { output ->
                GZIPOutputStream(output).bufferedWriter().use { writer ->
                    writer.appendLine(header(containsMedia = false))
                    writeLightLogEvents(writer)
                }
            } ?: error("Cannot open export destination")
        }

    suspend fun exportFullBundle(destination: Uri) =
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(destination)?.buffered()?.use { output ->
                ZipOutputStream(output).use { zip ->
                    val exportHeader = header(containsMedia = true)
                    zip.writeLinesEntry("events.jsonl") { writer ->
                        writer.appendLine(exportHeader)
                        writeLightLogEvents(writer)
                    }
                    zip.writeFileEntry("technical_events.jsonl", eventsFile().takeIf { it.isFile })
                    zip.writeLibraryEntries(
                        memeDao.getAll(),
                        File(context.filesDir, "memes"),
                        extractedTextChunkDao::getForSource,
                    )
                }
            } ?: error("Cannot open export destination")
        }

    private suspend fun header(containsMedia: Boolean): String {
        val activityManager = context.getSystemService(android.app.ActivityManager::class.java)
        val memory = android.app.ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memory)
        val model = installer.activePackage()
        val deviceInfo =
            JSONObject()
                .put("manufacturer", android.os.Build.MANUFACTURER)
                .put("model", android.os.Build.MODEL)
                .put("device", android.os.Build.DEVICE)
                .put("android_release", android.os.Build.VERSION.RELEASE)
                .put("android_sdk", android.os.Build.VERSION.SDK_INT)
                .put("supported_abis", org.json.JSONArray(android.os.Build.SUPPORTED_ABIS))
                .put("cpu_cores", Runtime.getRuntime().availableProcessors())
                .put("total_ram_mb", memory.totalMem / (1024 * 1024))
                .put("memory_class_mb", activityManager.memoryClass)
                .put("available_storage_mb", context.filesDir.usableSpace / (1024 * 1024))
                .put("execution_provider", "CPU")
        return JSONObject()
            .put("schema_version", 1)
            .put("record_type", "export_header")
            .put("exported_at_ms", System.currentTimeMillis())
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("contains_media", containsMedia)
            .put("device_info", deviceInfo)
            .put(
                "model",
                JSONObject()
                    .put("release_tag", model?.releaseTag ?: JSONObject.NULL)
                    .put("onnx_sha256", model?.modelSha256 ?: JSONObject.NULL),
            )
            .put("logging_health", lightLog.healthJson())
            .toString()
    }

    private fun eventsFile() = File(context.filesDir, "debug/events.jsonl")

    private suspend fun writeLightLogEvents(writer: Appendable) {
        var afterId = 0L
        do {
            currentCoroutineContext().ensureActive()
            val events = lightLogDao.getAfterId(afterId, EXPORT_PAGE_SIZE)
            events.forEach { writer.appendLine(it.payloadJson) }
            afterId = events.lastOrNull()?.id ?: afterId
        } while (events.size == EXPORT_PAGE_SIZE)
    }
}

private const val EXPORT_PAGE_SIZE = 250

internal suspend fun ZipOutputStream.writeLibraryEntries(
    memes: List<MemeEntity>,
    mediaDir: File,
    readChunks: suspend (List<Long>, String) -> List<ExtractedTextChunkEntity>,
) {
    val context = currentCoroutineContext()
    for (source in listOf(ExtractedTextSource.Ocr, ExtractedTextSource.Asr)) {
        writeLinesEntry("${source.storageValue}_text.jsonl") { writer ->
            // Both queries order by meme ID, with timestamp and chunk ID breaking ties.
            for (page in memes.asSequence().chunked(EXPORT_PAGE_SIZE)) {
                context.ensureActive()
                val hashes = page.associate { it.id to it.contentHash }
                for (chunk in readChunks(hashes.keys.toList(), source.storageValue)) {
                    context.ensureActive()
                    writer.appendLine(chunk.exportLine(hashes.getValue(chunk.memeId)))
                }
            }
        }
    }

    // Metadata follows the media entries. Record what was copied without rechecking files.
    val included = BitSet(memes.size)
    val buffer = ByteArray(64 * 1024)
    memes.forEachIndexed { index, meme ->
        context.ensureActive()
        val media = File(mediaDir, meme.storedFileName)
        if (media.isFile) {
            writeFileEntry("media/${meme.contentHash}", media, buffer)
            included.set(index)
        }
    }
    writeLinesEntry("memes.jsonl") { writer ->
        memes.forEachIndexed { index, meme ->
            context.ensureActive()
            writer.appendLine(
                JSONObject()
                    .put("meme_id", meme.id)
                    .put("file_hash", meme.contentHash)
                    .put("file_name", meme.fileName)
                    .put("mime_type", meme.mimeType)
                    .put("included", included[index])
                    .toString()
            )
        }
    }
}

private suspend fun ZipOutputStream.writeLinesEntry(
    name: String,
    write: suspend (BufferedWriter) -> Unit,
) {
    putNextEntry(ZipEntry(name))
    try {
        val writer = BufferedWriter(OutputStreamWriter(this, Charsets.UTF_8))
        write(writer)
        writer.flush()
    } finally {
        closeEntry()
    }
}

private suspend fun ZipOutputStream.writeFileEntry(
    name: String,
    file: File?,
    buffer: ByteArray = ByteArray(64 * 1024),
) {
    putNextEntry(ZipEntry(name))
    try {
        if (file != null)
            file.inputStream().use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    write(buffer, 0, count)
                }
            }
    } finally {
        closeEntry()
    }
}

internal fun ExtractedTextChunkEntity.exportLine(fileHash: String): String =
    JSONObject()
        .put("file_hash", fileHash)
        .put("source", source)
        .put("timestamp_ms", timestampMs ?: JSONObject.NULL)
        .put("text", text)
        .put("model_release_tag", modelReleaseTag)
        .put("created_at_ms", createdAtMillis)
        .toString()
