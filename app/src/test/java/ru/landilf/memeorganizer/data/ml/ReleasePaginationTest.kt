package ru.landilf.memeorganizer.data.ml

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class ReleasePaginationTest {
    @Test
    fun collectsEveryPageUntilEmptyEvenWhenAPageIsShort() = runBlocking {
        val requested = mutableListOf<Int>()
        val results = collectReleasePages { page ->
            requested += page
            when (page) {
                1 -> listOf("v2")
                2 -> listOf("v3", "v1")
                else -> emptyList()
            }
        }
        assertEquals(listOf("v2", "v3", "v1"), results)
        assertEquals(listOf(1, 2, 3), requested)
    }

    @Test
    fun propagatesPageFailuresInsteadOfReturningIncompleteResults() {
        assertThrows(IOException::class.java) {
            runBlocking {
                collectReleasePages { page ->
                    if (page == 1) listOf("v1") else throw IOException("Failed to fetch releases")
                }
            }
        }
    }
}
