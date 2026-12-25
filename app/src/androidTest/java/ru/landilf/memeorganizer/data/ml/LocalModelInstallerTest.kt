package ru.landilf.memeorganizer.data.ml

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.GZIPOutputStream
import ru.landilf.memeorganizer.data.search.QueryEmbeddingCache

@RunWith(AndroidJUnit4::class)
class LocalModelInstallerTest {
    @Test
    fun installsValidPackageAndRejectsUnsafeArchive() = runBlocking {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val testDir = File(base.cacheDir, "installer-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : android.content.ContextWrapper(base) {
            override fun getFilesDir() = testDir
        }
        val installer = LocalModelInstaller(context, QueryEmbeddingCache(context))
        val hash = MessageDigest.getInstance("SHA-256").digest("model".toByteArray())
            .joinToString("") { "%02x".format(it) }
        val manifest = modelTestManifest(hash, "text_encoder_int8.onnx")

        fun archive(name: String, files: Map<String, String>): File {
            val archive = File(testDir, name)
            TarArchiveOutputStream(GZIPOutputStream(archive.outputStream())).use { tar ->
                files.forEach { (path, content) ->
                    val bytes = content.toByteArray()
                    tar.putArchiveEntry(TarArchiveEntry(path).apply { size = bytes.size.toLong() })
                    tar.write(bytes)
                    tar.closeArchiveEntry()
                }
            }
            return archive
        }
        try {
            val metadata = MODEL_TEST_COMPATIBILITY
            val modern = archive("modern.tgz", mapOf(
                "meme-organizer-mobile-v0.1.0/preset_manifest.json" to manifest,
                "meme-organizer-mobile-v0.1.0/compatibility.json" to metadata,
                "meme-organizer-mobile-v0.1.0/text_encoder_int8.onnx" to "model",
                "meme-organizer-mobile-v0.1.0/tokenizer/tokenizer.json" to "{}"
            ))
            val first = installer.install(Uri.fromFile(modern))
            assertSame(first, installer.activePackage())
            val restarted = LocalModelInstaller(context, QueryEmbeddingCache(context))
            assertFalse(requireNotNull(restarted.loadActivePackage()).cacheHit)
            assertTrue(requireNotNull(restarted.loadActivePackage()).cacheHit)
            assertEquals("v0.1.0-mobile", installer.activePackage()?.releaseTag)
            val withoutMetadata = archive("downloaded.tgz", mapOf(
                "meme-organizer-mobile-v0.1.0/preset_manifest.json" to manifest,
                "meme-organizer-mobile-v0.1.0/text_encoder_int8.onnx" to "model",
                "meme-organizer-mobile-v0.1.0/tokenizer/tokenizer.json" to "{}"
            ))
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { installer.install(Uri.fromFile(withoutMetadata)) }
            }
            assertEquals("v0.1.0-mobile", installer.activePackage()?.releaseTag)
            assertSame(first, installer.activePackage())
            val archiveHash = MessageDigest.getInstance("SHA-256").digest(withoutMetadata.readBytes())
                .joinToString("") { "%02x".format(it) }
            val spec = ReleaseCompatibility.parse(org.json.JSONObject(metadata), "v0.1.0-mobile", "meme-organizer-mobile-v0.1.0.tar.gz")
            val replacement = installer.installDownloaded(withoutMetadata.inputStream(), archiveHash, "v0.1.0-mobile", spec) {}
            assertEquals("v0.1.0-mobile", installer.activePackage()?.releaseTag)
            assertFalse(first.modelFile.exists())
            assertSame(replacement, installer.activePackage())
            assertEquals(replacement.modelFile, restarted.activePackage()?.modelFile)
            val incompatible = archive("incompatible.tgz", mapOf(
                "meme-organizer-mobile-v0.1.0/preset_manifest.json" to manifest,
                "meme-organizer-mobile-v0.1.0/compatibility.json" to metadata.replace("\"min_app_version_code\":1000", "\"min_app_version_code\":999999999"),
                "meme-organizer-mobile-v0.1.0/text_encoder_int8.onnx" to "model",
                "meme-organizer-mobile-v0.1.0/tokenizer/tokenizer.json" to "{}"
            ))
            assertThrows(IncompatibleModelException::class.java) {
                runBlocking { installer.install(Uri.fromFile(incompatible)) }
            }
            assertEquals("v0.1.0-mobile", installer.activePackage()?.releaseTag)
            val unsafe =
                archive("unsafe.tgz", mapOf("meme-organizer-mobile-v0.1.0/../../outside" to "bad"))
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking {
                    installer.install(
                        Uri.fromFile(
                            unsafe
                        )
                    )
                }
            }
            assertEquals(hash, installer.activePackage()?.modelSha256)
            val invalidRoot = archive("invalid-root.tgz", mapOf("meme-organizer-mobile-v3.1/preset_manifest.json" to manifest))
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { installer.install(Uri.fromFile(invalidRoot)) }
            }
            assertEquals(hash, installer.activePackage()?.modelSha256)
            assertSame(replacement, installer.activePackage())
            replacement.modelFile.appendText("corrupt")
            assertNull(installer.activePackage())
            assertEquals(false, installer.modelAvailable.value)
            assertNull(installer.activeReleaseTag.value)
            replacement.modelFile.writeText("model")
            assertFalse(requireNotNull(installer.loadActivePackage()).cacheHit)
            assertTrue(replacement.tokenizerFile.delete())
            assertNull(installer.activePackage())
        } finally {
            testDir.deleteRecursively()
        }
    }
}
