package com.foldersnap.app.util

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FileUtils {

    private val illegalCharacters = CharArray(9).apply {
        this[0] = '/'
        this[1] = '\\'
        this[2] = ':'
        this[3] = '*'
        this[4] = '?'
        this[5] = '"'
        this[6] = '<'
        this[7] = '>'
        this[8] = '|'
    }

    /**
     * Checks if a folder name contains illegal characters or path traversal elements.
     */
    fun isValidFolderName(name: String): Boolean {
        if (name.isBlank()) return false
        if (name == "." || name == "..") return false
        for (char in illegalCharacters) {
            if (name.contains(char)) return false
        }
        return true
    }

    /**
     * Sanitizes a folder name by replacing illegal characters.
     */
    fun sanitizeFolderName(name: String): String {
        var sanitized = name.trim()
        for (char in illegalCharacters) {
            sanitized = sanitized.replace(char, '_')
        }
        sanitized = sanitized.replace("..", "_")
        return if (sanitized.isEmpty()) "Unnamed_Folder" else sanitized
    }

    /**
     * Formats bytes into human-readable size (e.g. 2.45 MB)
     */
    fun formatFileSize(sizeInBytes: Long): String {
        if (sizeInBytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (Math.log10(sizeInBytes.toDouble()) / Math.log10(1024.0)).toInt()
        return DecimalFormat("#,##0.##")
            .format(sizeInBytes / Math.pow(1024.0, digitGroups.toDouble())) + " " + units[digitGroups]
    }

    /**
     * Formats taking date timestamp to human readable format
     */
    fun formatDate(timestamp: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    /**
     * Generates standard file name prefix by combining all parent directories.
     * E.g. relativePath = "个人信息/2011年" -> prefix = "个人信息_2011年"
     */
    fun generateFilePrefix(relativePath: String): String {
        if (relativePath.isBlank()) return "Root"
        // Replace slash with underscore to avoid folder creation inside name
        return relativePath.replace('/', '_').replace('\\', '_')
    }

    /**
     * Generates a fully formatted picture filename.
     * Format: {pathPrefix}_IMG_{yyyyMMdd}_{HHmmss}_{SSS}.jpg
     */
    fun generatePhotoFileName(relativePath: String): String {
        val prefix = generateFilePrefix(relativePath)
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.getDefault()).format(Date())
        return "${prefix}_IMG_${timeStamp}.jpg"
    }

    /**
     * Extracts parent path of a relative path.
     * E.g. "a/b/c" -> "a/b"
     * "a" -> ""
     */
    fun getParentPath(path: String): String {
        if (path.isEmpty()) return ""
        val index = path.lastIndexOf('/')
        return if (index == -1) "" else path.substring(0, index)
    }

    /**
     * Appends path segments securely.
     */
    fun appendPath(parent: String, child: String): String {
        val cleanParent = parent.trim('/').trim()
        val cleanChild = child.trim('/').trim()
        return when {
            cleanParent.isEmpty() -> cleanChild
            cleanChild.isEmpty() -> cleanParent
            else -> "$cleanParent/$cleanChild"
        }
    }
}
