package com.foldersnap.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.foldersnap.app.data.model.PhotoMetadata

@Dao
interface MetadataDao {
    @Query("SELECT * FROM photo_metadata WHERE displayName = :name LIMIT 1")
    suspend fun getByName(name: String): PhotoMetadata?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(metadata: PhotoMetadata)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(list: List<PhotoMetadata>)

    @Query("DELETE FROM photo_metadata WHERE displayName = :name")
    suspend fun deleteByName(name: String)

    @Query("SELECT * FROM photo_metadata")
    suspend fun getAll(): List<PhotoMetadata>

    @Query("SELECT DISTINCT tags FROM photo_metadata WHERE tags != ''")
    suspend fun getAllTagStrings(): List<String>

    @Query("""
        SELECT * FROM photo_metadata 
        WHERE rating >= :minRating 
        AND (:commentKeyword = '' OR (comment IS NOT NULL AND comment LIKE '%' || :commentKeyword || '%'))
    """)
    suspend fun filter(minRating: Int, commentKeyword: String): List<PhotoMetadata>
}
