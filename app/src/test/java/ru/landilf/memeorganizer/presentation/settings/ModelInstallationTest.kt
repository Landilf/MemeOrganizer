package ru.landilf.memeorganizer.presentation.settings

import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.landilf.memeorganizer.data.ml.IncompatibleModelException
import ru.landilf.memeorganizer.data.ml.InsufficientModelStorageException
import ru.landilf.memeorganizer.data.ml.ModelDownloadNetworkException
import ru.landilf.memeorganizer.data.ml.ModelUpdateOfflineException
import ru.landilf.memeorganizer.data.update.GitHubHttpException

class ModelInstallationTest {
    @Test
    fun interruptedDownloadsCanRetryTheSameRelease() {
        val offline = ModelUpdateOfflineException().installFailure()
        val network = ModelDownloadNetworkException(IOException("connection lost")).installFailure()
        assertEquals(ModelUpdateNotice.Offline, offline.notice)
        assertEquals(ModelUpdateNotice.NetworkError, network.notice)
        assertTrue(offline.notice.canRetry)
        assertTrue(network.notice.canRetry)
        assertTrue(network.errorDetails.orEmpty().contains("connection lost"))
    }

    @Test
    fun httpStatusIsPreservedButRateLimitsDoNotOfferImmediateDownload() {
        val unavailable = GitHubHttpException(503, false, null).installFailure()
        assertEquals(503, unavailable.httpStatus)
        assertEquals(ModelUpdateNotice.HttpError, unavailable.notice)
        assertTrue(unavailable.notice.canRetry)

        val limited = GitHubHttpException(403, true, null)
        assertEquals(ModelUpdateNotice.RateLimited, limited.modelCheckNotice())
        assertEquals(ModelUpdateNotice.RateLimited, limited.installFailure().notice)
        assertFalse(limited.installFailure().notice.canRetry)
    }

    @Test
    fun storageAndPackageErrorsRequireUserAction() {
        val cases =
            listOf(
                InsufficientModelStorageException(100, 50) to ModelUpdateNotice.InsufficientStorage,
                IncompatibleModelException() to ModelUpdateNotice.Incompatible,
                IOException("invalid archive") to ModelUpdateNotice.Error,
            )
        for ((error, expected) in cases) {
            val result = error.installFailure()
            assertEquals(expected, result.notice)
            assertFalse(result.notice.canRetry)
        }
    }

    @Test
    fun cancellationIsPropagatedInsteadOfReportedAsFailure() {
        val cancelled = CancellationException("cancelled")
        val thrown = assertThrows(CancellationException::class.java) { cancelled.installFailure() }
        assertSame(cancelled, thrown)
    }
}
