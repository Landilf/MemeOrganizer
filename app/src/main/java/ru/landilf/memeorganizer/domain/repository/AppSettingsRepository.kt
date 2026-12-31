package ru.landilf.memeorganizer.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.AutomaticBackupPeriod
import ru.landilf.memeorganizer.domain.model.settings.BackupMode
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode
import ru.landilf.memeorganizer.domain.model.settings.UpdateCheckPeriod

interface AppSettingsRepository {
    suspend fun setDeleteOriginals(value: Boolean)

    suspend fun setTrashDays(value: Int)

    suspend fun setUseTrash(value: Boolean)

    fun observeSettings(): Flow<AppSettings>

    suspend fun setSearchAsYouType(enabled: Boolean)

    suspend fun setExpandableSortMenu(enabled: Boolean)

    suspend fun setSystemShareMenu(enabled: Boolean)

    suspend fun setAlternativeDropdownMenus(enabled: Boolean)

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setLibrarySort(sort: LibrarySort)

    suspend fun setLibrarySortDirection(direction: SortDirection)

    suspend fun setRecentlyAddedAlbumVisible(visible: Boolean)

    suspend fun setRecentlyUsedAlbumVisible(visible: Boolean)

    suspend fun setAutomaticUpdateChecksEnabled(enabled: Boolean)

    suspend fun setUpdateCheckPeriod(period: UpdateCheckPeriod)

    suspend fun setDeveloperModeEnabled(enabled: Boolean)

    suspend fun setIndexingParallelism(value: Int)

    suspend fun setVideoOcrFpsQuarters(value: Int)

    suspend fun setBackupCopies(count: Int)

    suspend fun setBackupMode(mode: BackupMode)

    suspend fun setAutomaticBackupPeriod(period: AutomaticBackupPeriod)

    suspend fun setLogDirectory(uri: String, name: String)

    suspend fun setAutomaticBackupDirectory(uri: String, name: String?, enable: Boolean = false)

    suspend fun recordAutomaticBackupSuccess(directory: String, atMillis: Long)

    suspend fun recordAutomaticBackupError(directory: String, error: String)
}
