package ru.landilf.memeorganizer.presentation.settings

import javax.inject.Inject
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.ml.AsrSmokeTestResult
import ru.landilf.memeorganizer.data.ml.AsrSmokeTestRunner
import ru.landilf.memeorganizer.data.ml.FusionSmokeTestResult
import ru.landilf.memeorganizer.data.ml.FusionSmokeTestRunner
import ru.landilf.memeorganizer.data.ml.OcrSmokeTestResult
import ru.landilf.memeorganizer.data.ml.OcrSmokeTestRunner
import ru.landilf.memeorganizer.data.ml.TextModelPackage

internal class DeveloperModelTest(
    val running: DebugExportStatus,
    private val success: DebugExportStatus,
    private val unavailable: DebugExportStatus,
    val failure: DebugExportStatus,
    val failureEvent: String,
    private val check: suspend (TextModelPackage) -> Boolean,
) {
    suspend fun run(model: TextModelPackage?): DebugExportStatus =
        if (model != null && check(model)) success else unavailable
}

class DeveloperModelTests
@Inject
constructor(
    fusionRunner: FusionSmokeTestRunner,
    ocrRunner: OcrSmokeTestRunner,
    asrRunner: AsrSmokeTestRunner,
) {
    internal val fusion =
        DeveloperModelTest(
            running = DebugExportStatus.TestingFusion,
            success = DebugExportStatus.FusionTestSuccess,
            unavailable = DebugExportStatus.FusionTestUnavailable,
            failure = DebugExportStatus.FusionTestError,
            failureEvent = "fusion.smoke_test.failed",
        ) { model ->
            when (val result = fusionRunner.run(model)) {
                is FusionSmokeTestResult.Passed -> {
                    AppLogger.ml { "fusion.smoke_test.passed count=${result.testCount}" }
                    true
                }
                FusionSmokeTestResult.Unavailable -> false
            }
        }

    internal val ocr =
        DeveloperModelTest(
            running = DebugExportStatus.TestingOcr,
            success = DebugExportStatus.OcrTestSuccess,
            unavailable = DebugExportStatus.OcrTestUnavailable,
            failure = DebugExportStatus.OcrTestError,
            failureEvent = "ocr.smoke_test.failed",
        ) { model ->
            ocrRunner.run(model) is OcrSmokeTestResult.Passed
        }

    internal val asr =
        DeveloperModelTest(
            running = DebugExportStatus.TestingAsr,
            success = DebugExportStatus.AsrTestSuccess,
            unavailable = DebugExportStatus.AsrTestUnavailable,
            failure = DebugExportStatus.AsrTestError,
            failureEvent = "asr.smoke_test.failed",
        ) { model ->
            asrRunner.run(model) is AsrSmokeTestResult.Passed
        }
}
