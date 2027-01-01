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
            HdrTargetFormat.DOLBY_VISION_84 -> "HLG"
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
     * Real GLSL ES 3.0 fragment shader for video (samplerExternalOES) or photo motion clip (sampler2D):
     * 1. BT.709 EOTF -> linear light
     * 2. BT.709 -> BT.2020 gamut mapping matrix
     * 3. Inverse tone-mapping to diffuse white 203 nits + smooth specular shoulder up to uPeakNits
     * 4. Encode via ST 2084 PQ (uTransferMode == 0) or ARIB STD-B67 HLG (uTransferMode == 1)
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
            uniform float uPeakNits;
            uniform float uDiffuseWhiteNits;
            uniform float uHighlightStrength;
            uniform float uSaturationBoost;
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
                vec3 lin709 = bt709ToLinear(sdr);
                // Mild creative saturation lift tailored to BT.2020 volume
                float luma709 = dot(lin709, vec3(0.2126, 0.7152, 0.0722));
                lin709 = max(mix(vec3(luma709), lin709, uSaturationBoost), vec3(0.0));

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
