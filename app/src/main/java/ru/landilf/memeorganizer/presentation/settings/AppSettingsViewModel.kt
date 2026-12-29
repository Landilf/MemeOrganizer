package ru.landilf.memeorganizer.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode
import ru.landilf.memeorganizer.domain.model.settings.UpdateCheckPeriod
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository

@HiltViewModel
class AppSettingsViewModel @Inject constructor(private val repository: AppSettingsRepository) :
    ViewModel() {
    val settings =
        repository
            .observeSettings()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val loadedSettings: StateFlow<AppSettings?> =
        repository
            .observeSettings()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setUseTrash(value: Boolean) {
        viewModelScope.launch { repository.setUseTrash(value) }
    }

    fun setTrashDays(value: Int) {
        viewModelScope.launch { repository.setTrashDays(value) }
    }

    fun setDeleteOriginals(value: Boolean) {
        viewModelScope.launch { repository.setDeleteOriginals(value) }
    }

    fun setSearchAsYouType(enabled: Boolean) {
        viewModelScope.launch { repository.setSearchAsYouType(enabled) }
    }

    fun setExpandableSortMenu(enabled: Boolean) {
        viewModelScope.launch { repository.setExpandableSortMenu(enabled) }
    }

    fun setSystemShareMenu(enabled: Boolean) {
        viewModelScope.launch { repository.setSystemShareMenu(enabled) }
    }

    fun setAlternativeDropdownMenus(enabled: Boolean) {
        viewModelScope.launch { repository.setAlternativeDropdownMenus(enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setLibrarySort(sort: LibrarySort) {
        viewModelScope.launch { repository.setLibrarySort(sort) }
    }

    fun setLibrarySortDirection(direction: SortDirection) {
        viewModelScope.launch { repository.setLibrarySortDirection(direction) }
    }

    fun setRecentlyAddedAlbumVisible(visible: Boolean) {
        viewModelScope.launch { repository.setRecentlyAddedAlbumVisible(visible) }
    }

    fun setRecentlyUsedAlbumVisible(visible: Boolean) {
        viewModelScope.launch { repository.setRecentlyUsedAlbumVisible(visible) }
    }

    fun setAutomaticUpdateChecksEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setAutomaticUpdateChecksEnabled(enabled) }
    }

    fun setUpdateCheckPeriod(period: UpdateCheckPeriod) {
        viewModelScope.launch { repository.setUpdateCheckPeriod(period) }
    }

    fun enableDeveloperMode() {
        viewModelScope.launch { repository.setDeveloperModeEnabled(true) }
    }

    fun disableDeveloperMode() {
        viewModelScope.launch { repository.setDeveloperModeEnabled(false) }
    }
}
