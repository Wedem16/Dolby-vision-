package com.example.hdr

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure-Kotlin color science, SMPTE ST 2086 static metadata binary codec,
 * and GLSL ES 3.0 shader definitions for BT.709 -> BT.2020 + PQ/HLG mapping.
 */
object HdrColorMath {

    // ST 2084 (Perceptual Quantizer) constants
    private const val M1 = 2610.0 / 16384.0
    private const val M2 = (2523.0 / 4096.0) * 128.0
    private const val C1 = 3424.0 / 4096.0
    private const val C2 = (2413.0 / 4096.0) * 32.0
    private const val C3 = (2392.0 / 4096.0) * 32.0

    // Display P3-D65 mastering display primaries (standard for HDR10 grading)
    const val P3_RED_X = 0.6800
    const val P3_RED_Y = 0.3200
    const val P3_GREEN_X = 0.2650
    const val P3_GREEN_Y = 0.6900
    const val P3_BLUE_X = 0.1500
    const val P3_BLUE_Y = 0.0600
    const val D65_WHITE_X = 0.3127
    const val D65_WHITE_Y = 0.3290

    // ITU-R BT.2087 derived BT.709 -> BT.2020 linear matrix (row-major)
    val BT709_TO_BT2020_MATRIX = floatArrayOf(
        0.6274f, 0.3293f, 0.0433f,
        0.0691f, 0.9195f, 0.0113f,
        0.0164f, 0.0880f, 0.8956f,
    )

    data class ParsedHdrStaticInfo(
        val typeId: Int,
        val redX: Double,
        val redY: Double,
        val greenX: Double,
        val greenY: Double,
        val blueX: Double,
        val blueY: Double,
        val whiteX: Double,
        val whiteY: Double,
        val maxDisplayLuminanceNits: Int,
        val minDisplayLuminanceNits: Double,
        val maxCllNits: Int,
        val maxFallNits: Int,
    )

