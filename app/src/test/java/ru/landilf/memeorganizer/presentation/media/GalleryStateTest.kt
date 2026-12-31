package ru.landilf.memeorganizer.presentation.media

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.PagerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryStateTest {
    private val gallery = GalleryState(PagerState { 2 }, LazyGridState(), LazyGridState())

    @Test
    fun coversStayCachedUntilRetry() = runTest {
        var calls = 0
        gallery.loadCovers {
            calls++
            error("unavailable")
        }
        assertTrue(gallery.albums?.isFailure == true)
        gallery.loadCovers {
            calls++
            emptyList()
        }
        assertEquals(1, calls)
        gallery.retryCovers()
        assertNull(gallery.albums)
        gallery.loadCovers {
            calls++
            emptyList()
        }
        gallery.loadCovers {
            calls++
            emptyList()
        }
        assertEquals(2, calls)
        assertTrue(gallery.albums?.isSuccess == true)
    }

    @Test
    fun cancelledLoadIsNotCachedAsFailure() = runTest {
        val failure =
            runCatching { gallery.loadCovers { throw CancellationException() } }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        assertNull(gallery.albums)
        gallery.loadCovers { emptyList() }
        assertTrue(gallery.albums?.isSuccess == true)
    }
}
