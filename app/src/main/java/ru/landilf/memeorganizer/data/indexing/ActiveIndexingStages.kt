package ru.landilf.memeorganizer.data.indexing

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class IndexingStage {
    Ocr,
    PreparingAudio,
    ExtractingAudio,
    RecognizingSpeech,
    IndexingText,
}

data class ActiveIndexingStage(
    val workerId: String,
    val memeId: Long,
    val fileName: String,
    val stage: IndexingStage,
    val startedAtMillis: Long,
)

@Singleton
class ActiveIndexingStages @Inject constructor() {
    private val mutableStages = MutableStateFlow<Map<String, ActiveIndexingStage>>(emptyMap())
    val stages = mutableStages.asStateFlow()

    fun set(workerId: String, memeId: Long, fileName: String, stage: IndexingStage) {
        val now = System.currentTimeMillis()
        mutableStages.update {
            val startedAt = it[workerId]?.startedAtMillis ?: now
            it + (workerId to ActiveIndexingStage(workerId, memeId, fileName, stage, startedAt))
        }
    }

    fun remove(workerId: String) {
        mutableStages.update { it - workerId }
    }
}
