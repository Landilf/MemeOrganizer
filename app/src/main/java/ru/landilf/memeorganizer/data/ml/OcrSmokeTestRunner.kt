package ru.landilf.memeorganizer.data.ml

import android.graphics.BitmapFactory
import android.util.Base64
import java.io.File
import javax.inject.Inject
import org.json.JSONObject

sealed interface OcrSmokeTestResult {
    data object Unavailable : OcrSmokeTestResult

    data class Passed(val testCount: Int) : OcrSmokeTestResult
}

class OcrSmokeTestRunner @Inject constructor() {
    suspend fun run(modelPackage: TextModelPackage): OcrSmokeTestResult {
        if (modelPackage.components["ocr_det"] == null) return OcrSmokeTestResult.Unavailable
        val tests =
            JSONObject(File(modelPackage.modelFile.parentFile, "smoke_test_pack.json").readText())
                .optJSONArray("ocr_tests") ?: return OcrSmokeTestResult.Unavailable
        val engine = OnnxOcrEngine.open(modelPackage) ?: return OcrSmokeTestResult.Unavailable
        try {
            repeat(tests.length()) { index ->
                val test = tests.getJSONObject(index)
                when (test.optString("scope")) {
                    "chronological_track_accumulation" -> {
                        val input = test.getJSONArray("input_events")
                        val events =
                            (0 until input.length()).map { i ->
                                input.getJSONObject(i).let {
                                    OcrTrackEvent(
                                        it.getString("text"),
                                        (it.getDouble("t_start") * 1000).toLong(),
                                        it.getDouble("confidence").toFloat(),
                                    )
                                }
                            }
                        val actual =
                            ChronologicalTrackAccumulator(
                                    (test.getDouble("time_window_s") * 1000).toLong(),
                                    test.getDouble("fuzzy_threshold"),
                                )
                                .assemble(events)
                                .map { it.text }
                        val expected =
                            test.getJSONArray("expected_lines").let { array ->
                                (0 until array.length()).map { array.getString(it) }
                            }
                        require(actual == expected) {
                            "OCR tracking smoke test $index failed: $actual"
                        }
                    }
                    "spatial_line_clustering_merge" -> {
                        fun boxes(key: String): List<YoloTextBox> =
                            test.getJSONArray(key).let { array ->
                                (0 until array.length()).map { i ->
                                    array.getJSONObject(i).let {
                                        YoloTextBox(
                                            it.getDouble("x1").toFloat(),
                                            it.getDouble("y1").toFloat(),
                                            it.getDouble("x2").toFloat(),
                                            it.getDouble("y2").toFloat(),
                                            it.getDouble("score").toFloat(),
                                        )
                                    }
                                }
                            }
                        val config =
                            requireNotNull(modelPackage.components["ocr_det"]?.lineClustering)
                        require(
                            clusterTextLines(boxes("input_word_boxes"), config) ==
                                boxes("expected_merged_lines")
                        ) {
                            "OCR clustering smoke test $index failed"
                        }
                    }
                    else -> {
                        val bytes =
                            Base64.decode(test.getString("image_base64_png"), Base64.DEFAULT)
                        val bitmap =
                            requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                        val actual =
                            try {
                                engine.recognize(OcrImageLoader.fromBitmap(bitmap)).joinToString(
                                    " "
                                ) {
                                    it.text
                                }
                            } finally {
                                bitmap.recycle()
                            }
                        val expected = test.getString("expected_text")
                        require(actual == expected) {
                            "OCR smoke test $index failed. Expected: $expected; actual: $actual"
                        }
                    }
                }
            }
            return OcrSmokeTestResult.Passed(tests.length())
        } finally {
            engine.close()
        }
    }
}
