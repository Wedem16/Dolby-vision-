package com.example.hdr

import android.net.Uri

enum class HdrTargetFormat(
    val id: String,
    val title: String,
    val badge: String,
    val transferLabel: String,
    val colorStandardLabel: String,
    val profileLabel: String,
    val isSupportedFree: Boolean,
    val requiresLicense: Boolean,
    val shortDescription: String,
) {
    HDR10(
        id = "HDR10",
        title = "HDR10",
        badge = "FREE DEFAULT",
        transferLabel = "SMPTE ST 2084 (PQ)",
        colorStandardLabel = "BT.2020",
        profileLabel = "HEVC Main10 HDR10",
        isSupportedFree = true,
        requiresLicense = false,
        shortDescription = "Open standard, 10-bit HEVC with static ST 2086 mastering & MaxCLL/MaxFALL metadata.",
    ),
    HLG(
        id = "HLG",
        title = "HLG",
        badge = "BROADCAST",
        transferLabel = "ARIB STD-B67 (HLG)",
        colorStandardLabel = "BT.2020",
        profileLabel = "HEVC Main10",
        isSupportedFree = true,
        requiresLicense = false,
        shortDescription = "Scene-referred broadcast HDR backward-compatible with SDR displays without static metadata.",
    ),
    HDR10_PLUS(
        id = "HDR10_PLUS",
        title = "HDR10+",
        badge = "STATIC FALLBACK",
        transferLabel = "ST 2084 (PQ) + ST 2094-40*",
        colorStandardLabel = "BT.2020",
        profileLabel = "HEVC Main10 HDR10+",
        isSupportedFree = true,
        requiresLicense = false,
        shortDescription = "Dynamic per-frame metadata requires hardware ST 2094-40 encoder support; falls back to HDR10 static tags if unavailable.",
    ),
    DOLBY_VISION_84(
        id = "DV_84",
        title = "Dolby Vision 8.4",
        badge = "HLG 8.4",
        transferLabel = "ARIB STD-B67 (HLG 8.4)",
        colorStandardLabel = "BT.2020",
        profileLabel = "DV Profile 8.4 / HLG Base",
        isSupportedFree = true,
        requiresLicense = false,
        shortDescription = "Uses hardware DV Profile 8.4 encoder when present, or encodes backward-compatible 10-bit HEVC BT.2020 HLG base layer.",
    ),
}

enum class MasteringPreset(
    val peakNits: Int,
    val label: String,
    val maxCllDefault: Int,
    val maxFallDefault: Int,
    val gainBoostStops: Float,
) {
    NIT_1000(1000, "1000 nits", 1000, 400, 1.8f),
    NIT_2000(2000, "2000 nits", 1800, 500, 2.3f),
    NIT_4000(4000, "4000 nits", 3200, 650, 2.8f),
}

data class VideoMetadata(
    val uri: Uri,
    val displayName: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val fps: Float,
    val bitrateBps: Long,
    val codecMime: String,
    val rotationDegrees: Int,
    val colorStandardLabel: String,
    val colorTransferLabel: String,
    val colorRangeLabel: String,
    val fileSizeBytes: Long,
    val isAlreadyHdr: Boolean,
    val hasAudio: Boolean,
)

data class DeviceHdrCapabilities(
    val androidSdkInt: Int,
    val androidRelease: String,
    val deviceModel: String,
    val hevcEncoderName: String?,
    val supports10BitHevc: Boolean,
    val supportsHdr10Profile: Boolean,
    val supportsHdr10PlusProfile: Boolean,
    val supportsHlgProfile: Boolean,
    val supportsDolbyVisionEncoder: Boolean,
    val supportsUltraHdrGainmapApi: Boolean,
    val maxHevcWidth: Int,
    val maxHevcHeight: Int,
    val maxFpsAt4k: Double,
    val maxFpsAt1080p: Double,
)

