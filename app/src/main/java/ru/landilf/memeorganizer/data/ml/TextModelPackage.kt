package ru.landilf.memeorganizer.data.ml

import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

class IncompatibleModelException :
    IllegalArgumentException("Model is incompatible with this app version")

data class ModelPackageComponent(
    val name: String,
    val modelFile: File,
    val runtime: String,
    val auxiliaryFiles: Map<String, File>,
    val architecture: String? = null,
    val lineClustering: LineClustering? = null,
    val trackAccumulation: TrackAccumulation? = null,
    val confidenceThreshold: Float? = null,
)

data class TrackAccumulation(val windowMs: Long, val fuzzyThreshold: Double)

data class LineClustering(val yThresholdRatio: Float, val xGapMultiplier: Float)

data class TextModelPackage(
    val modelFile: File,
    val tokenizerFile: File,
    val dimension: Int,
    val maxLength: Int,
    val queryPrefix: String,
    val passagePrefix: String,
    val paddingTokenId: Long,
    val modelSha256: String,
    val denseWeight: Float,
    val bm25Weight: Float,
    val releaseTag: String,
    val components: Map<String, ModelPackageComponent>,
) {
    companion object {
        /** Validates an already extracted package. This does not extract untrusted archives. */
        fun load(directory: File): TextModelPackage {
            val root = directory.canonicalFile
            val manifest = JSONObject(File(root, "preset_manifest.json").readText())
            val schema = manifest.getString("schema_version")
            require(schema == "1.2.0" || schema == "1.0.0") { "Unsupported manifest version" }
            require(manifest.getString("component") == "text_encoder") { "Expected text encoder" }
            fun asset(path: String): File {
                val file = File(root, path).canonicalFile
                require(file.toPath().startsWith(root.toPath()) && file != root && file.isFile) {
                    "Invalid package file"
                }
                return file
            }

            val model = asset(manifest.getString("model_file"))
            val tokenizer = manifest.getJSONObject("tokenizer")
            val tokenizerFile = asset(tokenizer.getString("recommended_asset"))
            val expectedHash = manifest.getJSONObject("provenance").getString("onnx_sha256")
            val actualHash = verifyHash(model, expectedHash)
            val dimension = manifest.getInt("embedding_dimension")
            val maxLength = manifest.getInt("max_sequence_length")
            require(
                dimension in 1..8192 &&
                    maxLength in 1..4096 &&
                    tokenizer.getInt("max_length") == maxLength
            )
            require(
                tokenizer.getString("padding") == "max_length" && tokenizer.getBoolean("truncation")
            ) {
                "Unsupported tokenizer configuration"
            }
            val paddingTokenId = tokenizer.getJSONObject("special_token_ids").getLong("pad")
            require(paddingTokenId >= 0)
            val prefixes = manifest.getJSONObject("prefixes")
            val scoring = manifest.getJSONObject("hybrid_scoring")
            val denseWeight = scoring.getDouble("dense_weight").toFloat()
            val bm25Weight = scoring.getDouble("bm25_weight").toFloat()
            require(denseWeight >= 0f && bm25Weight >= 0f && denseWeight + bm25Weight > 0f) {
                "Invalid hybrid weights"
            }
            val metadata = JSONObject(File(root, "compatibility.json").readText())
            val releaseTag = metadata.getString("release_tag")
            require(RELEASE_TAG.matches(releaseTag)) { "Invalid release tag" }
            val components = loadComponents(manifest.getJSONArray("components"), schema, ::asset)
            components["ocr_det"]?.let { detector ->
                if (detector.architecture != "yolo11n-text") throw IncompatibleModelException()
            }
            components[TEXT_ENCODER_COMPONENT]?.let { component ->
                require(component.modelFile == model && component.runtime == ONNX_RUNTIME) {
                    "Invalid text encoder component"
                }
            }
            return TextModelPackage(
                model,
                tokenizerFile,
                dimension,
                maxLength,
                prefixes.getString("query"),
                prefixes.getString("passage"),
                paddingTokenId,
                actualHash,
                denseWeight,
                bm25Weight,
                releaseTag,
                components,
            )
        }

        private fun loadComponents(
            json: JSONArray,
            schema: String,
            asset: (String) -> File,
        ): Map<String, ModelPackageComponent> {
            val requiredComponents =
                if (schema == "1.0.0") BASE_COMPONENTS + EXTRA_ENCODERS.keys else BASE_COMPONENTS
            val components = buildMap {
                repeat(json.length()) { index ->
                    val component = json.getJSONObject(index)
                    val name = component.getString("name")
                    require(name in requiredComponents && name !in this) { "Unsupported component" }
                    val path = component.getString("path")
                    val extraEncoder = name in EXTRA_ENCODERS
                    if (extraEncoder)
                        require(path == EXTRA_ENCODERS[name]) { "Unexpected encoder file" }
                    val model = asset(path)
                    verifyHash(model, component.getString("sha256"))
                    val runtime = component.getString("runtime")
                    require(isSupportedRuntime(name, runtime)) { "Unsupported component runtime" }
                    // The two bundled encoders have no inference contract in schema 1.0.0.
                    val inputs = component.getJSONArray("inputs")
                    val outputs = component.getJSONArray("outputs")
                    if (!extraEncoder || inputs.length() != 0 || outputs.length() != 0) {
                        validateTensorSpecs(inputs)
                        validateTensorSpecs(outputs)
                    }
                    val preprocessing =
                        requireNotNull(component.optJSONObject("preprocessing")) {
                            "Missing component preprocessing"
                        }
                    val auxiliaryFiles =
                        component
                            .optJSONObject("auxiliary_files")
                            ?.let { files ->
                                buildMap {
                                    files.keys().forEach { path ->
                                        val file = asset(path)
                                        verifyHash(file, files.getString(path))
                                        put(path, file)
                                    }
                                }
                            }
                            .orEmpty()
                    val architecture =
                        preprocessing.optString("architecture").takeIf(String::isNotBlank)
                    val clustering =
                        preprocessing
                            .optJSONObject("line_clustering")
                            ?.takeIf { it.getBoolean("enabled") }
                            ?.let {
                                val y = 1f - it.getDouble("vertical_overlap_ratio").toFloat()
                                val x = it.getDouble("max_horizontal_gap_ratio").toFloat()
                                require(y.isFinite() && x.isFinite() && y > 0 && x > 0)
                                LineClustering(y, x)
                            }
                    val tracking =
                        preprocessing.optJSONObject("track_accumulation")?.let {
                            val window = it.getDouble("time_window_s")
                            val threshold = it.getDouble("fuzzy_threshold")
                            require(
                                window.isFinite() &&
                                    window > 0 &&
                                    window <= 60 &&
                                    threshold in 0.0..1.0
                            )
                            TrackAccumulation((window * 1000).toLong(), threshold)
                        }
                    val confidence =
                        if (name == "ocr_det" && schema == "1.0.0") {
                            preprocessing.getDouble("conf_thresh").toFloat().also {
                                require(it in 0f..1f)
                            }
                        } else null
                    put(
                        name,
                        ModelPackageComponent(
                            name,
                            model,
                            runtime,
                            auxiliaryFiles,
                            architecture,
                            clustering,
                            tracking,
                            confidence,
                        ),
                    )
                }
            }
            require(components.keys == requiredComponents) { "Incomplete multimodal package" }
            return components
        }

        private fun validateTensorSpecs(tensors: JSONArray) {
            require(tensors.length() > 0) { "Component tensors are missing" }
            repeat(tensors.length()) { index ->
                val tensor = tensors.getJSONObject(index)
                require(tensor.getString("name").isNotBlank()) { "Invalid tensor name" }
                require(tensor.getString("dtype") in SUPPORTED_DTYPES) { "Unsupported tensor type" }
                val shape = tensor.getJSONArray("shape")
                require(shape.length() > 0) { "Invalid tensor shape" }
                repeat(shape.length()) { dimensionIndex ->
                    val dimension = shape.get(dimensionIndex)
                    require(
                        (dimension is Number && dimension.toLong() > 0) ||
                            (dimension is String && dimension.matches(Regex("[a-z_][a-z0-9_]*")))
                    ) {
                        "Invalid tensor dimension"
                    }
                }
            }
        }

        private fun verifyHash(file: File, expectedHash: String): String {
            require(expectedHash.matches(Regex("[0-9a-fA-F]{64}"))) { "Invalid SHA-256" }
            val hash = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { stream ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    hash.update(buffer, 0, count)
                }
            }
            val actualHash = hash.digest().joinToString("") { "%02x".format(it) }
            require(actualHash.equals(expectedHash, ignoreCase = true)) {
                "Model SHA-256 mismatch: ${file.name}"
            }
            return actualHash
        }

        private fun isSupportedRuntime(component: String, runtime: String): Boolean =
            when (component) {
                in EXTRA_ENCODERS -> runtime == "onnx"
                ASR_COMPONENT -> runtime == "onnx-nemo-ctc"
                else -> runtime == ONNX_RUNTIME
            }

        private val RELEASE_TAG = Regex("v\\d+\\.\\d+\\.\\d+-mobile")
        private const val TEXT_ENCODER_COMPONENT = "text_encoder"
        private const val ASR_COMPONENT = "asr"
        private const val ONNX_RUNTIME = "onnxruntime"
        private val EXTRA_ENCODERS =
            mapOf(
                "visual_encoder" to "visual_encoder_int8.onnx",
                "audio_encoder" to "audio_encoder_int8.onnx",
            )
        private val BASE_COMPONENTS =
            setOf(TEXT_ENCODER_COMPONENT, "ocr_det", "ocr_rec", ASR_COMPONENT, "fusion")
        private val SUPPORTED_DTYPES = setOf("float32", "int64", "bool")
    }
}
