package com.example.localgallery

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ImageMetadata(
    val count: Int,
    val maxDateAdded: Long,
    val videoCount: Int,
    val videoMaxDateAdded: Long
)

object MediaStoreHelper {

    suspend fun fetchImageMetadata(context: Context): ImageMetadata = withContext(Dispatchers.IO) {
        var count = 0
        var maxDate = 0L
        var videoCount = 0
        var videoMaxDate = 0L

        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    "COUNT(${MediaStore.Images.Media._ID})",
                    "MAX(${MediaStore.Images.Media.DATE_ADDED})"
                ),
                "${MediaStore.Images.Media.SIZE} > 0",
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    count = cursor.getInt(0)
                    maxDate = cursor.getLong(1)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    "COUNT(${MediaStore.Video.Media._ID})",
                    "MAX(${MediaStore.Video.Media.DATE_ADDED})"
                ),
                "${MediaStore.Video.Media.SIZE} > 0",
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    videoCount = cursor.getInt(0)
                    videoMaxDate = cursor.getLong(1)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return@withContext ImageMetadata(count, maxDate, videoCount, videoMaxDate)
    }

    suspend fun fetchAllImages(context: Context, strict: Boolean = false): List<MediaItem> = withContext(Dispatchers.IO) {
        val list = mutableListOf<MediaItem>()
        val projection = mutableListOf<String>().apply {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            add(MediaStore.Images.Media.DATA)
            add(MediaStore.Images.Media.DATE_ADDED)
            add(MediaStore.Images.Media.SIZE)
            add(MediaStore.Images.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.WIDTH)
                add(MediaStore.Images.Media.HEIGHT)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        val selection = "${MediaStore.Images.Media.SIZE} > 0"

        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val pathColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
                val dateAddedColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val mimeColumn = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val widthColumn = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val heightColumn = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val name = cursor.getString(nameColumn) ?: "Unknown_$id"
                    val path = cursor.getString(pathColumn) ?: ""
                    val mime = if (mimeColumn >= 0) cursor.getString(mimeColumn) ?: "" else ""

                    // 识别 GIF：优先看 MIME，其次看扩展名
                    val mediaType = if (mime.equals("image/gif", ignoreCase = true) ||
                        name.endsWith(".gif", ignoreCase = true)
                    ) {
                        MediaType.GIF
                    } else {
                        MediaType.IMAGE
                    }

                    list.add(
                        MediaItem(
                            id = id,
                            name = name,
                            path = path,
                            dateAdded = cursor.getLong(dateAddedColumn),
                            sizeBytes = cursor.getLong(sizeColumn),
                            mimeType = mime,
                            mediaType = mediaType,
                            width = if (widthColumn >= 0) cursor.getInt(widthColumn) else 0,
                            height = if (heightColumn >= 0) cursor.getInt(heightColumn) else 0
                        )
                    )
                }
            } ?: if (strict) throw java.io.IOException() else Unit
        } catch (e: Exception) {
            if (strict) throw e
            e.printStackTrace()
        }

        return@withContext list
    }

    suspend fun fetchAllVideos(context: Context, strict: Boolean = false): List<MediaItem> = withContext(Dispatchers.IO) {
        val list = mutableListOf<MediaItem>()
        val projection = mutableListOf<String>().apply {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.DATA)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.DURATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.WIDTH)
                add(MediaStore.Video.Media.HEIGHT)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"
        val selection = "${MediaStore.Video.Media.SIZE} > 0"

        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val pathColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
                val dateAddedColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val mimeColumn = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val widthColumn = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightColumn = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val name = cursor.getString(nameColumn) ?: "Unknown_$id"
                    val path = cursor.getString(pathColumn) ?: ""
                    val mime = if (mimeColumn >= 0) cursor.getString(mimeColumn) ?: "" else ""

                    list.add(
                        MediaItem(
                            id = id,
                            name = name,
                            path = path,
                            dateAdded = cursor.getLong(dateAddedColumn),
                            sizeBytes = cursor.getLong(sizeColumn),
                            mimeType = mime,
                            mediaType = MediaType.VIDEO,
                            duration = cursor.getLong(durationColumn),
                            width = if (widthColumn >= 0) cursor.getInt(widthColumn) else 0,
                            height = if (heightColumn >= 0) cursor.getInt(heightColumn) else 0
                        )
                    )
                }
            } ?: if (strict) throw java.io.IOException() else Unit
        } catch (e: Exception) {
            if (strict) throw e
            e.printStackTrace()
        }

        return@withContext list
    }
}
