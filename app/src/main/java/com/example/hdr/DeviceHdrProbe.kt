package com.example.hdr

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build

object DeviceHdrProbe {

    fun probe(): DeviceHdrCapabilities {
        var hevcEncoderName: String? = null
        var supports10Bit = false
        var supportsHdr10 = false
        var supportsHdr10Plus = false
        var supportsDvEncoder = false
        var maxW = 1920
        var maxH = 1080
        var maxFps4k = 0.0
        var maxFps1080 = 30.0

        val list = MediaCodecList(MediaCodecList.ALL_CODECS)
        for (info in list.codecInfos) {
            if (!info.isEncoder) continue
            for (type in info.supportedTypes) {
                if (type.equals("video/dolby-vision", ignoreCase = true)) {
                    supportsDvEncoder = true
                }
                if (type.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)) {
                    val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull() ?: continue
                    val profiles = caps.profileLevels
                    val isHw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        info.isHardwareAccelerated
                    } else {
                        !info.name.contains("sw", ignoreCase = true) && !info.name.startsWith("OMX.google.")
                    }
                    val hasMain10 = profiles.any {
                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 ||
                            it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
                            it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus
                    }
                    val hasHdr10 = profiles.any {
                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10
                    }
                    val hasHdr10Plus = profiles.any {
                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus
                    }

                    val preferThis = hevcEncoderName == null ||
                        (hasHdr10 && !supportsHdr10) ||
                        (hasMain10 && !supports10Bit) ||
                        (isHw && (hevcEncoderName?.contains("google", ignoreCase = true) == true))

                    if (preferThis) {
                        hevcEncoderName = info.name
                        supports10Bit = supports10Bit || hasMain10
                        supportsHdr10 = supportsHdr10 || hasHdr10
                        supportsHdr10Plus = supportsHdr10Plus || hasHdr10Plus
                    } else {
                        supports10Bit = supports10Bit || hasMain10
                        supportsHdr10 = supportsHdr10 || hasHdr10
                        supportsHdr10Plus = supportsHdr10Plus || hasHdr10Plus
                    }

                    val vCaps = caps.videoCapabilities
                    if (vCaps != null) {
                        if (vCaps.supportedWidths.upper > maxW) maxW = vCaps.supportedWidths.upper
                        if (vCaps.supportedHeights.upper > maxH) maxH = vCaps.supportedHeights.upper
                        runCatching {
                            if (vCaps.isSizeSupported(3840, 2160)) {
                                maxFps4k = maxOf(maxFps4k, vCaps.getSupportedFrameRatesFor(3840, 2160).upper)
                            }
                        }
                        runCatching {
                            if (vCaps.isSizeSupported(1920, 1080)) {
                                maxFps1080 = maxOf(maxFps1080, vCaps.getSupportedFrameRatesFor(1920, 1080).upper)
                            }
                        }
                    }
                }
            }
        }

        return DeviceHdrCapabilities(
            androidSdkInt = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE ?: "?",
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            hevcEncoderName = hevcEncoderName,
            supports10BitHevc = supports10Bit,
            supportsHdr10Profile = supportsHdr10,
            supportsHdr10PlusProfile = supportsHdr10Plus,
            supportsHlgProfile = supports10Bit,
            supportsDolbyVisionEncoder = supportsDvEncoder,
            supportsUltraHdrGainmapApi = Build.VERSION.SDK_INT >= 34,
            maxHevcWidth = maxW,
            maxHevcHeight = maxH,
            maxFpsAt4k = maxFps4k,
            maxFpsAt1080p = maxFps1080,
        )
    }
}
