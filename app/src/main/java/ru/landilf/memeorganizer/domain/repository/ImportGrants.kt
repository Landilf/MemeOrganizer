package ru.landilf.memeorganizer.domain.repository

fun interface ImportGrants {
    suspend fun retain(sources: Set<String>)
}