data class HdrVerificationReport(
    val passed: Boolean,
    val isTrueHdrEncoded: Boolean,
    val outputFileName: String,
    val outputPath: String?,
    val galleryUri: String?,
    val savedToGallery: Boolean,
    val videoMime: String,
    val profileLabel: String,
    val eglBitDepthLabel: String,
    val width: Int,
    val height: Int,
    val fps: Float,
    val bitrateMbps: Double,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val colorStandardLabel: String,
    val colorTransferLabel: String,
    val colorRangeLabel: String,
    val hdrStaticInfoPresent: Boolean,
    val st2086MaxDisplayNits: Int?,
    val st2086MinDisplayNits: Double?,
    val st2086WhitePointLabel: String?,
    val st2086PrimariesLabel: String?,
    val maxCllNits: Int?,
    val maxFallNits: Int?,
    val hasAudioTrack: Boolean,
    val hasGainMapVerified: Boolean = false,
    val notes: List<String> = emptyList(),
)

enum class PipelinePhase(val label: String) {
    IDLE("Ready"),
    PROBING("Probing source stream"),
    ENCODING("GPU color map & HEVC encode"),
    MUXING("Finalizing MP4 container"),
    VERIFYING("Inspecting HDR tags & ST 2086"),
    SAVING("Saving via MediaStore IS_PENDING"),
    DONE("Verified & saved to Gallery"),
    CANCELLED("Cancelled — original untouched"),
    ERROR("Conversion error"),
}

data class ConversionProgress(
    val phase: PipelinePhase = PipelinePhase.IDLE,
    val fraction: Float = 0f,
    val detail: String = "",
    val framesProcessed: Int = 0,
    val totalFrames: Int = 0,
)

data class ColorGradeParams(
    val sharpness: Float = 0.0f,         // 0.0 .. 1.0 unsharp mask
    val exposureEv: Float = 0.0f,        // -1.0 .. +1.0 EV
    val contrast: Float = 1.0f,          // 0.75 .. 1.35
    val saturationBoost: Float = 1.08f,  // 0.70 .. 1.50
    val vibrance: Float = 0.0f,          // -0.50 .. +0.80
    val temperature: Float = 0.0f,       // -1.0 cool .. +1.0 warm
    val tint: Float = 0.0f,              // -1.0 green .. +1.0 magenta
    val shadows: Float = 0.0f,           // -0.50 .. +0.50
    val highlightStrength: Float = 1.0f, // 0.50 .. 1.40
) {
    val isModified: Boolean
        get() = sharpness > 0.005f ||
            kotlin.math.abs(exposureEv) > 0.01f ||
            kotlin.math.abs(contrast - 1.0f) > 0.01f ||
            kotlin.math.abs(saturationBoost - 1.08f) > 0.01f ||
            kotlin.math.abs(vibrance) > 0.01f ||
            kotlin.math.abs(temperature) > 0.01f ||
            kotlin.math.abs(tint) > 0.01f ||
            kotlin.math.abs(shadows) > 0.01f ||
            kotlin.math.abs(highlightStrength - 1.0f) > 0.01f
}

enum class GradePreset(val label: String, val params: ColorGradeParams) {
    NATURAL("Natural", ColorGradeParams()),
    CRISP_4K(
        "Crisp 4K",
        ColorGradeParams(sharpness = 0.55f, contrast = 1.08f, saturationBoost = 1.12f, vibrance = 0.14f, highlightStrength = 1.08f),
    ),
    CINEMA(
        "Cinema",
        ColorGradeParams(sharpness = 0.25f, exposureEv = -0.08f, contrast = 1.15f, saturationBoost = 1.02f, temperature = -0.14f, shadows = -0.12f, highlightStrength = 1.18f),
    ),
    VIVID(
        "Vivid HDR",
        ColorGradeParams(sharpness = 0.35f, contrast = 1.12f, saturationBoost = 1.24f, vibrance = 0.32f, shadows = 0.06f, highlightStrength = 1.22f),
    ),
    GOLDEN(
        "Golden",
        ColorGradeParams(sharpness = 0.28f, exposureEv = 0.08f, contrast = 1.06f, saturationBoost = 1.14f, vibrance = 0.18f, temperature = 0.38f, tint = 0.08f, highlightStrength = 1.14f),
    ),
}
