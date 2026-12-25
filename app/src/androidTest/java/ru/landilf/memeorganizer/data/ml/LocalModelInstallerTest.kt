package ru.landilf.memeorganizer.data.ml

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.search.QueryEmbeddingCache

@RunWith(AndroidJUnit4::class)
class LocalModelInstallerTest {
    private class Fixture {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val testDir = File(base.cacheDir, "installer-${UUID.randomUUID()}").apply { mkdirs() }
        val context: Context =
            object : android.content.ContextWrapper(base) {
                override fun getFilesDir() = testDir
            }
        val installer = LocalModelInstaller(context, QueryEmbeddingCache(context))
        val hash =
            MessageDigest.getInstance("SHA-256").digest("model".toByteArray()).joinToString("") {
                "%02x".format(it)
            }
        val manifest = modelTestManifest(hash, "text_encoder_int8.onnx")

        val metadata = MODEL_TEST_COMPATIBILITY
    }

    private fun withInstaller(block: suspend Fixture.(TextModelPackage) -> Unit) = runBlocking {
        val fixture = Fixture()
        try {
            with(fixture) {
                val modern =
                    testDir.archive(
                        "modern.tgz",
                        mapOf(
                            "meme-organizer-mobile-v0.1.0/preset_manifest.json" to manifest,
                            "meme-organizer-mobile-v0.1.0/compatibility.json" to metadata,
                            "meme-organizer-mobile-v0.1.0/text_encoder_int8.onnx" to "model",
                            "meme-organizer-mobile-v0.1.0/tokenizer/tokenizer.json" to "{}",
                        ),
                    )
                val first = installer.install(Uri.fromFile(modern))
                assertSame(first, installer.activePackage())
                block(first)
            }
        } finally {
            fixture.testDir.deleteRecursively()
        }
    }

    private fun File.archive(name: String, files: Map<String, String>): File {
        val archive = File(this, name)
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

    @Test
    fun cancelledOrCorruptDownloadKeepsActivePackageAndRemovesStaging() = withInstaller { first ->
        val root = "meme-organizer-mobile-v0.1.0"
        val archive =
            testDir.archive(
                "replacement.tgz",
                mapOf(
                    "$root/preset_manifest.json" to manifest,
                    "$root/compatibility.json" to metadata,
                    "$root/text_encoder_int8.onnx" to "model",
                    "$root/tokenizer/tokenizer.json" to "{}",
                ),
            )
        val archiveHash =
            MessageDigest.getInstance("SHA-256").digest(archive.readBytes()).joinToString("") {
                "%02x".format(it)
            }
        val compatibility =
            ReleaseCompatibility.parse(
                JSONObject(metadata),
                "v0.1.0-mobile",
                "meme-organizer-mobile-v0.1.0.tar.gz",
            )
        val models = File(testDir, "models/text")
        val before = requireNotNull(models.list()).toSet()

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                installer.installDownloaded(
                    archive.inputStream(),
                    "0".repeat(64),
                    "v0.1.0-mobile",
                    compatibility,
                ) {}
            }
        }
        assertSame(first, installer.activePackage())
        assertEquals(before, requireNotNull(models.list()).toSet())

