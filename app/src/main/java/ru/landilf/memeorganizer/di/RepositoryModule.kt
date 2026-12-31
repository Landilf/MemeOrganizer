package ru.landilf.memeorganizer.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import ru.landilf.memeorganizer.data.backup.AutomaticBackupScheduler
import ru.landilf.memeorganizer.data.backup.LibraryBackupRepositoryImpl
import ru.landilf.memeorganizer.data.indexing.MediaIndexingRepositoryImpl
import ru.landilf.memeorganizer.data.media.AndroidImportGrants
import ru.landilf.memeorganizer.data.media.DeviceMedia
import ru.landilf.memeorganizer.data.settings.AppSettingsRepositoryImpl
import ru.landilf.memeorganizer.data.settings.ShareUsageStore
import ru.landilf.memeorganizer.data.storage.StorageManager
import ru.landilf.memeorganizer.data.storage.repository.AlbumRepositoryImpl
import ru.landilf.memeorganizer.data.storage.repository.MemeDetailsRepositoryImpl
import ru.landilf.memeorganizer.data.storage.repository.MemeExportRepositoryImpl
import ru.landilf.memeorganizer.data.storage.repository.MemeRepositoryImpl
import ru.landilf.memeorganizer.data.storage.repository.MemeSearchRepositoryImpl
import ru.landilf.memeorganizer.data.storage.repository.TrashRepositoryImpl
import ru.landilf.memeorganizer.data.thumbnail.MemeThumbnailRepositoryImpl
import ru.landilf.memeorganizer.domain.repository.AlbumRepository
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository
import ru.landilf.memeorganizer.domain.repository.ChangeBackupScheduler
import ru.landilf.memeorganizer.domain.repository.DeviceMediaRepository
import ru.landilf.memeorganizer.domain.repository.ImportGrants
import ru.landilf.memeorganizer.domain.repository.LibraryBackupRepository
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository
import ru.landilf.memeorganizer.domain.repository.MemeDetailsRepository
import ru.landilf.memeorganizer.domain.repository.MemeExportRepository
import ru.landilf.memeorganizer.domain.repository.MemeRepository
import ru.landilf.memeorganizer.domain.repository.MemeSearchRepository
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository
import ru.landilf.memeorganizer.domain.repository.ShareUsageRepository
import ru.landilf.memeorganizer.domain.repository.StorageRepository
import ru.landilf.memeorganizer.domain.repository.TrashRepository

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds internal abstract fun bindStorage(implementation: StorageManager): StorageRepository

    @Binds internal abstract fun bindImportGrants(implementation: AndroidImportGrants): ImportGrants

    @Binds internal abstract fun bindDeviceMedia(implementation: DeviceMedia): DeviceMediaRepository

    @Binds
    internal abstract fun bindTrashRepository(implementation: TrashRepositoryImpl): TrashRepository

    @Binds
    abstract fun bindChangeBackupScheduler(
        implementation: AutomaticBackupScheduler
    ): ChangeBackupScheduler

    @Binds
    @Singleton
    abstract fun bindMemeRepository(implementation: MemeRepositoryImpl): MemeRepository

    @Binds
    @Singleton
    abstract fun bindMemeDetailsRepository(
        implementation: MemeDetailsRepositoryImpl
    ): MemeDetailsRepository

    @Binds
    @Singleton
    abstract fun bindMemeSearchRepository(
        implementation: MemeSearchRepositoryImpl
    ): MemeSearchRepository

    @Binds
    @Singleton
    abstract fun bindAlbumRepository(implementation: AlbumRepositoryImpl): AlbumRepository

    @Binds
    @Singleton
    abstract fun bindShareUsageRepository(implementation: ShareUsageStore): ShareUsageRepository

    @Binds
    @Singleton
    abstract fun bindAppSettingsRepository(
        implementation: AppSettingsRepositoryImpl
    ): AppSettingsRepository

    @Binds
    @Singleton
    abstract fun bindLibraryBackupRepository(
        implementation: LibraryBackupRepositoryImpl
    ): LibraryBackupRepository

    @Binds
    @Singleton
    abstract fun bindMemeExportRepository(
        implementation: MemeExportRepositoryImpl
    ): MemeExportRepository

    @Binds
    @Singleton
    abstract fun bindMediaIndexingRepository(
        implementation: MediaIndexingRepositoryImpl
    ): MediaIndexingRepository

    @Binds
    @Singleton
    abstract fun bindMemeThumbnailRepository(
        implementation: MemeThumbnailRepositoryImpl
    ): MemeThumbnailRepository
}
