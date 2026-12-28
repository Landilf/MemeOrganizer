package ru.landilf.memeorganizer.domain.usecase.meme

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.meme.MemeDetails
import ru.landilf.memeorganizer.domain.model.meme.MemeTextRules
import ru.landilf.memeorganizer.domain.repository.MemeDetailsRepository

class SaveMemeDetailsUseCaseTest {
    private val writes = mutableListOf<Pair<Long, MemeDetails>>()
    private val save =
        SaveMemeDetailsUseCase(
            object : MemeDetailsRepository {
                override suspend fun save(memeId: Long, details: MemeDetails) {
                    writes.add(memeId to details)
                }

                override fun observeTags() = error("Unexpected observation")

                override suspend fun load(memeId: Long) = error("Unexpected load")

                override suspend fun setFavorite(memeId: Long, isFavorite: Boolean) =
                    error("Unexpected favorite change")

                override suspend fun markUsed(memeId: Long) = error("Unexpected usage change")

                override suspend fun delete(memeIds: Set<Long>, toTrash: Boolean) =
                    error("Unexpected deletion")
            }
        )

    @Test
    fun trimsTagsWithoutChangingCaseOrderOrDescription() = runTest {
        val description = "  первая строка\nВторая  "
        save(17, MemeDetails(description, listOf(" Кот ", "\tGIF")))
        assertEquals(listOf(17L to MemeDetails(description, listOf("Кот", "GIF"))), writes)
    }

    @Test
    fun acceptsExactLimitsAfterTrimmingAndAllowsClearing() = runTest {
        val description = "а".repeat(MemeTextRules.MAX_DESCRIPTION_LENGTH)
        val tag = "б".repeat(MemeTextRules.MAX_TAG_LENGTH)
        save(8, MemeDetails(description, listOf(" $tag ")))
        val empty = MemeDetails("", emptyList())
        save(8, empty)
        assertEquals(listOf(8L to MemeDetails(description, listOf(tag)), 8L to empty), writes)
    }

    @Test
    fun invalidEditsNeverReachStorage() = runTest {
        val invalid =
            listOf(
                MemeDetails("а".repeat(MemeTextRules.MAX_DESCRIPTION_LENGTH + 1), emptyList()),
                MemeDetails("", listOf("а".repeat(MemeTextRules.MAX_TAG_LENGTH + 1))),
                MemeDetails("", listOf("Кот", " кот ")),
                MemeDetails("", listOf("мем", " \t")),
            )
        for (details in invalid) {
            assertTrue(
                runCatching { save(1, details) }.exceptionOrNull() is IllegalArgumentException
            )
        }
        assertTrue(writes.isEmpty())
    }
}
