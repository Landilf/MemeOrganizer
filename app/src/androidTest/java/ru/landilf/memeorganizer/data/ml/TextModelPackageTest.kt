package ru.landilf.memeorganizer.data.ml

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.security.MessageDigest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextModelPackageTest {
    private lateinit var directory: File

    @Before
    fun setUp() {
        directory =
            kotlin.io.path
                .createTempDirectory(
                    ApplicationProvider.getApplicationContext<Context>().cacheDir.toPath(),
                    "model-test-",
                )
                .toFile()
        File(directory, "model.onnx").writeText("model")
        File(directory, "tokenizer").mkdirs()
        File(directory, "tokenizer/tokenizer.json").writeText("{}")
        File(directory, "compatibility.json").writeText(MODEL_TEST_COMPATIBILITY)
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    private fun writeManifest(modelPath: String = "model.onnx", hash: String = sha256()) {
        File(directory, "preset_manifest.json").writeText(modelTestManifest(hash, modelPath))
    }

    private fun sha256(): String =
        MessageDigest.getInstance("SHA-256").digest("model".toByteArray()).joinToString("") {
            "%02x".format(it)
        }

    @Test
    fun readsValidManifest() {
        writeManifest()
        val model = TextModelPackage.load(directory)
        assertEquals(384, model.dimension)
        assertEquals(64, model.maxLength)
        assertEquals("query: ", model.queryPrefix)
    }

    @Test
    fun rejectsIncorrectHashAndPathOutsidePackage() {
        writeManifest(hash = "0".repeat(64))
        assertThrows(IllegalArgumentException::class.java) { TextModelPackage.load(directory) }
        writeManifest(modelPath = "../outside.onnx")
        assertThrows(IllegalArgumentException::class.java) { TextModelPackage.load(directory) }
    }

    @Test
    fun rejectsMissingComponentsOrCompatibility() {
        writeManifest()
        val file = File(directory, "preset_manifest.json")
        val manifest = org.json.JSONObject(file.readText())
        manifest.put("components", org.json.JSONArray())
        file.writeText(manifest.toString())
        assertThrows(IllegalArgumentException::class.java) { TextModelPackage.load(directory) }
        writeManifest()
        File(directory, "compatibility.json").delete()
        assertThrows(java.io.FileNotFoundException::class.java) { TextModelPackage.load(directory) }
    }
}
