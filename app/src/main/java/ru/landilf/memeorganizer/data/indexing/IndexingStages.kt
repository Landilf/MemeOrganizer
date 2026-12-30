package ru.landilf.memeorganizer.data.indexing

import ru.landilf.memeorganizer.data.ml.TextModelPackage
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.domain.model.ml.AsrIndexingMetrics
import ru.landilf.memeorganizer.domain.model.ml.IndexingProfile
import ru.landilf.memeorganizer.domain.model.ml.OcrProfile

internal suspend fun runIndexingStages(
    dependencies: MediaIndexingWorkerEntryPoint,
    meme: MemeEntity,
    previousRelease: String?,
    modelPackage: TextModelPackage,
    profile: IndexingProfile,
    setStage: (IndexingStage) -> Unit,
) {
    // Only annotation edits carry a previously completed release into pending work.
    if (previousRelease != modelPackage.releaseTag) {
        setStage(IndexingStage.Ocr)
        if (
            meme.mimeType.startsWith("image/") ||
                (meme.mimeType.startsWith("video/") &&
                    modelPackage.components["ocr_det"]?.architecture == "yolo11n-text")
        ) {
            profile.ocr = OcrProfile()
            dependencies
                .ocrMediaProcessor()
                .process(meme, modelPackage, requireNotNull(profile.ocr))
        } else {
            dependencies.ocrMediaProcessor().process(meme, modelPackage, OcrProfile())
        }
        profile.stage = "asr"
        if (meme.mimeType.startsWith("video/")) {
            setStage(IndexingStage.PreparingAudio)
            profile.asr = AsrIndexingMetrics(runtimeAvailable = false)
            dependencies
                .asrMediaProcessor()
                .process(meme, modelPackage, requireNotNull(profile.asr), setStage)
        }
    }
    profile.stage = "text_encode"
    setStage(IndexingStage.IndexingText)
    dependencies.searchRepository().indexMeme(meme.id, profile)
}
