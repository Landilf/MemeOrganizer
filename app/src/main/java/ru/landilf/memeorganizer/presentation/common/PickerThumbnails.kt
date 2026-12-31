package ru.landilf.memeorganizer.presentation.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal const val MEDIA_GRID_COLUMNS = 3

// Round up so neighbouring cells with a one-pixel difference share cached previews.
internal fun pickerThumbnailSize(
    gridWidth: Int,
    spacing: Int,
    columns: Int = MEDIA_GRID_COLUMNS,
): Int {
    require(columns > 0)
    val available = gridWidth - (columns + 1) * spacing
    if (available <= 0) return 0
    val cell = (available + columns - 1) / columns
    return ((cell + 31) / 32 * 32).coerceAtMost(512)
}

internal class ThumbnailSlots {
    private val decoders = Semaphore(2)
    private val background = Semaphore(1)

    suspend fun <T> decode(prefetch: Boolean = false, block: suspend () -> T): T =
        if (prefetch) background.withPermit { decoders.withPermit { block() } }
        else decoders.withPermit { block() }
}

internal suspend fun <T> loadPickerPreview(system: suspend () -> T?, fallback: () -> T?): T? {
    try {
        system()?.let {
            return it
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        // Some providers cannot supply a thumbnail even when the original is readable.
    }
    currentCoroutineContext().ensureActive()
    return fallback()
}
