package com.foldersnap.app.data.repository

import com.foldersnap.app.data.local.MetadataDao
import com.foldersnap.app.data.model.MetadataFilter
import com.foldersnap.app.data.model.PhotoMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MetadataRepository(private val dao: MetadataDao) {

    suspend fun getMetadata(displayName: String): PhotoMetadata? = withContext(Dispatchers.IO) {
        dao.getByName(displayName)
    }

    suspend fun saveMetadata(metadata: PhotoMetadata) = withContext(Dispatchers.IO) {
        dao.upsert(metadata)
    }

    suspend fun deleteMetadata(displayName: String) = withContext(Dispatchers.IO) {
        dao.deleteByName(displayName)
    }

    suspend fun getAllTags(): Set<String> = withContext(Dispatchers.IO) {
        val tagStrings = dao.getAllTagStrings()
        val allTags = mutableSetOf<String>()
        for (tagStr in tagStrings) {
            val list = tagStr.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            allTags.addAll(list)
        }
        allTags.toSortedSet()
    }

    /**
     * Filters displayNames based on tags, rating and comment keyword.
     * Returns null if filter is inactive (no filter applied), or the set of matching displayNames.
     */
    suspend fun getFilteredDisplayNames(filter: MetadataFilter): Set<String>? = withContext(Dispatchers.IO) {
        if (!filter.isActive) return@withContext null

        // 1. Initial database filter by rating and comment keyword
        val candidates = dao.filter(filter.minRating, filter.commentKeyword)

        // 2. Filter candidate tags in Kotlin memory
        val result = candidates.filter { candidate ->
            if (filter.activeTags.isNotEmpty()) {
                val candidateTags = candidate.tagList.toSet()
                // Must contain ALL activeTags
                candidateTags.containsAll(filter.activeTags)
            } else {
                true
            }
        }.map { it.displayName }.toSet()

        result
    }

    /**
     * Renames the key of metadata when a file is moved or renamed.
     */
    suspend fun renameKey(oldName: String, newName: String) = withContext(Dispatchers.IO) {
        val oldRecord = dao.getByName(oldName)
        if (oldRecord != null) {
            dao.upsert(oldRecord.copy(displayName = newName))
            dao.deleteByName(oldName)
        }
    }

    /**
     * Exports all metadata to a formatted JSON string.
     */
    suspend fun exportToJson(): String = withContext(Dispatchers.IO) {
        val allRecords = dao.getAll()
        val root = JSONObject()
        root.put("version", 1)
        
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
        root.put("exportTime", sdf.format(Date()))

        val array = JSONArray()
        for (record in allRecords) {
            val item = JSONObject()
            item.put("displayName", record.displayName)
            item.put("comment", record.comment)
            item.put("rating", record.rating)

            val tagsArray = JSONArray()
            record.tagList.forEach { tagsArray.put(it) }
            item.put("tags", tagsArray)

            array.put(item)
        }
        root.put("metadata", array)
        
        root.toString(2) // 2-space indentation
    }

    /**
     * Imports metadata from a JSON string, returns count of imported/merged records.
     */
    suspend fun importFromJson(json: String): Int = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject(json)
            val array = root.optJSONArray("metadata") ?: return@withContext 0
            val listToImport = mutableListOf<PhotoMetadata>()

            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val displayName = item.optString("displayName", "")
                if (displayName.isEmpty()) continue

                val comment = item.optString("comment", "")
                val rating = item.optInt("rating", 0)

                val tagsArray = item.optJSONArray("tags")
                val tagsList = mutableListOf<String>()
                if (tagsArray != null) {
                    for (j in 0 until tagsArray.length()) {
                        val tag = tagsArray.optString(j, "").trim()
                        if (tag.isNotEmpty()) {
                            tagsList.add(tag)
                        }
                    }
                }

                val record = PhotoMetadata.fromTagList(
                    displayName = displayName,
                    tagList = tagsList,
                    comment = comment,
                    rating = rating
                )
                listToImport.add(record)
            }

            if (listToImport.isNotEmpty()) {
                dao.upsertAll(listToImport)
            }
            listToImport.size
        } catch (e: Exception) {
            e.printStackTrace()
            0
        }
    }
}