    /**
     * Builds CTA-861.3 Type 1 HDR static metadata descriptor (25 bytes),
     * matching Android MediaFormat.KEY_HDR_STATIC_INFO specification.
     */
    fun buildHdrStaticInfoBytes(
        maxDisplayNits: Int,
        minDisplayNits: Double = 0.005,
        maxCllNits: Int = maxDisplayNits,
        maxFallNits: Int = (maxDisplayNits * 0.4).roundToInt(),
    ): ByteArray {
        val buf = ByteBuffer.allocate(25).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0.toByte()) // Type 1 metadata descriptor ID
        // Display primaries order in CTA-861.3: Green, Blue, Red (each 1/50000)
        buf.putShort((P3_GREEN_X * 50000.0).roundToInt().toShort())
        buf.putShort((P3_GREEN_Y * 50000.0).roundToInt().toShort())
        buf.putShort((P3_BLUE_X * 50000.0).roundToInt().toShort())
        buf.putShort((P3_BLUE_Y * 50000.0).roundToInt().toShort())
        buf.putShort((P3_RED_X * 50000.0).roundToInt().toShort())
        buf.putShort((P3_RED_Y * 50000.0).roundToInt().toShort())
        // White point D65
        buf.putShort((D65_WHITE_X * 50000.0).roundToInt().toShort())
        buf.putShort((D65_WHITE_Y * 50000.0).roundToInt().toShort())
        // Max display mastering luminance in 1 cd/m^2 units
        buf.putShort(maxDisplayNits.coerceIn(1, 65535).toShort())
        // Min display mastering luminance in 0.0001 cd/m^2 units
        buf.putShort((minDisplayNits * 10000.0).roundToInt().coerceIn(0, 65535).toShort())
        // MaxCLL & MaxFALL in 1 cd/m^2 units
        buf.putShort(maxCllNits.coerceIn(0, 65535).toShort())
        buf.putShort(maxFallNits.coerceIn(0, 65535).toShort())
        return buf.array()
    }

    /**
     * Parses a CTA-861.3 Type 1 static metadata ByteArray back into engineering values.
     */
    fun parseHdrStaticInfoBytes(bytes: ByteArray): ParsedHdrStaticInfo? {
        if (bytes.size < 25) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val typeId = buf.get().toInt() and 0xFF
        fun readU16(): Int = buf.short.toInt() and 0xFFFF
        val gx = readU16() / 50000.0
        val gy = readU16() / 50000.0
        val bx = readU16() / 50000.0
        val by = readU16() / 50000.0
        val rx = readU16() / 50000.0
        val ry = readU16() / 50000.0
        val wx = readU16() / 50000.0
        val wy = readU16() / 50000.0
        val maxLum = readU16()
        val minLum = readU16() / 10000.0
        val maxCll = readU16()
        val maxFall = readU16()
        return ParsedHdrStaticInfo(
            typeId = typeId,
            redX = rx,
            redY = ry,
            greenX = gx,
            greenY = gy,
            blueX = bx,
            blueY = by,
            whiteX = wx,
            whiteY = wy,
            maxDisplayLuminanceNits = maxLum,
            minDisplayLuminanceNits = minLum,
            maxCllNits = maxCll,
            maxFallNits = maxFall,
        )
    }

    /** BT.709 / sRGB approximate EOTF (display-referred normalized [0, 1] -> linear [0, 1]). */
    fun bt709ToLinear(v: Double): Double {
        val c = v.coerceIn(0.0, 1.0)
        return if (c < 0.081) c / 4.5 else ((c + 0.099) / 1.099).pow(1.0 / 0.45)
    }

    /** Converts linear BT.709 RGB triplet to linear BT.2020 RGB triplet. */
    fun mapBt709ToBt2020(r: Float, g: Float, b: Float): FloatArray {
        val m = BT709_TO_BT2020_MATRIX
        return floatArrayOf(
            (m[0] * r + m[1] * g + m[2] * b).coerceAtLeast(0f),
            (m[3] * r + m[4] * g + m[5] * b).coerceAtLeast(0f),
            (m[6] * r + m[7] * g + m[8] * b).coerceAtLeast(0f),
        )
    }

    /** SMPTE ST 2084 PQ OETF: absolute luminance in nits [0, 10000] -> encoded PQ [0, 1]. */
    fun nitsToPq(nits: Double): Double {
        val y = (nits / 10000.0).coerceIn(0.0, 1.0)
        val ym1 = y.pow(M1)
        return ((C1 + C2 * ym1) / (1.0 + C3 * ym1)).pow(M2)
    }

    /** ARIB STD-B67 HLG OETF: scene-linear [0, 1] -> encoded HLG [0, 1]. */
    fun linearToHlg(sceneLinear: Double): Double {
        val e = sceneLinear.coerceIn(0.0, 1.0)
        return if (e <= 1.0 / 12.0) {
            sqrt(3.0 * e)
        } else {
            val a = 0.17883277
            val b = 1.0 - 4.0 * a
            val c = 0.5 - a * kotlin.math.ln(4.0 * a)
            a * kotlin.math.ln(12.0 * e - b) + c
        }
    }

    /** Inverse tone-map SDR linear [0..1] into absolute HDR nits with smooth highlight shoulder. */
    fun inverseToneMapNits(sdrLinear: Double, peakNits: Double, diffuseWhiteNits: Double = 203.0): Double {
        val x = sdrLinear.coerceIn(0.0, 1.0)
        val boosted = if (x > 0.65) {
            val t = ((x - 0.65) / 0.35).coerceIn(0.0, 1.0)
            diffuseWhiteNits * x + (peakNits - diffuseWhiteNits) * t.pow(1.65)
        } else {
            diffuseWhiteNits * x
        }
        return boosted.coerceIn(0.0, peakNits)
    }

    /** Builds a clean, collision-safe output filename that never overwrites the original. */
    fun buildOutputFileName(
        originalName: String,
        targetFormat: HdrTargetFormat,
        extension: String = "mp4",
        suffixOverride: String? = null,
    ): String {
        val base = originalName
            .substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_')
            .ifBlank { "lumahdr_media" }
            .take(40)
        val tag = suffixOverride ?: when (targetFormat) {
            HdrTargetFormat.HDR10 -> "HDR10"
            HdrTargetFormat.HLG -> "HLG"
            HdrTargetFormat.HDR10_PLUS -> "HDR10plus"
            HdrTargetFormat.DOLBY_VISION_84 -> "DV84"
        }
        val stamp = System.currentTimeMillis() % 100000
        return "${base}_${tag}_$stamp.$extension"
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSec = (durationMs / 1000L).toInt()
        val min = totalSec / 60
        val sec = totalSec % 60
        return String.format(Locale.US, "%d:%02d", min, sec)
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun computeScaledEvenDimensions(
        srcWidth: Int,
        srcHeight: Int,
        maxLongEdge: Int,
    ): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) return 1920 to 1080
        val longEdge = max(srcWidth, srcHeight)
        val scale = if (longEdge > maxLongEdge) maxLongEdge.toDouble() / longEdge else 1.0
        val w = ((srcWidth * scale).roundToInt() / 2) * 2
        val h = ((srcHeight * scale).roundToInt() / 2) * 2
        return w.coerceAtLeast(16) to h.coerceAtLeast(16)
    }

    fun verifyPrimariesCloseToP3(info: ParsedHdrStaticInfo): Boolean {
        return abs(info.redX - P3_RED_X) < 0.01 &&
            abs(info.greenY - P3_GREEN_Y) < 0.01 &&
            abs(info.whiteX - D65_WHITE_X) < 0.01
    }

    const val VERTEX_SHADER_QUAD = """
        #version 300 es
        in vec4 aPosition;
        in vec2 aTexCoord;
        uniform mat4 uTexMatrix;
        uniform mat4 uMvpMatrix;
        out vec2 vTexCoord;
        void main() {
            gl_Position = uMvpMatrix * aPosition;
            vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
        }
    """

    /** Converts a hue angle in degrees [0, 360) at full saturation into an RGB triplet [0, 1]. */
    fun hueDegToRgb(hueDeg: Float): FloatArray {
        val h = (((hueDeg % 360f) + 360f) % 360f) / 60f
        val x = 1f - abs((h % 2f) - 1f)
        return when (h.toInt()) {
            0 -> floatArrayOf(1f, x, 0f)
            1 -> floatArrayOf(x, 1f, 0f)
            2 -> floatArrayOf(0f, 1f, x)
            3 -> floatArrayOf(0f, x, 1f)
            4 -> floatArrayOf(x, 0f, 1f)
            else -> floatArrayOf(1f, 0f, x)
        }
    }

    /**
     * Builds a luminance-preserving 3x3 RGB hue-rotation matrix (row-major)
     * rotating around the (1,1,1) neutral axis using Rodrigues' formula.
     */
    fun buildHueRotationMatrix(hueShiftDeg: Float): FloatArray {
        val rad = Math.toRadians(hueShiftDeg.toDouble())
        val cosA = kotlin.math.cos(rad).toFloat()
        val sinA = kotlin.math.sin(rad).toFloat()
        val sq = 1f / sqrt(3f)
        val oneMinusCos = 1f - cosA
        return floatArrayOf(
            cosA + oneMinusCos / 3f, oneMinusCos / 3f - sq * sinA, oneMinusCos / 3f + sq * sinA,
            oneMinusCos / 3f + sq * sinA, cosA + oneMinusCos / 3f, oneMinusCos / 3f - sq * sinA,
            oneMinusCos / 3f - sq * sinA, oneMinusCos / 3f + sq * sinA, cosA + oneMinusCos / 3f,
        )
    }

    private fun hashGrain(x: Float, y: Float, seed: Float): Float {
        val dot = x * 12.9898f + y * 78.233f + seed * 37.719f
        val s = kotlin.math.sin(dot) * 43758.5453f
        return (s - kotlin.math.floor(s)) - 0.5f
    }

    /**
     * Applies identical sharpness, clarity, tone controls, hue/B&W, split toning,
     * fade, vignette, and film grain math to a Bitmap for accurate Video scrubbing,
     * Photo Studio previews, and 4K Ultra HDR exports.
     */
    fun applyGradeToBitmap(
        src: android.graphics.Bitmap,
        grade: ColorGradeParams,
        hdrHighlightLift: Float = 0f,
    ): android.graphics.Bitmap {
        val w = src.width
        val h = src.height
        val inPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)
        val outPx = IntArray(w * h)

        val expMul = 2.0.pow(grade.exposureEv.toDouble()).toFloat()
        val contrast = grade.contrast
        val gammaPow = (1f / grade.gamma.coerceIn(0.65f, 1.5f))
        val highlights = grade.highlights
        val shadowAdj = grade.shadows
        val whites = grade.whites
        val blacks = grade.blacks
        val dehaze = grade.dehaze.coerceIn(0f, 1f)
        val sat = grade.saturationBoost
        val vib = grade.vibrance
        val temp = grade.temperature
        val tint = grade.tint
        val doHue = abs(grade.hueShiftDeg) > 0.5f
        val hueMat = if (doHue) buildHueRotationMatrix(grade.hueShiftDeg) else null
        val mono = grade.monochrome.coerceIn(0f, 1f)
        val shAmt = grade.shadowTintAmt.coerceIn(0f, 1f)
        val hiAmt = grade.highlightTintAmt.coerceIn(0f, 1f)
        val shRgb = hueDegToRgb(grade.shadowHueDeg)
        val hiRgb = hueDegToRgb(grade.highlightHueDeg)
        val splitPivot = (0.5f - grade.splitBalance * 0.25f).coerceIn(0.2f, 0.8f)
        val fade = grade.fade.coerceIn(0f, 1f)
        val vignette = grade.vignette.coerceIn(-1f, 1f)
        val grain = grade.grain.coerceIn(0f, 1f)

        val sharpAmt = grade.sharpness * 1.15f
        val clarityAmt = grade.clarity * 0.85f
        val doLocalDetail = (sharpAmt > 0.01f || abs(clarityAmt) > 0.01f) && w > 2 && h > 2
        val rGain = (1f + temp * 0.18f + tint * 0.08f).coerceIn(0.65f, 1.4f)
        val gGain = (1f - tint * 0.12f).coerceIn(0.75f, 1.25f)
        val bGain = (1f - temp * 0.18f + tint * 0.08f).coerceIn(0.65f, 1.4f)

        val workingR = FloatArray(w * h)
        val workingG = FloatArray(w * h)
        val workingB = FloatArray(w * h)
        for (i in inPx.indices) {
            val c = inPx[i]
            workingR[i] = ((c shr 16) and 0xFF) / 255f
            workingG[i] = ((c shr 8) and 0xFF) / 255f
            workingB[i] = (c and 0xFF) / 255f
        }

        val invW = 1f / w.coerceAtLeast(1)
        val invH = 1f / h.coerceAtLeast(1)
        val dehazeContrast = 1f + dehaze * 0.34f
        val dehazeBlackSub = dehaze * 0.06f

        for (y in 0 until h) {
            val rowOff = y * w
            val yUp = if (y > 0) y - 1 else 0
            val yDn = if (y < h - 1) y + 1 else h - 1
            val ny = (y * invH - 0.5f) * 2f
            for (x in 0 until w) {
                val i = rowOff + x
                var r = workingR[i]
                var g = workingG[i]
                var b = workingB[i]

                // 5-tap local detail: unsharp mask (sharpness) + midtone-weighted clarity
                if (doLocalDetail) {
                    val xL = if (x > 0) x - 1 else 0
                    val xR = if (x < w - 1) x + 1 else w - 1
                    val avgR = (workingR[yUp * w + x] + workingR[yDn * w + x] + workingR[rowOff + xL] + workingR[rowOff + xR]) * 0.25f
                    val avgG = (workingG[yUp * w + x] + workingG[yDn * w + x] + workingG[rowOff + xL] + workingG[rowOff + xR]) * 0.25f
                    val avgB = (workingB[yUp * w + x] + workingB[yDn * w + x] + workingB[rowOff + xL] + workingB[rowOff + xR]) * 0.25f
                    val dR = r - avgR
                    val dG = g - avgG
                    val dB = b - avgB
                    val lLoc = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
                    val midMask = 1f - abs(lLoc - 0.5f) * 2f
                    val k = sharpAmt + clarityAmt * midMask.coerceIn(0f, 1f)
                    r = (r + dR * k).coerceIn(0f, 1f)
                    g = (g + dG * k).coerceIn(0f, 1f)
                    b = (b + dB * k).coerceIn(0f, 1f)
                }

                // Exposure & white balance (temperature + tint)
                r = (r * expMul * rGain).coerceAtLeast(0f)
                g = (g * expMul * gGain).coerceAtLeast(0f)
                b = (b * expMul * bGain).coerceAtLeast(0f)

                // Dehaze (gentle black-point pull + mid contrast)
                if (dehaze > 0.005f) {
                    r = ((r - dehazeBlackSub) * dehazeContrast).coerceIn(0f, 1.3f)
                    g = ((g - dehazeBlackSub) * dehazeContrast).coerceIn(0f, 1.3f)
                    b = ((b - dehazeBlackSub) * dehazeContrast).coerceIn(0f, 1.3f)
                }

                // Contrast around mid-gray pivot + Gamma midtone curve
                r = ((r - 0.5f) * contrast + 0.5f).coerceIn(0f, 1.3f)
                g = ((g - 0.5f) * contrast + 0.5f).coerceIn(0f, 1.3f)
                b = ((b - 0.5f) * contrast + 0.5f).coerceIn(0f, 1.3f)
                if (abs(grade.gamma - 1f) > 0.005f) {
                    r = r.coerceIn(0f, 1f).pow(gammaPow)
                    g = g.coerceIn(0f, 1f).pow(gammaPow)
                    b = b.coerceIn(0f, 1f).pow(gammaPow)
                }

                // Tone regions: Blacks, Shadows, Highlights, Whites
                val lumaPre = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1.3f)
                var toneDelta = 0f
                if (abs(blacks) > 0.005f) {
                    toneDelta += blacks * (1f - (lumaPre / 0.30f).coerceIn(0f, 1f)).pow(2.0f) * 0.28f
                }
                if (abs(shadowAdj) > 0.005f) {
                    toneDelta += shadowAdj * (1f - (lumaPre / 0.55f).coerceIn(0f, 1f)).pow(1.6f) * 0.28f
                }
                if (abs(highlights) > 0.005f) {
                    toneDelta += highlights * ((lumaPre - 0.45f) / 0.55f).coerceIn(0f, 1f).pow(1.5f) * 0.30f
                }
                if (abs(whites) > 0.005f) {
                    toneDelta += whites * ((lumaPre - 0.72f) / 0.28f).coerceIn(0f, 1f).pow(1.7f) * 0.30f
                }
                if (toneDelta != 0f) {
                    r = (r + toneDelta).coerceAtLeast(0f)
                    g = (g + toneDelta).coerceAtLeast(0f)
                    b = (b + toneDelta).coerceAtLeast(0f)
                }

                // Optional hue rotation matrix
                if (hueMat != null) {
                    val hr = (hueMat[0] * r + hueMat[1] * g + hueMat[2] * b).coerceAtLeast(0f)
                    val hg = (hueMat[3] * r + hueMat[4] * g + hueMat[5] * b).coerceAtLeast(0f)
                    val hb = (hueMat[6] * r + hueMat[7] * g + hueMat[8] * b).coerceAtLeast(0f)
                    r = hr; g = hg; b = hb
                }

                // Vibrance + Saturation + Dehaze richness
                val maxCh = maxOf(r, g, b)
                val minCh = minOf(r, g, b)
                val chroma = (maxCh - minCh).coerceIn(0f, 1f)
                val effSat = ((sat + dehaze * 0.14f) * (1f + vib * (1f - chroma))).coerceIn(0f, 2.2f)
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = (luma + (r - luma) * effSat).coerceAtLeast(0f)
                g = (luma + (g - luma) * effSat).coerceAtLeast(0f)
                b = (luma + (b - luma) * effSat).coerceAtLeast(0f)

                // Monochrome (B&W) blend
                if (mono > 0.005f) {
                    val lM = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    r = r + (lM - r) * mono
                    g = g + (lM - g) * mono
                    b = b + (lM - b) * mono
                }

                // Split Toning (Shadow & Highlight color tinting with balance)
                if (shAmt > 0.005f || hiAmt > 0.005f) {
                    val lSplit = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
                    val shW = (1f - (lSplit / splitPivot).coerceIn(0f, 1f)).pow(1.4f) * shAmt * 0.24f
                    val hiW = (((lSplit - splitPivot) / (1f - splitPivot)).coerceIn(0f, 1f)).pow(1.3f) * hiAmt * 0.24f
                    r = (r + (shRgb[0] - 0.5f) * shW + (hiRgb[0] - 0.5f) * hiW).coerceAtLeast(0f)
                    g = (g + (shRgb[1] - 0.5f) * shW + (hiRgb[1] - 0.5f) * hiW).coerceAtLeast(0f)
                    b = (b + (shRgb[2] - 0.5f) * shW + (hiRgb[2] - 0.5f) * hiW).coerceAtLeast(0f)
                }

                // Matte black Fade
                if (fade > 0.005f) {
                    val liftBlack = fade * 0.14f
                    val comp = 1f - fade * 0.10f
                    r = liftBlack + r * comp
                    g = liftBlack + g * comp
                    b = liftBlack + b * comp
                }

                // Optional HDR highlight shoulder preview lift
                if (hdrHighlightLift > 0f) {
                    val l2 = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    val hlScale = if (l2 > 0.55f) {
                        1f + ((l2 - 0.55f) / 0.45f).coerceIn(0f, 1f).pow(1.3f) * 0.24f * hdrHighlightLift * grade.highlightStrength
                    } else {
                        0.96f + 0.04f * (l2 / 0.55f)
                    }
                    r *= hlScale
                    g *= hlScale
                    b *= hlScale
                }

                // Vignette (dark edges for positive, soft light halo for negative)
                if (abs(vignette) > 0.005f) {
                    val nx = (x * invW - 0.5f) * 2f
                    val dist = sqrt(nx * nx + ny * ny)
                    val vMask = ((dist - 0.45f) / 0.95f).coerceIn(0f, 1f).pow(1.6f)
                    val vFactor = (1f - vignette * vMask * 0.65f).coerceIn(0.15f, 1.5f)
                    r *= vFactor
                    g *= vFactor
                    b *= vFactor
                }

                // Deterministic organic film grain
                if (grain > 0.005f) {
                    val n = hashGrain(x.toFloat(), y.toFloat(), 0f) * grain * 0.10f
                    r += n; g += n; b += n
                }

                val ri = (r * 255f).roundToInt().coerceIn(0, 255)
                val gi = (g * 255f).roundToInt().coerceIn(0, 255)
                val bi = (b * 255f).roundToInt().coerceIn(0, 255)
                outPx[i] = android.graphics.Color.argb(255, ri, gi, bi)
            }
        }
        return android.graphics.Bitmap.createBitmap(outPx, w, h, android.graphics.Bitmap.Config.ARGB_8888)
    }

    /**
     * Real GLSL ES 3.0 fragment shader for video (samplerExternalOES) or photo motion clip (sampler2D):
     * 1. 5-tap unsharp mask sharpness + midtone clarity
     * 2. Exposure, WB, dehaze, contrast, gamma, blacks/shadows/highlights/whites
     * 3. Hue shift, vibrance, saturation, monochrome, split toning, matte fade
     * 4. BT.709 -> BT.2020 gamut mapping matrix + inverse tone-mapping to peak nits
     * 5. Vignette & film grain + ST 2084 PQ (0) or ARIB STD-B67 HLG (1) encode
     */
    fun buildHdrFragmentShader(useExternalOes: Boolean): String {
        val ext = if (useExternalOes) "#extension GL_OES_EGL_image_external_essl3 : require\n" else ""
        val samplerType = if (useExternalOes) "samplerExternalOES" else "sampler2D"
        return """
            #version 300 es
            $ext
            precision highp float;
            in vec2 vTexCoord;
            uniform $samplerType uTexture;
            uniform vec2 uTexelSize;
            uniform float uPeakNits;
            uniform float uDiffuseWhiteNits;
            uniform float uHighlightStrength;
            uniform float uSaturationBoost;
            uniform float uSharpness;
            uniform float uClarity;
            uniform float uExposureMul;
            uniform float uContrast;
            uniform float uGamma;
            uniform float uHighlights;
            uniform float uShadows;
            uniform float uWhites;
            uniform float uBlacks;
            uniform float uDehaze;
            uniform float uVibrance;
            uniform float uTemperature;
            uniform float uTint;
            uniform float uHueShiftRad;
            uniform float uMonochrome;
            uniform vec3 uShadowTintRgb;
            uniform float uShadowTintAmt;
            uniform vec3 uHighlightTintRgb;
            uniform float uHighlightTintAmt;
            uniform float uSplitBalance;
            uniform float uFade;
            uniform float uVignette;
            uniform float uGrain;
            uniform float uGrainSeed;
            uniform int uTransferMode; // 0 = ST 2084 PQ, 1 = HLG
            out vec4 fragColor;

            vec3 bt709ToLinear(vec3 c) {
                c = clamp(c, 0.0, 1.0);
                vec3 lo = c / 4.5;
                vec3 hi = pow((c + 0.099) / 1.099, vec3(1.0 / 0.45));
                return mix(lo, hi, step(vec3(0.081), c));
            }

            vec3 bt709ToBt2020(vec3 c) {
                return max(vec3(
                    0.6274 * c.r + 0.3293 * c.g + 0.0433 * c.b,
                    0.0691 * c.r + 0.9195 * c.g + 0.0113 * c.b,
                    0.0164 * c.r + 0.0880 * c.g + 0.8956 * c.b
                ), vec3(0.0));
            }

            vec3 rotateHue(vec3 col, float rad) {
                float c = cos(rad);
                float s = sin(rad);
                float omc = 1.0 - c;
                const float sq = 0.57735027;
                mat3 m = mat3(
                    c + omc / 3.0, omc / 3.0 + sq * s, omc / 3.0 - sq * s,
                    omc / 3.0 - sq * s, c + omc / 3.0, omc / 3.0 + sq * s,
                    omc / 3.0 + sq * s, omc / 3.0 - sq * s, c + omc / 3.0
                );
                return max(m * col, vec3(0.0));
            }

            vec3 linearToPq(vec3 nits) {
                const float m1 = 0.1593017578125;
                const float m2 = 78.84375;
                const float c1 = 0.8359375;
                const float c2 = 18.8515625;
                const float c3 = 18.6875;
                vec3 y = clamp(nits / 10000.0, 0.0, 1.0);
                vec3 ym1 = pow(y, vec3(m1));
                return pow((c1 + c2 * ym1) / (1.0 + c3 * ym1), vec3(m2));
            }

            vec3 linearToHlg(vec3 e) {
                e = clamp(e, 0.0, 1.0);
                const float a = 0.17883277;
                const float b = 0.28466892;
                const float c = 0.55991073;
                vec3 lo = sqrt(3.0 * e);
                vec3 hi = a * log(max(12.0 * e - b, vec3(1e-5))) + c;
                return mix(lo, hi, step(vec3(1.0 / 12.0), e));
            }

            float grainNoise(vec2 uv, float seed) {
                float d = dot(uv, vec2(12.9898, 78.233)) + seed * 37.719;
                return fract(sin(d) * 43758.5453) - 0.5;
            }

            void main() {
                vec3 sdr = texture(uTexture, vTexCoord).rgb;

                // 5-tap unsharp mask sharpness + midtone clarity
                if (uSharpness > 0.01 || abs(uClarity) > 0.01) {
                    vec3 n = texture(uTexture, vTexCoord + vec2(0.0, uTexelSize.y)).rgb;
                    vec3 s = texture(uTexture, vTexCoord - vec2(0.0, uTexelSize.y)).rgb;
                    vec3 e = texture(uTexture, vTexCoord + vec2(uTexelSize.x, 0.0)).rgb;
                    vec3 w = texture(uTexture, vTexCoord - vec2(uTexelSize.x, 0.0)).rgb;
                    vec3 blur = (n + s + e + w) * 0.25;
                    float lLoc = dot(sdr, vec3(0.2126, 0.7152, 0.0722));
                    float midMask = clamp(1.0 - abs(lLoc - 0.5) * 2.0, 0.0, 1.0);
                    float detailK = uSharpness * 1.15 + uClarity * 0.85 * midMask;
                    sdr = clamp(sdr + (sdr - blur) * detailK, 0.0, 1.0);
                }

                // Exposure & white balance (temperature + tint)
                vec3 wb = vec3(
                    clamp(1.0 + uTemperature * 0.18 + uTint * 0.08, 0.65, 1.4),
                    clamp(1.0 - uTint * 0.12, 0.75, 1.25),
                    clamp(1.0 - uTemperature * 0.18 + uTint * 0.08, 0.65, 1.4)
                );
                sdr = max(sdr * uExposureMul * wb, vec3(0.0));

                // Dehaze
                if (uDehaze > 0.005) {
                    sdr = clamp((sdr - uDehaze * 0.06) * (1.0 + uDehaze * 0.34), 0.0, 1.0);
                }

                // Contrast & Gamma
                sdr = clamp((sdr - 0.5) * uContrast + 0.5, 0.0, 1.0);
                if (abs(uGamma - 1.0) > 0.005) {
                    sdr = pow(max(sdr, vec3(0.0)), vec3(1.0 / clamp(uGamma, 0.65, 1.5)));
                }

                // Tone regions: Blacks, Shadows, Highlights, Whites
                float lumaPre = dot(sdr, vec3(0.2126, 0.7152, 0.0722));
                float blkMask = pow(1.0 - clamp(lumaPre / 0.30, 0.0, 1.0), 2.0);
                float shdMask = pow(1.0 - clamp(lumaPre / 0.55, 0.0, 1.0), 1.6);
                float hiMask = pow(clamp((lumaPre - 0.45) / 0.55, 0.0, 1.0), 1.5);
                float whtMask = pow(clamp((lumaPre - 0.72) / 0.28, 0.0, 1.0), 1.7);
                sdr = clamp(sdr + uBlacks * blkMask * 0.28 + uShadows * shdMask * 0.28 + uHighlights * hiMask * 0.30 + uWhites * whtMask * 0.30, 0.0, 1.0);

                // Hue shift
                if (abs(uHueShiftRad) > 0.008) {
                    sdr = clamp(rotateHue(sdr, uHueShiftRad), 0.0, 1.0);
                }

                // Adaptive vibrance + saturation + monochrome
                float maxCh = max(max(sdr.r, sdr.g), sdr.b);
                float minCh = min(min(sdr.r, sdr.g), sdr.b);
                float chroma = clamp(maxCh - minCh, 0.0, 1.0);
                float effSat = clamp((uSaturationBoost + uDehaze * 0.14) * (1.0 + uVibrance * (1.0 - chroma)), 0.0, 2.2);
                float lumaSdr = dot(sdr, vec3(0.2126, 0.7152, 0.0722));
                sdr = max(mix(vec3(lumaSdr), sdr, effSat), vec3(0.0));
                if (uMonochrome > 0.005) {
                    float lM = dot(sdr, vec3(0.2126, 0.7152, 0.0722));
                    sdr = mix(sdr, vec3(lM), clamp(uMonochrome, 0.0, 1.0));
                }

                // Split toning
                if (uShadowTintAmt > 0.005 || uHighlightTintAmt > 0.005) {
                    float lSplit = clamp(dot(sdr, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
                    float pivot = clamp(0.5 - uSplitBalance * 0.25, 0.2, 0.8);
                    float sW = pow(1.0 - clamp(lSplit / pivot, 0.0, 1.0), 1.4) * uShadowTintAmt * 0.24;
                    float hW = pow(clamp((lSplit - pivot) / (1.0 - pivot), 0.0, 1.0), 1.3) * uHighlightTintAmt * 0.24;
                    sdr = max(sdr + (uShadowTintRgb - 0.5) * sW + (uHighlightTintRgb - 0.5) * hW, vec3(0.0));
                }

                // Matte black fade
                if (uFade > 0.005) {
                    sdr = clamp(uFade * 0.14 + sdr * (1.0 - uFade * 0.10), 0.0, 1.0);
                }

                // Vignette & film grain
                if (abs(uVignette) > 0.005) {
                    vec2 ndc = (vTexCoord - 0.5) * 2.0;
                    float dist = length(ndc);
                    float vMask = pow(clamp((dist - 0.45) / 0.95, 0.0, 1.0), 1.6);
                    sdr = clamp(sdr * clamp(1.0 - uVignette * vMask * 0.65, 0.15, 1.5), 0.0, 1.0);
                }
                if (uGrain > 0.005) {
                    float g = grainNoise(gl_FragCoord.xy, uGrainSeed) * uGrain * 0.10;
                    sdr = clamp(sdr + g, 0.0, 1.0);
                }

                vec3 lin709 = bt709ToLinear(sdr);
                vec3 lin2020 = bt709ToBt2020(lin709);
                float luma = dot(lin2020, vec3(0.2627, 0.6780, 0.0593));

                // Smooth specular shoulder expansion for HDR headroom
                float knee = 0.62;
                float boostT = clamp((luma - knee) / (1.0 - knee), 0.0, 1.0);
                float targetLumaNits = uDiffuseWhiteNits * luma +
                    (uPeakNits - uDiffuseWhiteNits) * pow(boostT, 1.65) * uHighlightStrength;
                float gain = (luma > 1e-4) ? (targetLumaNits / luma) : uDiffuseWhiteNits;
                vec3 nits = clamp(lin2020 * gain, vec3(0.0), vec3(uPeakNits));

                vec3 encoded = (uTransferMode == 1)
                    ? linearToHlg(nits / uPeakNits)
                    : linearToPq(nits);

                fragColor = vec4(clamp(encoded, 0.0, 1.0), 1.0);
            }
        """.trimIndent()
    }
}
