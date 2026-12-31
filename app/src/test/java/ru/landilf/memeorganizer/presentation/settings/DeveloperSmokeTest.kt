package ru.landilf.memeorganizer.presentation.settings

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import ru.landilf.memeorganizer.data.ml.AsrSmokeTestRunner
import ru.landilf.memeorganizer.data.ml.FusionSmokeTestRunner
import ru.landilf.memeorganizer.data.ml.OcrSmokeTestRunner
import ru.landilf.memeorganizer.data.ml.TextModelPackage

class DeveloperSmokeTest {
    private val tests =
        DeveloperModelTests(FusionSmokeTestRunner(), OcrSmokeTestRunner(), AsrSmokeTestRunner())
    private val textOnly =
        TextModelPackage(
            modelFile = File("unused.onnx"),
            tokenizerFile = File("unused.json"),
            dimension = 384,
            maxLength = 64,
            queryPrefix = "",
            passagePrefix = "",
            paddingTokenId = 1L,
            modelSha256 = "",
            denseWeight = 0.5f,
            bm25Weight = 0.5f,
            releaseTag = "fixture",
            components = emptyMap(),
        )

    @Test
    fun missingPackageAndMissingComponentsReportTheRelevantUnavailableStatus() = runTest {
        for (model in listOf(null, textOnly)) {
            assertEquals(DebugExportStatus.FusionTestUnavailable, tests.fusion.run(model))
            assertEquals(DebugExportStatus.OcrTestUnavailable, tests.ocr.run(model))
            assertEquals(DebugExportStatus.AsrTestUnavailable, tests.asr.run(model))
        }
    }

    @Test
    fun cancellationAndErrorsReachTheOperationHandler() = runTest {
        for (cause in listOf(CancellationException(), IllegalStateException())) {
            val test =
                DeveloperModelTest(
                    running = DebugExportStatus.TestingOcr,
                    success = DebugExportStatus.OcrTestSuccess,
                    unavailable = DebugExportStatus.OcrTestUnavailable,
                    failure = DebugExportStatus.OcrTestError,
                    failureEvent = "ocr.smoke_test.failed",
                ) {
                    throw cause
                }
            assertSame(cause, runCatching { test.run(textOnly) }.exceptionOrNull())
        }
    }
}
