package ru.landilf.memeorganizer.data.storage.entities.album

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "albums", indices = [Index(value = ["normalizedName"], unique = true)])
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val normalizedName: String,
    val createdAtMillis: Long,
    @ColumnInfo(defaultValue = "0") val hideFromHome: Boolean = false,
)
