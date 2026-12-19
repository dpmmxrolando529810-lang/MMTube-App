package com.mmtube.app.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
data class DownloadRequest(
    val url: String,
    val mode: String,
    val platform: String
)

@Serializable
data class DownloadResponse(
    val ok: Boolean = false,
    val download_url: String? = null,
    val message: String? = null
)

@Immutable
data class DownloadHistoryItem(
    val id: Long,
    val url: String,
    val platform: String,
    val mode: String,
    val status: String
)

enum class QualityMode(val apiValue: String, val title: String, val subtitle: String) {
    VIDEO_MAX("video_max", "Max Video (4K/8K HDR)", "Best Video + Lossless Audio"),
    AUDIO_MAX("audio_max", "Max Audio (Opus/M4A)", "Original Non-DRC Track"),
    VIDEO_1080("video_1080", "1080p 60fps Fast", "Balanced Size & Speed"),
    TIKTOK_NOWM("tiktok_nowm", "TikTok No Watermark", "HD Clean Video + Audio")
}
