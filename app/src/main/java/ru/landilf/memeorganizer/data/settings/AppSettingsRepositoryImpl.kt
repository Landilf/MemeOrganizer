package ru.landilf.memeorganizer.data.settings

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.AutomaticBackupPeriod
import ru.landilf.memeorganizer.domain.model.settings.BackupMode
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_PATH
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode
import ru.landilf.memeorganizer.domain.model.settings.UpdateCheckPeriod
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository

private val Context.appSettingsDataStore by preferencesDataStore("app_settings")

@Singleton
class AppSettingsRepositoryImpl
@Inject
constructor(@param:ApplicationContext private val context: Context) : AppSettingsRepository {
    override fun observeSettings(): Flow<AppSettings> =
        context.appSettingsDataStore.data.map { values ->
            AppSettings(
                deleteOriginals = values[DELETE_ORIGINALS] ?: false,
                trashDays = values[TRASH_DAYS] ?: 30,
                useTrash = values[USE_TRASH] ?: true,
                alternativeDropdownMenus = values[ALTERNATIVE_DROPDOWN_MENUS] ?: false,
                searchAsYouType = values[SEARCH_AS_YOU_TYPE] ?: false,
                expandableSortMenu = values[EXPANDABLE_SORT_MENU] ?: false,
                systemShareMenu = values[SYSTEM_SHARE_MENU] ?: false,
                themeMode =
                    values[THEME_MODE]?.let { name ->
                        ThemeMode.entries.firstOrNull { it.name == name }
                    } ?: ThemeMode.System,
                librarySort =
                    values[LIBRARY_SORT]?.let { name ->
                        LibrarySort.entries.firstOrNull { it.name == name }
                    } ?: LibrarySort.AddedAt,
                librarySortDirection =
                    values[LIBRARY_SORT_DIRECTION]?.let { name ->
                        SortDirection.entries.firstOrNull { it.name == name }
                    } ?: SortDirection.Descending,
                showRecentlyAddedAlbum = values[SHOW_RECENTLY_ADDED] ?: true,
                showRecentlyUsedAlbum = values[SHOW_RECENTLY_USED] ?: true,
                automaticUpdateChecksEnabled = values[AUTOMATIC_UPDATE_CHECKS_ENABLED] ?: true,
                updateCheckPeriod =
                    values[UPDATE_CHECK_PERIOD_DAYS]?.let { days ->
                        UpdateCheckPeriod.entries.firstOrNull { it.days == days.toLong() }
                    } ?: UpdateCheckPeriod.Weekly,
                developerModeEnabled = values[DEVELOPER_MODE_ENABLED] ?: false,
                indexingParallelism = (values[INDEXING_PARALLELISM] ?: 3).coerceIn(1, 7),
                videoOcrFpsQuarters = (values[VIDEO_OCR_FPS_QUARTERS] ?: 4).coerceIn(1, 10),
                backupCopies = values[BACKUP_COPIES] ?: 1,
                backupMode =
                    when {
                        values[AUTOMATIC_BACKUP_ENABLED] != true -> BackupMode.Manual
                        values[AFTER_CHANGES] == true -> BackupMode.Changes
                        else -> BackupMode.Scheduled
                    },
                offerBackupSetup =
                    values[AUTOMATIC_BACKUP_ENABLED] == null &&
                        values[AUTOMATIC_BACKUP_DIRECTORY_URI] == null,
                automaticBackupPeriod =
                    values[AUTOMATIC_BACKUP_PERIOD_DAYS]?.let { days ->
                        AutomaticBackupPeriod.entries.firstOrNull { it.days == days.toLong() }
                    } ?: AutomaticBackupPeriod.Weekly,
                logDirectoryUri = values[LOG_DIRECTORY_URI],
                logDirectoryName = values[LOG_DIRECTORY_NAME],
                automaticBackupDirectoryUri = values[AUTOMATIC_BACKUP_DIRECTORY_URI],
                automaticBackupDirectoryName = values[AUTOMATIC_BACKUP_DIRECTORY_NAME],
                automaticBackupLastSuccessAtMillis = values[AUTOMATIC_BACKUP_LAST_SUCCESS],
                automaticBackupLastError = values[AUTOMATIC_BACKUP_LAST_ERROR],
            )
        }

    override suspend fun setUseTrash(value: Boolean) {
        context.appSettingsDataStore.edit { it[USE_TRASH] = value }
    }

    override suspend fun setTrashDays(value: Int) {
        context.appSettingsDataStore.edit { it[TRASH_DAYS] = value }
    }

    override suspend fun setDeleteOriginals(value: Boolean) {
        context.appSettingsDataStore.edit { it[DELETE_ORIGINALS] = value }
    }

    override suspend fun setSearchAsYouType(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[SEARCH_AS_YOU_TYPE] = enabled }
    }

    override suspend fun setExpandableSortMenu(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[EXPANDABLE_SORT_MENU] = enabled }
    }

    override suspend fun setSystemShareMenu(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[SYSTEM_SHARE_MENU] = enabled }
    }

    override suspend fun setAlternativeDropdownMenus(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[ALTERNATIVE_DROPDOWN_MENUS] = enabled }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.appSettingsDataStore.edit { it[THEME_MODE] = mode.name }
    }

    override suspend fun setLibrarySort(sort: LibrarySort) {
        context.appSettingsDataStore.edit {
            it[LIBRARY_SORT] = sort.name
            it[LIBRARY_SORT_DIRECTION] = SortDirection.Descending.name
        }
    }

    override suspend fun setLibrarySortDirection(direction: SortDirection) {
        context.appSettingsDataStore.edit { it[LIBRARY_SORT_DIRECTION] = direction.name }
    }

    override suspend fun setRecentlyAddedAlbumVisible(visible: Boolean) {
        context.appSettingsDataStore.edit { it[SHOW_RECENTLY_ADDED] = visible }
    }

    override suspend fun setRecentlyUsedAlbumVisible(visible: Boolean) {
        context.appSettingsDataStore.edit { it[SHOW_RECENTLY_USED] = visible }
    }

    override suspend fun setAutomaticUpdateChecksEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[AUTOMATIC_UPDATE_CHECKS_ENABLED] = enabled }
    }

    override suspend fun setUpdateCheckPeriod(period: UpdateCheckPeriod) {
        context.appSettingsDataStore.edit { it[UPDATE_CHECK_PERIOD_DAYS] = period.days.toInt() }
    }

    override suspend fun setDeveloperModeEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[DEVELOPER_MODE_ENABLED] = enabled }
    }

    override suspend fun setIndexingParallelism(value: Int) {
        require(value in 1..7)
        context.appSettingsDataStore.edit { it[INDEXING_PARALLELISM] = value }
    }

    override suspend fun setVideoOcrFpsQuarters(value: Int) {
        require(value in 1..10)
        context.appSettingsDataStore.edit { it[VIDEO_OCR_FPS_QUARTERS] = value }
    }

    override suspend fun setBackupCopies(count: Int) {
        context.appSettingsDataStore.edit { it[BACKUP_COPIES] = count.coerceIn(1, 3) }
    }

    override suspend fun setBackupMode(mode: BackupMode) {
        context.appSettingsDataStore.edit {
            if (mode != BackupMode.Manual && it[AUTOMATIC_BACKUP_DIRECTORY_URI] == null) {
                check(android.os.Build.VERSION.SDK_INT >= 29)
                it[AUTOMATIC_BACKUP_DIRECTORY_URI] = DEFAULT_BACKUP_LOCATION
                it[AUTOMATIC_BACKUP_DIRECTORY_NAME] = DEFAULT_BACKUP_PATH
            }
            it[AUTOMATIC_BACKUP_ENABLED] = mode != BackupMode.Manual
            it[AFTER_CHANGES] = mode == BackupMode.Changes
        }
    }

    override suspend fun setAutomaticBackupPeriod(period: AutomaticBackupPeriod) {
        context.appSettingsDataStore.edit { it[AUTOMATIC_BACKUP_PERIOD_DAYS] = period.days.toInt() }
    }

    override suspend fun setLogDirectory(uri: String, name: String) {
        context.appSettingsDataStore.edit {
            it[LOG_DIRECTORY_URI] = uri
            it[LOG_DIRECTORY_NAME] = name
        }
    }

    override suspend fun setAutomaticBackupDirectory(uri: String, name: String?, enable: Boolean) {
        context.appSettingsDataStore.edit {
            it[AUTOMATIC_BACKUP_DIRECTORY_URI] = uri
            if (enable) {
                it[AUTOMATIC_BACKUP_ENABLED] = true
                it[AFTER_CHANGES] = true
            }
            it.remove(AUTOMATIC_BACKUP_LAST_SUCCESS)
            it.remove(AUTOMATIC_BACKUP_LAST_ERROR)
            if (name == null) it.remove(AUTOMATIC_BACKUP_DIRECTORY_NAME)
            else it[AUTOMATIC_BACKUP_DIRECTORY_NAME] = name
        }
    }

    override suspend fun recordAutomaticBackupSuccess(directory: String, atMillis: Long) {
        context.appSettingsDataStore.edit { it.recordBackupResult(directory, atMillis, null) }
    }

    override suspend fun recordAutomaticBackupError(directory: String, error: String) {
        context.appSettingsDataStore.edit { it.recordBackupResult(directory, null, error) }
    }

    private companion object {
        val DELETE_ORIGINALS = booleanPreferencesKey("delete_originals")
        val TRASH_DAYS = intPreferencesKey("trash_days")
        val USE_TRASH = booleanPreferencesKey("use_trash")
        val SEARCH_AS_YOU_TYPE = booleanPreferencesKey("search_as_you_type")
        val EXPANDABLE_SORT_MENU = booleanPreferencesKey("expandable_sort_menu")
        val SYSTEM_SHARE_MENU = booleanPreferencesKey("system_share_menu")
        val ALTERNATIVE_DROPDOWN_MENUS = booleanPreferencesKey("alternative_dropdown_menus")
        val LIBRARY_SORT = stringPreferencesKey("library_sort")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LIBRARY_SORT_DIRECTION = stringPreferencesKey("library_sort_direction")
        val SHOW_RECENTLY_ADDED = booleanPreferencesKey("show_recently_added_album")
        val SHOW_RECENTLY_USED = booleanPreferencesKey("show_recently_used_album")
        val AUTOMATIC_UPDATE_CHECKS_ENABLED =
            booleanPreferencesKey("automatic_update_checks_enabled")
        val UPDATE_CHECK_PERIOD_DAYS = intPreferencesKey("update_check_period_days")
        val DEVELOPER_MODE_ENABLED = booleanPreferencesKey("developer_mode_enabled")
        val INDEXING_PARALLELISM = intPreferencesKey("indexing_parallelism")
        val VIDEO_OCR_FPS_QUARTERS = intPreferencesKey("video_ocr_fps_quarters")
        val BACKUP_COPIES = intPreferencesKey("backup_copies")
        val AFTER_CHANGES = booleanPreferencesKey("backup_after_changes")
        val AUTOMATIC_BACKUP_ENABLED = booleanPreferencesKey("automatic_backup_enabled")
        val AUTOMATIC_BACKUP_PERIOD_DAYS = intPreferencesKey("automatic_backup_period_days")
        val LOG_DIRECTORY_URI = stringPreferencesKey("log_directory_uri")
        val LOG_DIRECTORY_NAME = stringPreferencesKey("log_directory_name")
        val AUTOMATIC_BACKUP_DIRECTORY_NAME =
            stringPreferencesKey("automatic_backup_directory_name")
    }
}

internal val AUTOMATIC_BACKUP_DIRECTORY_URI = stringPreferencesKey("automatic_backup_directory_uri")
internal val AUTOMATIC_BACKUP_LAST_SUCCESS = longPreferencesKey("automatic_backup_last_success")
internal val AUTOMATIC_BACKUP_LAST_ERROR = stringPreferencesKey("automatic_backup_last_error")

// Check the destination inside the same DataStore edit that records the outcome.
internal fun MutablePreferences.recordBackupResult(
    directory: String,
    successAt: Long?,
    error: String?,
) {
    if (this[AUTOMATIC_BACKUP_DIRECTORY_URI] != directory) return
    if (error != null) {
        this[AUTOMATIC_BACKUP_LAST_ERROR] = error
    } else {
        this[AUTOMATIC_BACKUP_LAST_SUCCESS] = requireNotNull(successAt)
        remove(AUTOMATIC_BACKUP_LAST_ERROR)
    }
}
