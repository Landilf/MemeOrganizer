package ru.landilf.memeorganizer.data.ml

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import androidx.core.content.pm.PackageInfoCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.search.QueryEmbeddingCache
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

class InsufficientModelStorageException(
    val requiredBytes: Long,
    val availableBytes: Long
) : IOException("Insufficient storage for model package")

@Singleton
class LocalModelInstaller @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val queryCache: QueryEmbeddingCache
) {
    private val _modelAvailable = MutableStateFlow<Boolean?>(null)
    val modelAvailable = _modelAvailable.asStateFlow()
    private val _activeReleaseTag = MutableStateFlow<String?>(null)
    val activeReleaseTag = _activeReleaseTag.asStateFlow()
    private val directory get() = File(context.filesDir, "models/text")
    private val pointer get() = AtomicFile(File(directory, "active"))

    suspend fun activePackage(): TextModelPackage? = withContext(Dispatchers.IO) {
        if (!pointer.baseFile.isFile) {
            _modelAvailable.value = false
            _activeReleaseTag.value = null
            return@withContext null
        }
        val id = pointer.readFully().toString(Charsets.UTF_8)
        require(id.matches(Regex("[0-9a-f-]{36}")))
        try {
            TextModelPackage.load(File(directory, id)).also { model ->
                _modelAvailable.value = true
                _activeReleaseTag.value = model.releaseTag
                AppLogger.ml {
                    "model.active tag=${model.releaseTag} sha=${model.modelSha256.take(12)} " +
                        "dim=${model.dimension}"
                }
            }
        } catch (error: Exception) {
            _modelAvailable.value = false
            _activeReleaseTag.value = null
            AppLogger.ml { "model.active.invalid type=${error.javaClass.simpleName}" }
            null
        }
    }

    suspend fun install(uri: Uri): TextModelPackage = withContext(Dispatchers.IO) {
        val input =
            context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read archive")
        installArchive(input, expectedArchiveSha256 = null, expectedReleaseTag = null, expectedCompatibility = null, onArchiveReadFinished = {})
    }

    suspend fun installDownloaded(
        input: InputStream,
        expectedArchiveSha256: String,
        expectedReleaseTag: String,
        expectedCompatibility: ReleaseCompatibility? = null,
        onArchiveReadFinished: () -> Unit
    ): TextModelPackage = withContext(Dispatchers.IO) {
        installArchive(input, expectedArchiveSha256, expectedReleaseTag, expectedCompatibility, onArchiveReadFinished)
    }

    private suspend fun installArchive(
        input: InputStream,
        expectedArchiveSha256: String?,
        expectedReleaseTag: String?,
        expectedCompatibility: ReleaseCompatibility?,
        onArchiveReadFinished: () -> Unit
    ): TextModelPackage {
        AppLogger.ml { "model.install.start" }
        require(
            expectedArchiveSha256 == null ||
                expectedArchiveSha256.matches(Regex("[0-9a-fA-F]{64}"))
        ) { "Invalid archive SHA-256" }
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create model directory")
        val id = UUID.randomUUID().toString()
        val staged = File(directory, id)
        if (!staged.mkdir()) throw IOException("Cannot create model staging directory")
        var activated = false
        try {
            val seen = mutableSetOf<String>()
            var total = 0L
            val archiveDigest = expectedArchiveSha256?.let { MessageDigest.getInstance("SHA-256") }
            input.use { source ->
                val raw = archiveDigest?.let { DigestInputStream(source, it) } ?: source
                GZIPInputStream(raw.buffered()).use { gzip ->
                    TarArchiveInputStream(gzip).use { tar ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val entry = tar.nextEntry ?: break
                            if (entry.isDirectory) continue
                            require(entry.isFile && !entry.isSymbolicLink && !entry.isLink) {
                                "Unsupported archive entry"
                            }
                            val parts = entry.name.split('/')
                            require(
                                parts.size >= 2 &&
                                    PACKAGE_ROOT.matches(parts.first()) &&
                                    parts.none { it == ".." || it == "." || it.isEmpty() }
                            ) { "Invalid archive path" }
                            val relative = parts.drop(1).joinToString("/")
                            require(relative in SUPPORTED_FILES && seen.add(relative)) {
                                "Unsupported or repeated archive file"
                            }
                            require(entry.size in 0..MAX_FILE_BYTES) { "Archive file too large" }
                            total += entry.size
                            require(total <= MAX_PACKAGE_BYTES) { "Archive too large" }
                            ensureStorageFor(entry.size)
                            val output = File(staged, relative)
                            output.parentFile?.mkdirs()
                            output.outputStream().buffered().use { out ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val count = tar.read(buffer)
                                    if (count < 0) break
                                    out.write(buffer, 0, count)
                                }
                            }
                        }
                    }
                }
            }
            if (archiveDigest != null) {
                val actual = archiveDigest.digest().joinToString("") { "%02x".format(it) }
                require(
                    actual.equals(
                        expectedArchiveSha256,
                        ignoreCase = true
                    )
                ) { "Archive SHA-256 mismatch" }
            }
            onArchiveReadFinished()
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val appVersionCode = PackageInfoCompat.getLongVersionCode(packageInfo)
            val embeddedCompatibility = File(staged, "compatibility.json")
            val embedded = if (embeddedCompatibility.isFile) {
                val json = org.json.JSONObject(embeddedCompatibility.readText())
                val tag = expectedReleaseTag ?: json.getString("release_tag")
                ReleaseCompatibility.parse(json, tag, json.getString("asset_name"))
            } else null
            embedded?.requireSupported(appVersionCode)
            expectedCompatibility?.requireSupported(appVersionCode)
            if (embedded != null && expectedCompatibility != null) {
                require(embedded == expectedCompatibility) { "Embedded compatibility differs from release metadata" }
            }
            if (expectedReleaseTag != null) {
                val metadata = expectedCompatibility ?: throw MissingModelCompatibilityException()
                require(metadata.tag == expectedReleaseTag) { "Missing or unexpected compatibility release tag" }
                embeddedCompatibility.writeText(metadata.toJson().toString())
            }
            require(embedded != null || expectedCompatibility != null) { "Missing compatibility metadata" }
            val model = TextModelPackage.load(staged)
            require(expectedReleaseTag == null || model.releaseTag == expectedReleaseTag) {
                "Model release tag does not match the selected release"
            }
            currentCoroutineContext().ensureActive()
            val output = pointer.startWrite()
            try {
                output.write(id.toByteArray(Charsets.UTF_8)); pointer.finishWrite(output)
            } catch (e: Exception) {
                pointer.failWrite(output); throw e
            }
            activated = true
            _modelAvailable.value = true
            _activeReleaseTag.value = model.releaseTag
            try {
                queryCache.clear()
            } catch (error: Exception) {
                AppLogger.mlError(error) { "model.query_cache.clear_failed" }
            }
            removeInactivePackages(activeId = id)
            AppLogger.ml {
                "model.install.done tag=${model.releaseTag} sha=${
                    model.modelSha256.take(
                        12
                    )
                } dim=${model.dimension} components=${model.components.size}"
            }
            return model
        } finally {
            if (!activated) staged.deleteRecursively()
        }
    }

    private fun removeInactivePackages(activeId: String) {
        val packageId = Regex("[0-9a-f-]{36}")
        directory.listFiles()
            ?.filter { it.isDirectory && it.name != activeId && packageId.matches(it.name) }
            ?.forEach { oldPackage ->
                if (oldPackage.deleteRecursively()) AppLogger.ml { "model.cleanup.removed package=${oldPackage.name}" }
                else AppLogger.ml { "model.cleanup.failed package=${oldPackage.name}" }
            }
    }

    private fun ensureStorageFor(entrySize: Long) {
        val available = context.filesDir.usableSpace
        if (available - entrySize < MINIMUM_FREE_BYTES) {
            throw InsufficientModelStorageException(
                requiredBytes = entrySize + MINIMUM_FREE_BYTES,
                availableBytes = available
            )
        }
    }

    private companion object {
        const val MEBIBYTE = 1024L * 1024L
        const val MAX_FILE_BYTES = 512L * MEBIBYTE
        const val MAX_PACKAGE_BYTES = 1024L * MEBIBYTE
        const val MINIMUM_FREE_BYTES = 64L * MEBIBYTE

        val PACKAGE_ROOT = Regex("meme-organizer-mobile-v\\d+\\.\\d+\\.\\d+")
        val SUPPORTED_FILES = setOf(
            "preset_manifest.json",
            "compatibility.json",
            "text_encoder_int8.onnx",
            "smoke_test_pack.json",
            "README.md",
            "tokenizer/tokenizer.json",
            "tokenizer/tokenizer_config.json",
            "ocr/det.onnx",
            "ocr/inference.onnx",
            "ocr/dict.txt",
            "asr/model.int8.onnx",
            "asr/tokens.txt",
            "gated_attention_fusion.onnx"
        )
    }
}
