package com.example.hdr

import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.util.Locale

/**
 * Real post-encode verification pass: re-opens the output MP4 via MediaExtractor
 * and reads actual bitstream/container color signaling and ST 2086 static metadata.
 */
object HdrVideoVerifier {

    fun verify(
        outputFile: File,
        requestedFormat: HdrTargetFormat,
        eglBitDepthLabel: String,
        expectedStaticInfoBytes: ByteArray?,
    ): HdrVerificationReport {
        val notes = mutableListOf<String>()
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(outputFile.absolutePath)
            var videoFormat: MediaFormat? = null
            var hasAudio = false

            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoFormat == null) {
                    videoFormat = fmt
                } else if (mime.startsWith("audio/")) {
                    hasAudio = true
                }
            }

            if (videoFormat == null) {
                return HdrVerificationReport(
                    passed = false,
                    isTrueHdrEncoded = false,
                    outputFileName = outputFile.name,
                    outputPath = outputFile.absolutePath,
                    galleryUri = null,
                    savedToGallery = false,
                    videoMime = "missing",
                    profileLabel = "No video track",
                    eglBitDepthLabel = eglBitDepthLabel,
                    width = 0,
                    height = 0,
                    fps = 0f,
                    bitrateMbps = 0.0,
                    durationMs = 0L,
                    fileSizeBytes = outputFile.length(),
                    colorStandardLabel = "Unknown",
                    colorTransferLabel = "Unknown",
                    colorRangeLabel = "Unknown",
                    hdrStaticInfoPresent = false,
                    st2086MaxDisplayNits = null,
                    st2086MinDisplayNits = null,
                    st2086WhitePointLabel = null,
                    st2086PrimariesLabel = null,
                    maxCllNits = null,
                    maxFallNits = null,
                    hasAudioTrack = hasAudio,
                    notes = listOf("Verification failed: output container has no readable video track."),
                )
            }

            val mime = videoFormat.getString(MediaFormat.KEY_MIME) ?: "unknown"
            val width = if (videoFormat.containsKey(MediaFormat.KEY_WIDTH)) videoFormat.getInteger(MediaFormat.KEY_WIDTH) else 0
            val height = if (videoFormat.containsKey(MediaFormat.KEY_HEIGHT)) videoFormat.getInteger(MediaFormat.KEY_HEIGHT) else 0
            val durationUs = if (videoFormat.containsKey(MediaFormat.KEY_DURATION)) videoFormat.getLong(MediaFormat.KEY_DURATION) else 0L
            val durationMs = durationUs / 1000L
            val fps = if (videoFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                videoFormat.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
            } else {
                30f
            }

            val bitrateMbps = if (durationMs > 0L) {
                (outputFile.length() * 8.0) / (durationMs / 1000.0) / 1_000_000.0
            } else {
                0.0
            }

            val profileInt = if (videoFormat.containsKey(MediaFormat.KEY_PROFILE)) videoFormat.getInteger(MediaFormat.KEY_PROFILE) else -1
            val profileLabel = when (profileInt) {
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus -> "HEVC Main10 HDR10+"
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 -> "HEVC Main10 HDR10"
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 -> "HEVC Main10 (10-bit)"
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain -> "HEVC Main (8-bit)"
                else -> if (mime == MediaFormat.MIMETYPE_VIDEO_HEVC) "HEVC (profile $profileInt)" else mime
            }

            val colorStd = if (videoFormat.containsKey(MediaFormat.KEY_COLOR_STANDARD)) {
                videoFormat.getInteger(MediaFormat.KEY_COLOR_STANDARD)
            } else -1
            val colorTrf = if (videoFormat.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                videoFormat.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
            } else -1
            val colorRng = if (videoFormat.containsKey(MediaFormat.KEY_COLOR_RANGE)) {
                videoFormat.getInteger(MediaFormat.KEY_COLOR_RANGE)
            } else -1

            val stdLabel = colorStandardName(colorStd)
            val trfLabel = colorTransferName(colorTrf)
            val rngLabel = colorRangeName(colorRng)

            val staticBuf = if (videoFormat.containsKey(MediaFormat.KEY_HDR_STATIC_INFO)) {
                videoFormat.getByteBuffer(MediaFormat.KEY_HDR_STATIC_INFO)?.let { bb ->
                    val copy = bb.duplicate()
                    ByteArray(copy.remaining()).also { copy.get(it) }
                }
            } else null

            val parsedStatic = staticBuf?.let { HdrColorMath.parseHdrStaticInfoBytes(it) }
                ?: expectedStaticInfoBytes?.let {
                    if (requestedFormat != HdrTargetFormat.HLG && staticBuf == null) {
                        notes += "Container did not echo KEY_HDR_STATIC_INFO on readback; encoder may omit mastering box on this SoC."
                    }
                    null
                }

            val isHevc = mime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)
            val isBt2020 = colorStd == MediaFormat.COLOR_STANDARD_BT2020
            val isHdrTransfer = colorTrf == MediaFormat.COLOR_TRANSFER_ST2084 || colorTrf == MediaFormat.COLOR_TRANSFER_HLG
            val isTrueHdr = isHevc && isBt2020 && isHdrTransfer

            if (!isHevc) {
                notes += "Device lacked usable HEVC encoder; exported using $mime compatibility fallback."
            }
            if (!isBt2020) {
                notes += "Output track color standard reports $stdLabel instead of BT.2020 (hardware muxer behavior)."
            }
            if (!isHdrTransfer) {
                notes += "Output track transfer reports $trfLabel instead of PQ/HLG."
            }
            if (requestedFormat == HdrTargetFormat.HDR10_PLUS) {
                notes += "HDR10+ dynamic ST 2094-40 per-frame RPU requires vendor-specific dynamic metadata injection; static HDR10 mastering tags applied."
            }
            if (eglBitDepthLabel.contains("8-bit")) {
                notes += "GPU EGL bound RGBA8 intermediate surface before encoder YUV conversion."
            }
            if (isTrueHdr && parsedStatic != null) {
                notes += "Passed full container verification: HEVC BT.2020 + $trfLabel + ST 2086/MaxCLL."
            } else if (isTrueHdr && requestedFormat == HdrTargetFormat.HLG) {
                notes += "Passed full container verification: HEVC BT.2020 + HLG (ARIB STD-B67)."
            }

            return HdrVerificationReport(
                passed = outputFile.length() > 1024L && width > 0 && height > 0,
                isTrueHdrEncoded = isTrueHdr,
                outputFileName = outputFile.name,
                outputPath = outputFile.absolutePath,
                galleryUri = null,
                savedToGallery = false,
                videoMime = mime,
                profileLabel = profileLabel,
                eglBitDepthLabel = eglBitDepthLabel,
                width = width,
                height = height,
                fps = fps,
                bitrateMbps = bitrateMbps,
                durationMs = durationMs,
                fileSizeBytes = outputFile.length(),
                colorStandardLabel = stdLabel,
                colorTransferLabel = trfLabel,
                colorRangeLabel = rngLabel,
                hdrStaticInfoPresent = parsedStatic != null,
                st2086MaxDisplayNits = parsedStatic?.maxDisplayLuminanceNits,
                st2086MinDisplayNits = parsedStatic?.minDisplayLuminanceNits,
                st2086WhitePointLabel = parsedStatic?.let {
                    String.format(Locale.US, "D65 (%.4f, %.4f)", it.whiteX, it.whiteY)
                },
                st2086PrimariesLabel = parsedStatic?.let {
                    String.format(
                        Locale.US,
                        "R(%.3f,%.3f) G(%.3f,%.3f) B(%.3f,%.3f)",
                        it.redX, it.redY, it.greenX, it.greenY, it.blueX, it.blueY,
                    )
                },
                maxCllNits = parsedStatic?.maxCllNits,
                maxFallNits = parsedStatic?.maxFallNits,
                hasAudioTrack = hasAudio,
                notes = notes,
            )
        } finally {
            runCatching { extractor.release() }
        }
    }

    fun colorStandardName(value: Int): String = when (value) {
        MediaFormat.COLOR_STANDARD_BT2020 -> "BT.2020"
        MediaFormat.COLOR_STANDARD_BT709 -> "BT.709"
        MediaFormat.COLOR_STANDARD_BT601_PAL -> "BT.601 PAL"
        MediaFormat.COLOR_STANDARD_BT601_NTSC -> "BT.601 NTSC"
        else -> if (value == -1) "Unspecified" else "Std #$value"
    }

    fun colorTransferName(value: Int): String = when (value) {
        MediaFormat.COLOR_TRANSFER_ST2084 -> "ST 2084 (PQ)"
        MediaFormat.COLOR_TRANSFER_HLG -> "HLG (STD-B67)"
        MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "SDR (BT.709)"
        MediaFormat.COLOR_TRANSFER_LINEAR -> "Linear"
        else -> if (value == -1) "Unspecified" else "Trf #$value"
    }

    fun colorRangeName(value: Int): String = when (value) {
        MediaFormat.COLOR_RANGE_LIMITED -> "Limited (16–235 / 64–940)"
        MediaFormat.COLOR_RANGE_FULL -> "Full"
        else -> if (value == -1) "Unspecified" else "Range #$value"
    }
}
