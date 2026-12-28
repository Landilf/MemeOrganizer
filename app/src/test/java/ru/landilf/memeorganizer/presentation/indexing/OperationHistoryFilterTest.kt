package ru.landilf.memeorganizer.presentation.indexing

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.landilf.memeorganizer.data.update.UpdateHistoryEntry
import ru.landilf.memeorganizer.data.update.UpdateHistoryResult
import ru.landilf.memeorganizer.data.update.UpdateKind
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingRun

class OperationHistoryFilterTest {
    @Test
    fun filtersAndOrdersCompletedOperationsWithoutMixingIds() {
        val finished = MediaIndexingRun(1, 20, 1, 1, 0, 100, 30)
        val active = MediaIndexingRun(2, 40, 1, 0, 0, 0, null)
        val app = UpdateHistoryEntry(1, UpdateKind.App, "v2", 10, 15, UpdateHistoryResult.Success)
        val model =
            UpdateHistoryEntry(2, UpdateKind.Model, "v3", 30, 35, UpdateHistoryResult.Failed)
        val runs = listOf(active, finished)
        val updates = listOf(app, model)

        assertEquals(
            listOf(
                HistoryEntry.Update(model),
                HistoryEntry.Indexing(finished),
                HistoryEntry.Update(app),
            ),
            filterHistory(runs, updates, HistoryFilter.All),
        )
        assertEquals(
            listOf(HistoryEntry.Indexing(finished)),
            filterHistory(runs, updates, HistoryFilter.Indexing),
        )
        assertEquals(
            listOf(HistoryEntry.Update(model)),
            filterHistory(runs, updates, HistoryFilter.Model),
        )
        assertEquals(
            listOf(HistoryEntry.Update(app)),
            filterHistory(runs, updates, HistoryFilter.App),
        )
    }
}
