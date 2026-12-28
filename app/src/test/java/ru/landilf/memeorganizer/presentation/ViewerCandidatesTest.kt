package ru.landilf.memeorganizer.presentation

import org.junit.Assert.*
import org.junit.Test
import ru.landilf.memeorganizer.fixtures.imageMeme

class ViewerCandidatesTest {
    @Test
    fun resolvesCurrentItemsInSearchOrderWithoutRenumberingAfterDeletion() {
        val candidates = ViewerCandidates(listOf(3L, 2L, 1L))
        val first = imageMeme(3)
        val last = imageMeme(1)
        assertEquals(listOf(first, last), candidates.resolve(listOf(last, imageMeme(4), first)))
        assertEquals(3, candidates.rankOf(last.id))
        assertNull(candidates.rankOf(4))
        assertEquals(listOf(last), candidates.resolve(listOf(last)))
    }

    @Test
    fun missingCandidatesDoNotExposeWholeLibrary() {
        assertTrue(ViewerCandidates(emptyList()).resolve(listOf(imageMeme())).isEmpty())
    }
}
