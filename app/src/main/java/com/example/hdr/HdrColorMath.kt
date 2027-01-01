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

    /**
     * Applies identical sharpness (unsharp mask) and color grading math to a Bitmap
     * for accurate Video before/after scrubbing, Photo Studio previews, and 4K exports.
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
        val sat = grade.saturationBoost
        val vib = grade.vibrance
        val temp = grade.temperature
        val tint = grade.tint
        val shadowAdj = grade.shadows
        val sharpAmt = grade.sharpness * 1.15f
        val rGain = (1f + temp * 0.18f + tint * 0.08f).coerceIn(0.65f, 1.4f)
        val gGain = (1f - tint * 0.12f).coerceIn(0.75f, 1.25f)
        val bGain = (1f - temp * 0.18f + tint * 0.08f).coerceIn(0.65f, 1.4f)

        // Optional 5-tap unsharp mask pass on RGB buffer
        val workingR = FloatArray(w * h)
        val workingG = FloatArray(w * h)
        val workingB = FloatArray(w * h)
        for (i in inPx.indices) {
            val c = inPx[i]
            workingR[i] = ((c shr 16) and 0xFF) / 255f
            workingG[i] = ((c shr 8) and 0xFF) / 255f
            workingB[i] = (c and 0xFF) / 255f
        }

        val doSharp = sharpAmt > 0.01f && w > 2 && h > 2
        for (y in 0 until h) {
            val rowOff = y * w
            val yUp = if (y > 0) y - 1 else 0
            val yDn = if (y < h - 1) y + 1 else h - 1
            for (x in 0 until w) {
                val i = rowOff + x
                var r = workingR[i]
                var g = workingG[i]
                var b = workingB[i]

                if (doSharp) {
                    val xL = if (x > 0) x - 1 else 0
                    val xR = if (x < w - 1) x + 1 else w - 1
                    val avgR = (workingR[yUp * w + x] + workingR[yDn * w + x] + workingR[rowOff + xL] + workingR[rowOff + xR]) * 0.25f
                    val avgG = (workingG[yUp * w + x] + workingG[yDn * w + x] + workingG[rowOff + xL] + workingG[rowOff + xR]) * 0.25f
                    val avgB = (workingB[yUp * w + x] + workingB[yDn * w + x] + workingB[rowOff + xL] + workingB[rowOff + xR]) * 0.25f
                    r = (r + (r - avgR) * sharpAmt).coerceIn(0f, 1f)
                    g = (g + (g - avgG) * sharpAmt).coerceIn(0f, 1f)
                    b = (b + (b - avgB) * sharpAmt).coerceIn(0f, 1f)
                }

                // Exposure & white balance (temperature + tint)
                r = (r * expMul * rGain).coerceAtLeast(0f)
                g = (g * expMul * gGain).coerceAtLeast(0f)
                b = (b * expMul * bGain).coerceAtLeast(0f)

                // Contrast around mid-gray pivot
                r = ((r - 0.5f) * contrast + 0.5f).coerceIn(0f, 1.3f)
                g = ((g - 0.5f) * contrast + 0.5f).coerceIn(0f, 1.3f)
                b = ((b - 0.5f) * contrast + 0.5f).coerceIn(0f, 1.3f)

                // Shadows lift/depth
                val lumaPre = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1.3f)
                if (kotlin.math.abs(shadowAdj) > 0.005f) {
                    val mask = (1f - (lumaPre / 0.55f).coerceIn(0f, 1f)).pow(1.6f)
                    val delta = shadowAdj * mask * 0.28f
                    r = (r + delta).coerceAtLeast(0f)
                    g = (g + delta).coerceAtLeast(0f)
                    b = (b + delta).coerceAtLeast(0f)
                }

                // Vibrance (adaptive saturation boost protecting high-chroma pixels) + Saturation
                val maxCh = maxOf(r, g, b)
                val minCh = minOf(r, g, b)
                val chroma = (maxCh - minCh).coerceIn(0f, 1f)
                val effSat = (sat * (1f + vib * (1f - chroma))).coerceIn(0f, 2.2f)
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = (luma + (r - luma) * effSat).coerceAtLeast(0f)
                g = (luma + (g - luma) * effSat).coerceAtLeast(0f)
                b = (luma + (b - luma) * effSat).coerceAtLeast(0f)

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
     * 1. 5-tap unsharp mask sharpness
     * 2. BT.709 EOTF -> linear light + exposure / WB (temp, tint) / contrast / shadows / vibrance / saturation
     * 3. BT.709 -> BT.2020 gamut mapping matrix
     * 4. Inverse tone-mapping to diffuse white 203 nits + smooth specular shoulder up to uPeakNits
     * 5. Encode via ST 2084 PQ (uTransferMode == 0) or ARIB STD-B67 HLG (uTransferMode == 1)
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
            uniform float uExposureMul;
            uniform float uContrast;
            uniform float uVibrance;
            uniform float uTemperature;
            uniform float uTint;
            uniform float uShadows;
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

            void main() {
                vec3 sdr = texture(uTexture, vTexCoord).rgb;

                // 5-tap unsharp mask sharpness
                if (uSharpness > 0.01) {
                    vec3 n = texture(uTexture, vTexCoord + vec2(0.0, uTexelSize.y)).rgb;
                    vec3 s = texture(uTexture, vTexCoord - vec2(0.0, uTexelSize.y)).rgb;
                    vec3 e = texture(uTexture, vTexCoord + vec2(uTexelSize.x, 0.0)).rgb;
                    vec3 w = texture(uTexture, vTexCoord - vec2(uTexelSize.x, 0.0)).rgb;
                    vec3 blur = (n + s + e + w) * 0.25;
                    sdr = clamp(sdr + (sdr - blur) * (uSharpness * 1.15), 0.0, 1.0);
                }

                // Exposure, temperature, tint, contrast, shadows in display-referred domain
                vec3 wb = vec3(
                    clamp(1.0 + uTemperature * 0.18 + uTint * 0.08, 0.65, 1.4),
                    clamp(1.0 - uTint * 0.12, 0.75, 1.25),
                    clamp(1.0 - uTemperature * 0.18 + uTint * 0.08, 0.65, 1.4)
                );
                sdr = max(sdr * uExposureMul * wb, vec3(0.0));
                sdr = clamp((sdr - 0.5) * uContrast + 0.5, 0.0, 1.0);
                float lumaPre = dot(sdr, vec3(0.2126, 0.7152, 0.0722));
                float shadowMask = pow(1.0 - clamp(lumaPre / 0.55, 0.0, 1.0), 1.6);
                sdr = clamp(sdr + uShadows * shadowMask * 0.28, 0.0, 1.0);

                vec3 lin709 = bt709ToLinear(sdr);
                // Adaptive vibrance + saturation lift tailored to BT.2020 volume
                float maxCh = max(max(lin709.r, lin709.g), lin709.b);
                float minCh = min(min(lin709.r, lin709.g), lin709.b);
                float chroma = clamp(maxCh - minCh, 0.0, 1.0);
                float effSat = clamp(uSaturationBoost * (1.0 + uVibrance * (1.0 - chroma)), 0.0, 2.2);
                float luma709 = dot(lin709, vec3(0.2126, 0.7152, 0.0722));
                lin709 = max(mix(vec3(luma709), lin709, effSat), vec3(0.0));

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
