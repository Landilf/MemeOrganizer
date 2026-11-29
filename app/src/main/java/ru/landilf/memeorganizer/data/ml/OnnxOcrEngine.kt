package ru.landilf.memeorganizer.data.ml

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.domain.model.ml.OcrEngine
import ru.landilf.memeorganizer.domain.model.ml.OcrProfile

object OnnxOcrEngine {
    suspend fun open(modelPackage: TextModelPackage, profile: OcrProfile? = null): OcrEngine? =
        withContext(Dispatchers.IO) {
            val detector = modelPackage.components["ocr_det"] ?: return@withContext null
            val recognizer = modelPackage.components["ocr_rec"] ?: return@withContext null
            if (detector.architecture != "yolo11n-text") throw IncompatibleModelException()
            YoloOcrEngine.open(detector, recognizer, profile)
        }
}
