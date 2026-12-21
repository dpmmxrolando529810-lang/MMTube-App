package com.mmtube.app.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
data class DownloadRequest(
    val url: String,
    val mode: String,
    val platform: String,
    val codec: String = "vp9",
    val hdr: Boolean = false,
    val screen: String = "1080x1920"
)

@Serializable
data class DownloadResponse(
    val ok: Boolean = false,
    val platform: String? = null,
    val codec: String? = null,
    val download_url: String? = null,
    val filename: String? = null,
    val size_mb: Double? = null,
    val message: String? = null
)

@Immutable
data class HardwareProfile(
    val av1Hw: Boolean = false,
    val vp9Hw: Boolean = false,
    val hevcHw: Boolean = false,
    val hdrSupported: Boolean = false,
    val screenRes: String = "1080x1920",
    val autoCodec: String = "H264"
)

@Immutable
data class DownloadHistoryItem(
    val id: Long,
    val url: String,
    val platform: String,
    val mode: String,
    val status: String
)
