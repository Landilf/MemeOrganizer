package ru.landilf.memeorganizer.data.ml

import org.json.JSONArray
import org.json.JSONObject

internal fun modelTestManifest(hash: String, modelPath: String = "model.onnx"): String {
    val components = JSONArray()
    for (name in listOf("text_encoder", "ocr_det", "ocr_rec", "asr", "fusion")) {
        val tensor =
            JSONArray()
                .put(
                    JSONObject()
                        .put("name", "input")
                        .put("dtype", "float32")
                        .put("shape", JSONArray().put(1))
                )
        val preprocessing = JSONObject()
        if (name == "ocr_det") preprocessing.put("architecture", "yolo11n-text")
        components.put(
            JSONObject()
                .put("name", name)
                .put("path", modelPath)
                .put("sha256", hash)
                .put("runtime", if (name == "asr") "onnx-nemo-ctc" else "onnxruntime")
                .put("inputs", tensor)
                .put("outputs", tensor)
                .put("preprocessing", preprocessing)
        )
    }
    return JSONObject()
        .put("schema_version", "1.2.0")
        .put("component", "text_encoder")
        .put("model_file", modelPath)
        .put("embedding_dimension", 384)
        .put("max_sequence_length", 64)
        .put(
            "tokenizer",
            JSONObject()
                .put("recommended_asset", "tokenizer/tokenizer.json")
                .put("max_length", 64)
                .put("padding", "max_length")
                .put("truncation", true)
                .put("special_token_ids", JSONObject().put("pad", 1)),
        )
        .put("prefixes", JSONObject().put("query", "query: ").put("passage", "passage: "))
        .put("hybrid_scoring", JSONObject().put("dense_weight", 0.501).put("bm25_weight", 0.499))
        .put("provenance", JSONObject().put("onnx_sha256", hash))
        .put("components", components)
        .toString()
}

internal const val MODEL_TEST_COMPATIBILITY =
    """{"schema_version":"0.1.0","release_tag":"v0.1.0-mobile","asset_name":"meme-organizer-mobile-v0.1.0.tar.gz","min_app_version_code":1000,"max_app_version_code":null}"""
