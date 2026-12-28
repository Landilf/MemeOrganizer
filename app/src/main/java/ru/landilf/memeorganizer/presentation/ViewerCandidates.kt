package ru.landilf.memeorganizer.presentation

import ru.landilf.memeorganizer.domain.model.meme.Meme

internal class ViewerCandidates(private val ids: List<Long>) {
    // Ranks belong to the original impression even after a result has been deleted.
    private val ranks = buildMap<Long, Int> {
        ids.forEachIndexed { index, id -> put(id, index + 1) }
    }

    fun rankOf(id: Long): Int? = ranks[id]

    fun resolve(memes: List<Meme>): List<Meme> {
        if (ids.isEmpty()) return emptyList()
        val byId = memes.associateBy(Meme::id)
        return ids.mapNotNull(byId::get)
    }
}
