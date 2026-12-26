package com.example.localgallery

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Only user decisions are stored. Filename candidates are rebuilt from the media scan. */
@Entity(tableName = "photo_tag_overrides", primaryKeys = ["mediaPath", "tag"])
data class PhotoTagOverride(
    val mediaPath: String,
    val tag: String,
    val enabled: Boolean
)

@Dao
interface PhotoTagDao {
    @Query("SELECT * FROM photo_tag_overrides")
    suspend fun getAll(): List<PhotoTagOverride>

    // REPLACE assigns a new rowid on each manual addition. This also gives
    // existing installations a recent order without rewriting any records.
    @Query("SELECT tag FROM photo_tag_overrides WHERE enabled = 1 GROUP BY tag ORDER BY MAX(rowid) DESC")
    fun recentAdditions(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(value: PhotoTagOverride)

    @Query("DELETE FROM photo_tag_overrides WHERE mediaPath = :mediaPath AND tag = :tag")
    suspend fun delete(mediaPath: String, tag: String)
}
