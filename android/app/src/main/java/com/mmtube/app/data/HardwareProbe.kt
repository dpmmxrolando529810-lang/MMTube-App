package com.mmtube.app.data

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.view.WindowManager

object HardwareProbe {

    fun probe(context: Context): HardwareProfile {
        val av1 = has4k60HardwareDecoder("video/av01")
        val vp9 = has4k60HardwareDecoder("video/x-vnd.on2.vp9")
        val hevc = has4k60HardwareDecoder("video/hevc")

        val dm = context.resources.displayMetrics
        val screenRes = "${dm.widthPixels}x${dm.heightPixels}"

        val hdr = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                @Suppress("DEPRECATION")
                val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    context.display ?: wm?.defaultDisplay
                } else {
                    wm?.defaultDisplay
                }
                display?.isHdr == true
            } else {
                false
            }
        }.getOrDefault(false)

        val autoCodec = when {
            av1 -> "AV1"
            vp9 -> "VP9"
            hevc -> "HEVC"
            else -> "H264"
        }

        return HardwareProfile(
            av1Hw = av1,
            vp9Hw = vp9,
            hevcHw = hevc,
            hdrSupported = hdr,
            screenRes = screenRes,
            autoCodec = autoCodec
        )
    }

    private fun has4k60HardwareDecoder(mimeType: String): Boolean {
        return runCatching {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            list.codecInfos.any { info ->
                if (info.isEncoder) return@any false
                if (!info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }) return@any false
                if (!isHardwareAccelerated(info)) return@any false

                val caps = runCatching { info.getCapabilitiesForType(mimeType) }.getOrNull()
                val videoCaps = caps?.videoCapabilities ?: return@any false
                videoCaps.areSizeAndRateSupported(3840, 2160, 60.0) ||
                    videoCaps.isSizeSupported(3840, 2160)
            }
        }.getOrDefault(false)
    }

    private fun isHardwareAccelerated(info: MediaCodecInfo): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated && !info.isSoftwareOnly
        } else {
            val name = info.name.lowercase()
            !name.startsWith("omx.google.") &&
                !name.startsWith("c2.android.") &&
                !name.contains(".sw.")
        }
    }
}
