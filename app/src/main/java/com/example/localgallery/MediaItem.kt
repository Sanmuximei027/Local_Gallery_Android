package com.example.localgallery

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

enum class MediaType { IMAGE, GIF, VIDEO }

// 🌟 视频预览模式：用户可在设置里选择
//   OFF    - 关闭预览，只显示静态首帧
//   PLAYER - 真视频循环播放 (ExoPlayer)，最多 3 路，其余静态首帧，最流畅
//   FRAMES - 抽帧轮播 (MediaMetadataRetriever 每秒抽 1~2 帧做幻灯片)，低消耗，所有格子都能动
//   MIXED  - 混合模式：3 路真播放，并发满的格子回退为抽帧轮播
enum class VideoPreviewMode { OFF, PLAYER, FRAMES, MIXED }

data class MediaItem(
    val id: Long,
    val name: String,
    val path: String,
    val dateAdded: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val mediaType: MediaType,
    val duration: Long = 0L,
    val width: Int = 0,
    val height: Int = 0
) {
    val contentUri: Uri
        get() = ContentUris.withAppendedId(
            if (mediaType == MediaType.VIDEO) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            id
        )

    val isVideo: Boolean get() = mediaType == MediaType.VIDEO
    val isGif: Boolean get() = mediaType == MediaType.GIF

    // 扩展属性：格式化文件大小 (如 2.5 MB)
    val formattedSize: String
        get() {
            if (sizeBytes <= 0) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            val digitGroups = (Math.log10(sizeBytes.toDouble()) / Math.log10(1024.0)).toInt()
            return String.format("%.1f %s", sizeBytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
        }

    // 扩展属性：尝试从文件名推断来源网站
    val inferredSource: String
        get() {
            val lowerName = name.lowercase()
            return when {
                lowerName.contains("konachan") -> "Konachan (动漫图库)"
                lowerName.contains("pixiv") -> "Pixiv (P站)"
                lowerName.contains("yande") -> "Yande.re"
                lowerName.contains("gelbooru") -> "Gelbooru"
                lowerName.contains("danbooru") -> "Danbooru"
                lowerName.startsWith("wx_") || lowerName.startsWith("mmexport") -> "微信保存"
                lowerName.startsWith("qq_") -> "QQ 保存"
                lowerName.contains("weibo") -> "新浪微博"
                lowerName.contains("screenshot") -> "手机截图"
                else -> "未知来源 (可能是本地相机或未识别网站)"
            }
        }
}
