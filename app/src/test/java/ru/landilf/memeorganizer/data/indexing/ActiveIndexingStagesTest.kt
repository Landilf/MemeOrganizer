package ru.landilf.memeorganizer.data.indexing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveIndexingStagesTest {
    @Test
    fun stageTransitionPreservesWorkerStartAndPreviousSnapshot() {
        val active = ActiveIndexingStages()
        active.set("a", 9, "video.mp4", IndexingStage.Ocr)
        val initial = active.stages.value
        active.set("a", 9, "video.mp4", IndexingStage.RecognizingSpeech)
        val before = initial.getValue("a")
        assertEquals(IndexingStage.Ocr, before.stage)
        assertEquals(
            mapOf("a" to before.copy(stage = IndexingStage.RecognizingSpeech)),
            active.stages.value,
        )
    }

    @Test
    fun repeatedCleanupDoesNotRemoveAnotherAttemptForTheSameFile() {
        val active = ActiveIndexingStages()
        active.set("old", 9, "video.mp4", IndexingStage.Ocr)
        active.set("new", 9, "video.mp4", IndexingStage.PreparingAudio)
        val retry = active.stages.value.getValue("new")
        repeat(2) { active.remove("old") }
        assertEquals(mapOf("new" to retry), active.stages.value)
        active.remove("new")
        assertTrue(active.stages.value.isEmpty())
    }
}
