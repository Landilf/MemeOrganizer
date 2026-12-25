package ru.landilf.memeorganizer.domain.model.settings

enum class LibrarySort {
    AddedAt,
    UsageCount,
    MediaType,
}

enum class SortDirection {
    Descending,
    Ascending,
}

enum class ThemeMode {
    System,
    Light,
    Dark,
}

enum class AutomaticBackupPeriod(val days: Long) {
    Every3Days(3),
    Weekly(7),
    Every2Weeks(14),
}

enum class UpdateCheckPeriod(val days: Long) {
    Every3Days(3),
    Weekly(7),
    Every2Weeks(14),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val alternativeDropdownMenus: Boolean = false,
    val expandableSortMenu: Boolean = false,
    val librarySort: LibrarySort = LibrarySort.AddedAt,
    val librarySortDirection: SortDirection = SortDirection.Descending,
    val showRecentlyAddedAlbum: Boolean = true,
    val showRecentlyUsedAlbum: Boolean = true,
    val automaticUpdateChecksEnabled: Boolean = true,
    val updateCheckPeriod: UpdateCheckPeriod = UpdateCheckPeriod.Weekly,
    val developerModeEnabled: Boolean = false,
    val indexingParallelism: Int = 3,
    val videoOcrFpsQuarters: Int = 4,
    val automaticBackupEnabled: Boolean = false,
    val automaticBackupPeriod: AutomaticBackupPeriod = AutomaticBackupPeriod.Weekly,
    val automaticBackupDirectoryUri: String? = null,
    val automaticBackupDirectoryName: String? = null,
    val automaticBackupLastSuccessAtMillis: Long? = null,
    val automaticBackupLastError: String? = null,
)
