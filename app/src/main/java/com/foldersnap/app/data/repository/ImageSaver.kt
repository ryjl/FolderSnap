package com.foldersnap.app.data.repository

import android.content.ContentValues
import android.content.Context
import android.location.Location
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import com.foldersnap.app.util.FileUtils
import java.util.concurrent.Executor

class ImageSaver(
    private val context: Context,
    private val repository: ProjectRepository
) {

    interface Callback {
        fun onSuccess(uri: Uri)
        fun onError(exception: Exception)
    }

    /**
     * Helper to remove empty folder path from preferences once a photo is saved inside it.
     */
    private fun removeEmptyFolderPreference(folderSubPath: String) {
        val prefs = context.getSharedPreferences("empty_folders_prefs", Context.MODE_PRIVATE)
        val current = prefs.getStringSet("empty_folders_set", emptySet()) ?: emptySet()
        val cleanSubPath = folderSubPath.trim('/')
        if (current.contains(cleanSubPath)) {
            val mutable = current.toMutableSet()
            mutable.remove(cleanSubPath)
            prefs.edit().putStringSet("empty_folders_set", mutable).apply()
        }
    }

    /**
     * Captures a high-resolution photo and saves it directly to MediaStore under [folderSubPath].
     */
    fun savePhoto(
        imageCapture: ImageCapture,
        folderSubPath: String,
        executor: Executor,
        gpsLocation: Location?, // Geotagging GPS info if enabled
        callback: Callback
    ) {
        val filename = FileUtils.generatePhotoFileName(folderSubPath)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val destinationPath = repository.getMediaStoreRelativePath(folderSubPath)
            val contentValues = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, destinationPath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }

            val outputOptions = ImageCapture.OutputFileOptions.Builder(
                context.contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                contentValues
            ).apply {
                gpsLocation?.let {
                    val metadata = ImageCapture.Metadata().apply {
                        location = it
                    }
                    setMetadata(metadata)
                }
            }.build()

            imageCapture.takePicture(
                outputOptions,
                executor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        val savedUri = outputFileResults.savedUri
                        if (savedUri != null) {
                            val values = ContentValues().apply {
                                put(MediaStore.Images.Media.IS_PENDING, 0)
                            }
                            context.contentResolver.update(savedUri, values, null, null)

                            removeEmptyFolderPreference(folderSubPath)
                            callback.onSuccess(savedUri)
                        } else {
                            callback.onError(Exception("Saved URI is null"))
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        callback.onError(exception)
                    }
                }
            )
        } else {
            // Android 9 (API 28) and below legacy fallback
            val externalPicturesDir = android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_PICTURES
            )
            val appDir = java.io.File(externalPicturesDir, "FolderSnap/${folderSubPath.trim('/')}")
            if (!appDir.exists()) {
                appDir.mkdirs()
            }
            val file = java.io.File(appDir, filename)

            val outputOptions = ImageCapture.OutputFileOptions.Builder(file).apply {
                gpsLocation?.let {
                    val metadata = ImageCapture.Metadata().apply {
                        location = it
                    }
                    setMetadata(metadata)
                }
            }.build()

            imageCapture.takePicture(
                outputOptions,
                executor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        // Scan file into MediaStore so it is indexed
                        android.media.MediaScannerConnection.scanFile(
                            context,
                            arrayOf(file.absolutePath),
                            arrayOf("image/jpeg")
                        ) { path, uri ->
                            if (uri != null) {
                                removeEmptyFolderPreference(folderSubPath)
                                callback.onSuccess(uri)
                            } else {
                                callback.onError(Exception("Failed to scan saved file into MediaStore"))
                            }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        callback.onError(exception)
                    }
                }
            )
        }
    }
}
