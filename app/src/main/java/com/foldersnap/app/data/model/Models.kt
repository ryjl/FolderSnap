package com.foldersnap.app.data.model

import android.net.Uri
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "photo_metadata")
data class PhotoMetadata(
    @PrimaryKey
    val displayName: String,       // equals PhotoItem.displayName
    val tags: String = "",         // comma-separated tags, e.g., "tag1,tag2"
    val comment: String = "",
    val rating: Int = 0            // 0-5 stars, 0 = unrated
) {
    val tagList: List<String>
        get() = if (tags.isBlank()) {
            emptyList()
        } else {
            tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }

    companion object {
        fun fromTagList(displayName: String, tagList: List<String>, comment: String, rating: Int): PhotoMetadata {
            return PhotoMetadata(
                displayName = displayName,
                tags = tagList.filter { !it.contains(",") && it.isNotBlank() }.joinToString(","),
                comment = comment,
                rating = rating
            )
        }
    }
}

data class MetadataFilter(
    val activeTags: Set<String> = emptySet(),
    val minRating: Int = 0,
    val commentKeyword: String = ""
) {
    val isActive: Boolean
        get() = activeTags.isNotEmpty() || minRating > 0 || commentKeyword.isNotBlank()
}

data class FolderNode(
    val name: String,
    val relativePath: String, // E.g., "Personal/2022" (empty if root)
    val lastModified: Long = 0,
    val photoCount: Int = 0,
    val subFolderCount: Int = 0
)

data class PhotoItem(
    val uri: Uri,
    val displayName: String,
    val size: Long,
    val width: Int,
    val height: Int,
    val dateTaken: Long,
    val relativePath: String, // relative folder path, e.g., "Pictures/FolderSnap/Personal/2022/"
    val absolutePath: String
)

sealed class BrowserItem {
    data class FolderItem(val folder: FolderNode) : BrowserItem()
    data class ImageItem(val photo: PhotoItem) : BrowserItem()
}

enum class SortOption {
    NAME_ASC,
    NAME_DESC,
    DATE_NEWEST,
    DATE_OLDEST,
    SIZE_LARGEST,
    SIZE_SMALLEST
}

data class AppSettings(
    val defaultCamera: String = "BACK", // "BACK" or "FRONT"
    val showGrid: Boolean = false,
    val shutterSound: Boolean = true,
    val geotagging: Boolean = false,
    val themeMode: String = "SYSTEM", // "SYSTEM", "LIGHT", "DARK"
    val gridColumns: Int = 3,
    val defaultSort: SortOption = SortOption.DATE_NEWEST,
    val showFilename: Boolean = false,
    val deleteConfirmation: Boolean = true,
    val hapticFeedback: Boolean = true,
    val cameraResolution: String = "HIGH", // "HIGH" (HD resolution/maximize quality), "STANDARD" (SD/balanced/minimize latency)
    val cameraAspectRatio: String = "4_3" // "4_3" or "16_9"
)
