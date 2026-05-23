package com.foldersnap.app.data.repository

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.foldersnap.app.data.model.BrowserItem
import com.foldersnap.app.data.model.FolderNode
import com.foldersnap.app.data.model.PhotoItem
import com.foldersnap.app.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ProjectRepository(
    private val context: Context,
    private val metadataRepository: MetadataRepository = MetadataRepository(
        com.foldersnap.app.data.local.AppDatabase.getInstance(context).metadataDao()
    )
) {

    companion object {
        private const val BASE_RELATIVE_PATH = "Pictures/FolderSnap"
        private const val EMPTY_FOLDERS_PREFS = "empty_folders_prefs"
        private const val KEY_EMPTY_FOLDERS_SET = "empty_folders_set"
    }

    private val contentResolver: ContentResolver = context.contentResolver
    private val prefs = context.getSharedPreferences(EMPTY_FOLDERS_PREFS, Context.MODE_PRIVATE)

    /**
     * Gets all empty folders persisted in SharedPreferences.
     */
    private fun getEmptyFolders(): Set<String> {
        return prefs.getStringSet(KEY_EMPTY_FOLDERS_SET, emptySet()) ?: emptySet()
    }

    /**
     * Persists empty folders.
     */
    private fun saveEmptyFolders(folders: Set<String>) {
        prefs.edit().putStringSet(KEY_EMPTY_FOLDERS_SET, folders).apply()
    }

    /**
     * Adds an empty folder.
     * Path is relative to FolderSnap, e.g., "Personal/2011"
     */
    suspend fun createFolder(parentPath: String, folderName: String): Boolean = withContext(Dispatchers.IO) {
        val newFolderPath = FileUtils.appendPath(parentPath, folderName)
        val current = getEmptyFolders().toMutableSet()
        if (current.contains(newFolderPath)) return@withContext false
        
        current.add(newFolderPath)
        saveEmptyFolders(current)
        return@withContext true
    }

    /**
     * Scans MediaStore and empty folders to return subfolders and photos directly inside [relativePath].
     * [relativePath] is relative to FolderSnap, e.g. "" (root), "Personal", etc.
     */
    suspend fun getContents(relativePath: String): List<BrowserItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<BrowserItem>()
        val folderPathToMatch = relativePath.trim('/')

        // 1. Fetch all photos under FolderSnap
        val allPhotos = getAllPhotosInMediaStore()

        // 2. Parse direct sub-photos
        val directPhotos = allPhotos.filter { photo ->
            val photoSubPath = getSubPathFromRelativePath(photo.relativePath)
            photoSubPath == folderPathToMatch
        }
        result.addAll(directPhotos.map { BrowserItem.ImageItem(it) })

        // 3. Build virtual folder nodes
        // Map of subfolder relative path -> count of direct pictures & subfolders
        val subFoldersMap = mutableMapOf<String, SubFolderInfo>()

        // Analyze existing photos to find folders
        allPhotos.forEach { photo ->
            val photoSubPath = getSubPathFromRelativePath(photo.relativePath)
            if (photoSubPath.startsWith(folderPathToMatch) && photoSubPath != folderPathToMatch) {
                // This is a sub-item somewhere inside folderPathToMatch
                val relativeToFolder = if (folderPathToMatch.isEmpty()) {
                    photoSubPath
                } else {
                    photoSubPath.substring(folderPathToMatch.length + 1)
                }
                
                val segments = relativeToFolder.split('/')
                if (segments.isNotEmpty()) {
                    val directSubName = segments[0]
                    val fullSubPath = FileUtils.appendPath(folderPathToMatch, directSubName)
                    val info = subFoldersMap.getOrPut(fullSubPath) { SubFolderInfo(directSubName, fullSubPath) }
                    info.totalPhotos++
                    if (photoSubPath == fullSubPath) {
                        info.directPhotos++
                    }
                }
            }
        }

        // Merge empty folder paths
        val emptyFolders = getEmptyFolders()
        emptyFolders.forEach { emptyPath ->
            val cleanEmpty = emptyPath.trim('/')
            if (cleanEmpty.startsWith(folderPathToMatch) && cleanEmpty != folderPathToMatch) {
                val relativeToFolder = if (folderPathToMatch.isEmpty()) {
                    cleanEmpty
                } else {
                    cleanEmpty.substring(folderPathToMatch.length + 1)
                }
                val segments = relativeToFolder.split('/')
                if (segments.isNotEmpty()) {
                    val directSubName = segments[0]
                    val fullSubPath = FileUtils.appendPath(folderPathToMatch, directSubName)
                    subFoldersMap.getOrPut(fullSubPath) { SubFolderInfo(directSubName, fullSubPath) }
                }
            }
        }

        // Add subfolders to result
        subFoldersMap.values.forEach { info ->
            // Let's count direct subfolders inside this subfolder
            val directSubFoldersCount = countDirectSubfolders(info.relativePath, allPhotos, emptyFolders)
            
            result.add(
                BrowserItem.FolderItem(
                    FolderNode(
                        name = info.name,
                        relativePath = info.relativePath,
                        lastModified = 0, // In media store, folders don't have atomic timestamps easily, we can default or fetch from photos
                        photoCount = info.totalPhotos,
                        subFolderCount = directSubFoldersCount
                    )
                )
            )
        }

        return@withContext result
    }

    private fun countDirectSubfolders(
        parentPath: String,
        allPhotos: List<PhotoItem>,
        emptyFolders: Set<String>
    ): Int {
        val uniqueSubs = mutableSetOf<String>()
        val cleanParent = parentPath.trim('/')

        // Subfolders from existing photos
        allPhotos.forEach { photo ->
            val photoSubPath = getSubPathFromRelativePath(photo.relativePath)
            if (photoSubPath.startsWith(cleanParent) && photoSubPath != cleanParent) {
                val relative = photoSubPath.substring(cleanParent.length + 1)
                val direct = relative.split('/')[0]
                uniqueSubs.add(direct)
            }
        }

        // Subfolders from empty folder set
        emptyFolders.forEach { path ->
            val cleanPath = path.trim('/')
            if (cleanPath.startsWith(cleanParent) && cleanPath != cleanParent) {
                val relative = cleanPath.substring(cleanParent.length + 1)
                val direct = relative.split('/')[0]
                uniqueSubs.add(direct)
            }
        }

        return uniqueSubs.size
    }

    /**
     * Fetches all photos inside Pictures/FolderSnap from MediaStore
     */
    private suspend fun getAllPhotosInMediaStore(): List<PhotoItem> = withContext(Dispatchers.IO) {
        val photos = mutableListOf<PhotoItem>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.DATA
        )

        // Query Photos
        val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("$BASE_RELATIVE_PATH%")
        val sortOrder = "${MediaStore.Images.Media.DATE_TAKEN} DESC"

        contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            sortOrder
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val widthColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val pathColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
            val dataColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val displayName = cursor.getString(nameColumn)
                val size = cursor.getLong(sizeColumn)
                val width = cursor.getInt(widthColumn)
                val height = cursor.getInt(heightColumn)
                val dateTaken = cursor.getLong(dateColumn)
                val relativePath = cursor.getString(pathColumn)
                val absolutePath = cursor.getString(dataColumn)

                val uri = ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    id
                )

                photos.add(
                    PhotoItem(
                        uri = uri,
                        displayName = displayName,
                        size = size,
                        width = width,
                        height = height,
                        dateTaken = dateTaken,
                        relativePath = relativePath,
                        absolutePath = absolutePath
                    )
                )
            }
        }
        return@withContext photos
    }

    /**
     * Resolves a MediaStore relative path (e.g. "Pictures/FolderSnap/Personal/")
     * into FolderSnap inner subpath (e.g., "Personal")
     */
    fun getSubPathFromRelativePath(relPath: String): String {
        val clean = relPath.trim('/')
        if (clean == BASE_RELATIVE_PATH) return ""
        if (clean.startsWith(BASE_RELATIVE_PATH)) {
            return clean.substring(BASE_RELATIVE_PATH.length).trim('/')
        }
        return ""
    }

    /**
     * Converts a FolderSnap inner relative subpath (e.g. "Personal/2011")
     * into a MediaStore destination RELATIVE_PATH (e.g. "Pictures/FolderSnap/Personal/2011/")
     */
    fun getMediaStoreRelativePath(subPath: String): String {
        val clean = subPath.trim('/')
        return if (clean.isEmpty()) "$BASE_RELATIVE_PATH/" else "$BASE_RELATIVE_PATH/$clean/"
    }

    /**
     * Helper holder for virtual directories
     */
    private data class SubFolderInfo(
        val name: String,
        val relativePath: String,
        var directPhotos: Int = 0,
        var totalPhotos: Int = 0
    )

    /**
     * Renames an individual photo.
     * Keeps the folder prefix and file extension.
     */
    suspend fun renamePhoto(photo: PhotoItem, newCustomName: String): Boolean = withContext(Dispatchers.IO) {
        val cleanCustomName = newCustomName.trim()
        if (cleanCustomName.isEmpty()) return@withContext false

        val subPath = getSubPathFromRelativePath(photo.relativePath)
        val prefix = FileUtils.generateFilePrefix(subPath)
        val extension = photo.displayName.substringAfterLast('.', "jpg")
        val newDisplayName = "${prefix}_${cleanCustomName}.${extension}"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, newDisplayName)
        }

        try {
            val rowsUpdated = contentResolver.update(photo.uri, values, null, null)
            if (rowsUpdated > 0) {
                metadataRepository.renameKey(photo.displayName, newDisplayName)
                return@withContext true
            }
        } catch (e: Exception) {
            // Update failed
        }
        return@withContext false
    }
    /**
     * Deletes multiple photos.
     */
    suspend fun deletePhotos(uris: List<Uri>): Boolean = withContext(Dispatchers.IO) {
        var success = true
        val parentFoldersToCheck = mutableSetOf<String>()

        uris.forEach { uri ->
            try {
                val photo = getPhotoByUri(uri)
                if (photo != null) {
                    val subPath = getSubPathFromRelativePath(photo.relativePath)
                    if (subPath.isNotEmpty()) {
                        parentFoldersToCheck.add(subPath)
                    }
                    metadataRepository.deleteMetadata(photo.displayName)
                }
                contentResolver.delete(uri, null, null)
            } catch (e: Exception) {
                success = false
            }
        }

        // After deletion, check if any of these parent folders are now completely empty
        if (parentFoldersToCheck.isNotEmpty()) {
            try {
                val allRemainingPhotos = getAllPhotosInMediaStore()
                val currentEmptyFolders = getEmptyFolders().toMutableSet()
                var emptyFoldersChanged = false

                parentFoldersToCheck.forEach { folderPath ->
                    val cleanFolder = folderPath.trim('/')
                    // Check if there are any remaining photos inside this folder or its subfolders
                    val hasRemainingPhotos = allRemainingPhotos.any { photo ->
                        val photoSub = getSubPathFromRelativePath(photo.relativePath).trim('/')
                        photoSub == cleanFolder || photoSub.startsWith("$cleanFolder/")
                    }

                    // Check if there are any empty folders already registered inside this folder or its subfolders
                    val hasEmptySubfolders = currentEmptyFolders.any { emptyPath ->
                        val cleanEmpty = emptyPath.trim('/')
                        cleanEmpty == cleanFolder || cleanEmpty.startsWith("$cleanFolder/")
                    }

                    if (!hasRemainingPhotos && !hasEmptySubfolders) {
                        currentEmptyFolders.add(cleanFolder)
                        emptyFoldersChanged = true
                    }
                }

                if (emptyFoldersChanged) {
                    saveEmptyFolders(currentEmptyFolders)
                }
            } catch (e: Exception) {
                // Ignore
            }
        }

        return@withContext success
    }    /**
     * Deletes a folder recursively.
     * [folderRelativePath] is relative to FolderSnap, e.g. "Personal"
     */
    suspend fun deleteFolder(folderRelativePath: String): Boolean = withContext(Dispatchers.IO) {
        val targetPath = folderRelativePath.trim('/')
        if (targetPath.isEmpty()) return@withContext false // DO NOT DELETE ROOT

        // 1. Delete all images under this directory and subdirectories
        val mediaStorePath = getMediaStoreRelativePath(targetPath)
        val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("$mediaStorePath%")

        // Query to get displayNames before deletion to delete their metadata
        val projection = arrayOf(MediaStore.Images.Media.DISPLAY_NAME)
        try {
            contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(nameIndex)
                    metadataRepository.deleteMetadata(displayName)
                }
            }
        } catch (e: Exception) {
            // Ignore
        }
        
        try {
            contentResolver.delete(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                selection,
                selectionArgs
            )
        } catch (e: Exception) {
            // Log or ignore
        }

        // 2. Delete from empty folders list
        val current = getEmptyFolders().toMutableSet()
        val toRemove = current.filter { it.startsWith(targetPath) }
        current.removeAll(toRemove.toSet())
        saveEmptyFolders(current)

        return@withContext true
    }

    /**
     * Renames a folder.
     * Updates RELATIVE_PATH of all photos and updates their DISPLAY_NAME prefixes!
     */
    suspend fun renameFolder(oldRelativePath: String, newName: String): Boolean = withContext(Dispatchers.IO) {
        val oldPath = oldRelativePath.trim('/')
        if (oldPath.isEmpty()) return@withContext false
        
        val parentPath = FileUtils.getParentPath(oldPath)
        val newPath = FileUtils.appendPath(parentPath, newName)

        // 1. Update photos in MediaStore recursively
        val allPhotos = getAllPhotosInMediaStore()
        allPhotos.forEach { photo ->
            val photoSubPath = getSubPathFromRelativePath(photo.relativePath)
            if (photoSubPath.startsWith(oldPath)) {
                // Build new subpath
                val subRemaining = photoSubPath.substring(oldPath.length)
                val newSubPath = (newPath + subRemaining).trim('/')
                val newRelativePath = getMediaStoreRelativePath(newSubPath)

                // Rename DISPLAY_NAME to reflect folder rename
                // Old display name might be "Personal_2011_IMG_xxx.jpg"
                // New display name should be "Private_2011_IMG_xxx.jpg"
                val oldPrefix = FileUtils.generateFilePrefix(photoSubPath)
                val newPrefix = FileUtils.generateFilePrefix(newSubPath)
                val newDisplayName = if (photo.displayName.startsWith(oldPrefix)) {
                    photo.displayName.replaceFirst(oldPrefix, newPrefix)
                } else {
                    // Fallback to updating prefix safely
                    newPrefix + "_" + photo.displayName.substringAfter(oldPrefix + "_", photo.displayName)
                }

                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.RELATIVE_PATH, newRelativePath)
                    put(MediaStore.Images.Media.DISPLAY_NAME, newDisplayName)
                }
                
                try {
                    val rowsUpdated = contentResolver.update(photo.uri, values, null, null)
                    if (rowsUpdated > 0) {
                        metadataRepository.renameKey(photo.displayName, newDisplayName)
                    }
                } catch (e: Exception) {
                    // Update failed
                }
            }
        }

        // 2. Update empty folders set
        val current = getEmptyFolders().toMutableSet()
        val updated = current.map { path ->
            val cleanPath = path.trim('/')
            if (cleanPath.startsWith(oldPath)) {
                val remaining = cleanPath.substring(oldPath.length)
                (newPath + remaining).trim('/')
            } else {
                path
            }
        }.toSet()
        saveEmptyFolders(updated)

        return@withContext true
    }

    /**
     * Moves items (relative paths to folders or image URIs) into targetPath.
     */
    suspend fun moveItems(items: List<String>, targetPath: String): Boolean = withContext(Dispatchers.IO) {
        val targetRelativePath = targetPath.trim('/')
        var allSuccess = true

        items.forEach { item ->
            if (item.startsWith("content://")) {
                // Moving a photo
                val uri = Uri.parse(item)
                val photo = getPhotoByUri(uri)
                if (photo != null) {
                    val newMediaStorePath = getMediaStoreRelativePath(targetRelativePath)
                    
                    // Rename filename to new folder prefix
                    val newPrefix = FileUtils.generateFilePrefix(targetRelativePath)
                    val oldPrefix = FileUtils.generateFilePrefix(getSubPathFromRelativePath(photo.relativePath))
                    val newDisplayName = if (photo.displayName.startsWith(oldPrefix)) {
                        photo.displayName.replaceFirst(oldPrefix, newPrefix)
                    } else {
                        newPrefix + "_" + photo.displayName
                    }

                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.RELATIVE_PATH, newMediaStorePath)
                        put(MediaStore.Images.Media.DISPLAY_NAME, newDisplayName)
                    }

                    try {
                        val rowsUpdated = contentResolver.update(uri, values, null, null)
                        if (rowsUpdated > 0) {
                            metadataRepository.renameKey(photo.displayName, newDisplayName)
                        }
                        // If moved successfully, remove targetPath from empty folder set since it now contains a photo!
                        removeFolderFromEmptySet(targetRelativePath)
                    } catch (e: Exception) {
                        allSuccess = false
                    }
                }
            } else {
                // Moving a folder
                val folderPath = item.trim('/')
                if (folderPath.isNotEmpty() && folderPath != targetRelativePath) {
                    val folderName = folderPath.substringAfterLast('/')
                    val newFolderPath = FileUtils.appendPath(targetRelativePath, folderName)

                    // 1. Move all containing pictures recursively
                    val allPhotos = getAllPhotosInMediaStore()
                    allPhotos.forEach { photo ->
                        val photoSubPath = getSubPathFromRelativePath(photo.relativePath)
                        if (photoSubPath.startsWith(folderPath)) {
                            val remaining = photoSubPath.substring(folderPath.length)
                            val newSubPath = (newFolderPath + remaining).trim('/')
                            val newRelativePath = getMediaStoreRelativePath(newSubPath)

                            val oldPrefix = FileUtils.generateFilePrefix(photoSubPath)
                            val newPrefix = FileUtils.generateFilePrefix(newSubPath)
                            val newDisplayName = if (photo.displayName.startsWith(oldPrefix)) {
                                photo.displayName.replaceFirst(oldPrefix, newPrefix)
                            } else {
                                newPrefix + "_" + photo.displayName
                            }

                            val values = ContentValues().apply {
                                put(MediaStore.Images.Media.RELATIVE_PATH, newRelativePath)
                                put(MediaStore.Images.Media.DISPLAY_NAME, newDisplayName)
                            }

                            try {
                                val rowsUpdated = contentResolver.update(photo.uri, values, null, null)
                                if (rowsUpdated > 0) {
                                    metadataRepository.renameKey(photo.displayName, newDisplayName)
                                }
                                removeFolderFromEmptySet(newSubPath)
                            } catch (e: Exception) {
                                allSuccess = false
                            }
                        }
                    }

                    // 2. Move records in empty folders set
                    val current = getEmptyFolders().toMutableSet()
                    val toUpdate = current.filter { it.startsWith(folderPath) }
                    current.removeAll(toUpdate.toSet())
                    
                    toUpdate.forEach { path ->
                        val remaining = path.trim('/').substring(folderPath.length)
                        val newPath = (newFolderPath + remaining).trim('/')
                        current.add(newPath)
                    }
                    
                    // Add new empty folder parent just in case
                    current.add(newFolderPath)
                    saveEmptyFolders(current)
                }
            }
        }
        return@withContext allSuccess
    }

    private fun removeFolderFromEmptySet(folderPath: String) {
        val clean = folderPath.trim('/')
        val current = getEmptyFolders().toMutableSet()
        if (current.remove(clean)) {
            saveEmptyFolders(current)
        }
    }

    private fun getPhotoByUri(uri: Uri): PhotoItem? {
        val projection = arrayOf(
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.DATA
        )
        contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                return PhotoItem(
                    uri = uri,
                    displayName = cursor.getString(0),
                    size = cursor.getLong(1),
                    width = cursor.getInt(2),
                    height = cursor.getInt(3),
                    dateTaken = cursor.getLong(4),
                    relativePath = cursor.getString(5),
                    absolutePath = cursor.getString(6)
                )
            }
        }
        return null
    }

    /**
     * Generates folders tree model representing entire workspace directory layout.
     * Useful for MovePickerScreen.
     */
    suspend fun getFolderTree(): List<FolderNode> = withContext(Dispatchers.IO) {
        val folderList = mutableListOf<FolderNode>()
        val uniqueFolders = mutableSetOf<String>()

        // Gather from existing photos
        val allPhotos = getAllPhotosInMediaStore()
        allPhotos.forEach { photo ->
            val photoSubPath = getSubPathFromRelativePath(photo.relativePath)
            if (photoSubPath.isNotEmpty()) {
                uniqueFolders.add(photoSubPath)
                // Add all ancestors as well
                var parent = FileUtils.getParentPath(photoSubPath)
                while (parent.isNotEmpty()) {
                    uniqueFolders.add(parent)
                    parent = FileUtils.getParentPath(parent)
                }
            }
        }

        // Gather from empty folders
        val emptyFolders = getEmptyFolders()
        emptyFolders.forEach { path ->
            val cleanPath = path.trim('/')
            if (cleanPath.isNotEmpty()) {
                uniqueFolders.add(cleanPath)
                var parent = FileUtils.getParentPath(cleanPath)
                while (parent.isNotEmpty()) {
                    uniqueFolders.add(parent)
                    parent = FileUtils.getParentPath(parent)
                }
            }
        }

        uniqueFolders.sorted().forEach { path ->
            folderList.add(
                FolderNode(
                    name = path.substringAfterLast('/'),
                    relativePath = path
                )
            )
        }

        return@withContext folderList
    }

    /**
     * Gets all photos directly inside a folder, including subfolders, for the slide viewer.
     */
    suspend fun getPhotosInFolder(relativePath: String): List<PhotoItem> = withContext(Dispatchers.IO) {
        val all = getAllPhotosInMediaStore()
        val cleanFolder = relativePath.trim('/')
        
        return@withContext all.filter { photo ->
            val photoSub = getSubPathFromRelativePath(photo.relativePath)
            photoSub == cleanFolder
        }.sortedByDescending { it.dateTaken }
    }

    /**
     * Statistics for settings page.
     */
    suspend fun getStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val allPhotos = getAllPhotosInMediaStore()
        val totalSize = allPhotos.sumOf { it.size }
        
        val uniqueFolders = mutableSetOf<String>()
        allPhotos.forEach { photo ->
            val sub = getSubPathFromRelativePath(photo.relativePath)
            if (sub.isNotEmpty()) {
                uniqueFolders.add(sub)
                var parent = FileUtils.getParentPath(sub)
                while (parent.isNotEmpty()) {
                    uniqueFolders.add(parent)
                    parent = FileUtils.getParentPath(parent)
                }
            }
        }
        
        val empty = getEmptyFolders()
        empty.forEach { path ->
            val clean = path.trim('/')
            if (clean.isNotEmpty()) {
                uniqueFolders.add(clean)
                var parent = FileUtils.getParentPath(clean)
                while (parent.isNotEmpty()) {
                    uniqueFolders.add(parent)
                    parent = FileUtils.getParentPath(parent)
                }
            }
        }

        return@withContext StorageStats(
            totalSize = totalSize,
            photoCount = allPhotos.size,
            folderCount = uniqueFolders.size,
            basePath = "${context.getExternalFilesDir(null)?.parentFile?.parentFile?.parentFile?.parentFile?.absolutePath ?: ""}/Pictures/FolderSnap/"
        )
    }

    data class StorageStats(
        val totalSize: Long,
        val photoCount: Int,
        val folderCount: Int,
        val basePath: String
    )
}