        assertThrows(CancellationException::class.java) {
            runBlocking {
                installer.installDownloaded(
                    archive.inputStream(),
                    archiveHash,
                    "v0.1.0-mobile",
                    compatibility,
                ) {
                    throw CancellationException("cancelled")
                }
            }
        }
        assertSame(first, installer.activePackage())
        assertTrue(first.modelFile.isFile)
        assertEquals(before, requireNotNull(models.list()).toSet())
    }

    @Test
    fun incompatibleEmbeddedMetadataDoesNotReplaceInstalledModel() = withInstaller { first ->
        val root = "meme-organizer-mobile-v0.1.0"
        val differentMetadata = JSONObject(metadata).put("min_app_version_code", 1001).toString()
        val archive =
            testDir.archive(
                "different-metadata.tgz",
                mapOf(
                    "$root/preset_manifest.json" to manifest,
                    "$root/compatibility.json" to differentMetadata,
                    "$root/text_encoder_int8.onnx" to "model",
                    "$root/tokenizer/tokenizer.json" to "{}",
                ),
            )
        val archiveHash =
            MessageDigest.getInstance("SHA-256").digest(archive.readBytes()).joinToString("") {
                "%02x".format(it)
            }
        val compatibility =
            ReleaseCompatibility.parse(
                JSONObject(metadata),
                "v0.1.0-mobile",
                "meme-organizer-mobile-v0.1.0.tar.gz",
            )
        val models = File(testDir, "models/text")
        val before = requireNotNull(models.list()).toSet()
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                installer.installDownloaded(
                    archive.inputStream(),
                    archiveHash,
                    "v0.1.0-mobile",
                    compatibility,
                ) {}
            }
        }
        assertSame(first, installer.activePackage())
        assertTrue(first.modelFile.isFile)
        assertEquals(before, requireNotNull(models.list()).toSet())
    }

    @Test
    fun rejectsDamagedEncodersBeforeReplacingActivePackage() = withInstaller { first ->
        val root = "meme-organizer-mobile-v1.0.0"
        val newManifest = JSONObject(manifest).put("schema_version", "1.0.0")
        val components = newManifest.getJSONArray("components")
        components.getJSONObject(1).getJSONObject("preprocessing").put("conf_thresh", 0.4)
        val encoders = listOf("visual_encoder", "audio_encoder")
        for (name in encoders) {
            components.put(
                JSONObject()
                    .put("name", name)
                    .put("path", "${name}_int8.onnx")
                    .put("runtime", "onnx")
                    .put("sha256", hash)
                    .put("preprocessing", JSONObject())
                    .put("inputs", JSONArray())
                    .put("outputs", JSONArray())
            )
        }
        val newMetadata =
            JSONObject(metadata.replace("0.1.0", "1.0.0")).put("min_app_version_code", 1000000)
        val files =
            mapOf(
                "$root/preset_manifest.json" to newManifest.toString(),
                "$root/compatibility.json" to newMetadata.toString(),
                "$root/text_encoder_int8.onnx" to "model",
                "$root/tokenizer/tokenizer.json" to "{}",
                "$root/visual_encoder_int8.onnx" to "model",
                "$root/audio_encoder_int8.onnx" to "model",
            )
        for (name in encoders) {
            val damaged =
                testDir.archive("$name.tgz", files + ("$root/${name}_int8.onnx" to "corrupt"))
            val error =
                assertThrows(IllegalArgumentException::class.java) {
                    runBlocking { installer.install(Uri.fromFile(damaged)) }
                }
            assertTrue(error.message.orEmpty().contains("${name}_int8.onnx"))
            assertSame(first, installer.activePackage())
        }
        val updated = installer.install(Uri.fromFile(testDir.archive("v1.tgz", files)))
        assertEquals("v1.0.0-mobile", updated.releaseTag)
        assertEquals(7, updated.components.size)
        assertEquals(0.4f, updated.components.getValue("ocr_det").confidenceThreshold)
    }

    @Test
    fun installsValidPackageAndRejectsUnsafeArchive() = withInstaller { first ->
        val restarted = LocalModelInstaller(context, QueryEmbeddingCache(context))
        assertFalse(requireNotNull(restarted.loadActivePackage()).cacheHit)
        assertTrue(requireNotNull(restarted.loadActivePackage()).cacheHit)
        assertEquals("v0.1.0-mobile", installer.activePackage()?.releaseTag)
        val withoutMetadata =
            testDir.archive(
                "downloaded.tgz",
                mapOf(
                    "meme-organizer-mobile-v0.1.0/preset_manifest.json" to manifest,
                    "meme-organizer-mobile-v0.1.0/text_encoder_int8.onnx" to "model",
                    "meme-organizer-mobile-v0.1.0/tokenizer/tokenizer.json" to "{}",
                ),
            )
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { installer.install(Uri.fromFile(withoutMetadata)) }
        }
        assertEquals("v0.1.0-mobile", installer.activePackage()?.releaseTag)
        assertSame(first, installer.activePackage())
        val archiveHash =
            MessageDigest.getInstance("SHA-256").digest(withoutMetadata.readBytes()).joinToString(
                ""
            ) {
                "%02x".format(it)
            }
        val spec =
            ReleaseCompatibility.parse(
                org.json.JSONObject(metadata),
                "v0.1.0-mobile",
                "meme-organizer-mobile-v0.1.0.tar.gz",
            )
        val replacement =
            installer.installDownloaded(
                withoutMetadata.inputStream(),
                archiveHash,
                "v0.1.0-mobile",
                spec,
            ) {}
        assertEquals("v0.1.0-mobile", installer.activePackage()?.releaseTag)
        assertFalse(first.modelFile.exists())
        assertSame(replacement, installer.activePackage())
        assertEquals(replacement.modelFile, restarted.activePackage()?.modelFile)
        val incompatible =
            testDir.archive(
                "incompatible.tgz",
                mapOf(
                    "meme-organizer-mobile-v0.1.0/preset_manifest.json" to manifest,
                    "meme-organizer-mobile-v0.1.0/compatibility.json" to
                        metadata.replace(
                            "\"min_app_version_code\":1000",
                            "\"min_app_version_code\":999999999",
                        ),
                    "meme-organizer-mobile-v0.1.0/text_encoder_int8.onnx" to "model",
                    "meme-organizer-mobile-v0.1.0/tokenizer/tokenizer.json" to "{}",
                ),
            )
        assertThrows(IncompatibleModelException::class.java) {
            runBlocking { installer.install(Uri.fromFile(incompatible)) }
        }
        assertEquals("v0.1.0-mobile", installer.activePackage()?.releaseTag)
        val unsafe =
            testDir.archive(
                "unsafe.tgz",
                mapOf("meme-organizer-mobile-v0.1.0/../../outside" to "bad"),
            )
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { installer.install(Uri.fromFile(unsafe)) }
        }
        assertEquals(hash, installer.activePackage()?.modelSha256)
        val invalidRoot =
            testDir.archive(
                "invalid-root.tgz",
                mapOf("meme-organizer-mobile-v3.1/preset_manifest.json" to manifest),
            )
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
    }
}
