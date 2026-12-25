package ru.landilf.memeorganizer.data.ml

import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelPackageValidationTest {
    @get:Rule val folder = TemporaryFolder()
    private val components = JSONObject()
    private val manifest =
        JSONObject(
            """{
            "schema_version":"1.0.0", "component":"text_encoder",
            "model_file":"text_encoder_int8.onnx", "embedding_dimension":384, "max_sequence_length":64,
            "tokenizer":{"recommended_asset":"tokenizer/tokenizer.json", "max_length":64,
                "padding":"max_length", "truncation":true, "special_token_ids":{"pad":1}},
            "prefixes":{"query":"query: ", "passage":"passage: "},
            "hybrid_scoring":{"dense_weight":0.5261, "bm25_weight":0.4739}
        }"""
        )

    private fun asset(path: String): String {
        val file = folder.root.resolve(path)
        requireNotNull(file.parentFile).mkdirs()
        file.writeText(path)
        return MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") {
            "%02x".format(it)
        }
    }

    @Before
    fun createPackage() {
        folder.newFile("compatibility.json").writeText("""{"release_tag":"v1.0.0-mobile"}""")
        val paths =
            mapOf(
                "text_encoder" to "text_encoder_int8.onnx",
                "ocr_det" to "ocr/det.onnx",
                "ocr_rec" to "ocr/inference.onnx",
                "asr" to "asr/model.int8.onnx",
                "fusion" to "gated_attention_fusion.onnx",
                "visual_encoder" to "visual_encoder_int8.onnx",
                "audio_encoder" to "audio_encoder_int8.onnx",
            )
        for ((name, path) in paths) {
            val runtime =
                when (name) {
                    "audio_encoder",
                    "visual_encoder" -> "onnx"
                    "asr" -> "onnx-nemo-ctc"
                    else -> "onnxruntime"
                }
            val tensors =
                if (runtime == "onnx") JSONArray()
                else JSONArray("""[{"name":"x","dtype":"float32","shape":["batch",384]}]""")
            components.put(
                name,
                JSONObject()
                    .put("name", name)
                    .put("path", path)
                    .put("runtime", runtime)
                    .put("sha256", asset(path))
                    .put("inputs", tensors)
                    .put("outputs", tensors)
                    .put("preprocessing", JSONObject()),
            )
        }
        val text = components.getJSONObject("text_encoder")
        manifest.put("provenance", JSONObject().put("onnx_sha256", text.getString("sha256")))
        val tokenizer = "tokenizer/tokenizer.json"
        text.put("auxiliary_files", JSONObject().put(tokenizer, asset(tokenizer)))
        components
            .getJSONObject("ocr_det")
            .getJSONObject("preprocessing")
            .put("architecture", "yolo11n-text")
            .put("conf_thresh", 0.4)
    }

    private fun load(): TextModelPackage {
        val entries = JSONArray()
        components.keys().forEach { entries.put(components.getJSONObject(it)) }
        manifest.put("components", entries)
        folder.root.resolve("preset_manifest.json").writeText(manifest.toString())
        return TextModelPackage.load(folder.root)
    }

    @Test
    fun loadsAllSevenComponentsAndDeclaredOcrThreshold() {
        val model = load()
        assertEquals(7, model.components.size)
        assertEquals(0.4f, model.components.getValue("ocr_det").confidenceThreshold)
        assertEquals(0.5261f, model.denseWeight, 0f)
        assertEquals("v1.0.0-mobile", model.releaseTag)
    }

    @Test
    fun missingAudioEncoderCannotSilentlyDowngradeThePackage() {
        components.remove("audio_encoder")
        assertThrows(IllegalArgumentException::class.java) { load() }
    }

    @Test
    fun emptyTensorSpecsAreRejectedForExecutableComponents() {
        components.getJSONObject("ocr_rec").put("inputs", JSONArray())
        assertThrows(IllegalArgumentException::class.java) { load() }
    }

    @Test
    fun rejectsWrongSpeechRuntime() {
        components.getJSONObject("asr").put("runtime", "onnxruntime")
        assertThrows(IllegalArgumentException::class.java) { load() }
    }

    @Test
    fun validHashCannotSubstituteAudioWeightsForVisualWeights() {
        val audio = components.getJSONObject("audio_encoder")
        components
            .getJSONObject("visual_encoder")
            .put("path", audio.getString("path"))
            .put("sha256", audio.getString("sha256"))
        assertThrows(IllegalArgumentException::class.java) { load() }
    }

    @Test
    fun rejectsChangedTokenizerEvenWhenModelWeightsAreIntact() {
        folder.root.resolve("tokenizer/tokenizer.json").appendText("changed")
        assertThrows(IllegalArgumentException::class.java) { load() }
    }

    @Test
    fun rejectsOutOfRangeDetectorConfidence() {
        val config = components.getJSONObject("ocr_det").getJSONObject("preprocessing")
        for (invalid in listOf(-0.1, 1.01)) {
            config.put("conf_thresh", invalid)
            assertThrows(IllegalArgumentException::class.java) { load() }
        }
    }

    @Test
    fun rejectsScoringWithNoActiveChannel() {
        manifest.getJSONObject("hybrid_scoring").put("dense_weight", 0).put("bm25_weight", 0)
        assertThrows(IllegalArgumentException::class.java) { load() }
    }
}
