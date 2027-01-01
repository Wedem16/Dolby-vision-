package com.example

import com.example.hdr.ColorGradeParams
import com.example.hdr.GradePreset
import com.example.hdr.HdrColorMath
import com.example.hdr.HdrTargetFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HdrColorMathTest {

    @Test
    fun st2086StaticInfo_roundTripsPrimariesAndLuminance() {
        val bytes = HdrColorMath.buildHdrStaticInfoBytes(
            maxDisplayNits = 1000,
            minDisplayNits = 0.005,
            maxCllNits = 950,
            maxFallNits = 380,
        )
        assertEquals(25, bytes.size)
        val parsed = HdrColorMath.parseHdrStaticInfoBytes(bytes)
        assertNotNull(parsed)
        parsed!!
        assertEquals(0, parsed.typeId)
        assertEquals(1000, parsed.maxDisplayLuminanceNits)
        assertEquals(0.005, parsed.minDisplayLuminanceNits, 0.0002)
        assertEquals(950, parsed.maxCllNits)
        assertEquals(380, parsed.maxFallNits)
        assertTrue(HdrColorMath.verifyPrimariesCloseToP3(parsed))
    }

    @Test
    fun pqAndHlgCurves_areMonotonicAndBounded() {
        val pq0 = HdrColorMath.nitsToPq(0.0)
        val pq100 = HdrColorMath.nitsToPq(100.0)
        val pq1000 = HdrColorMath.nitsToPq(1000.0)
        val pq10000 = HdrColorMath.nitsToPq(10000.0)
        assertEquals(0.0, pq0, 1e-6)
        assertTrue(pq100 > 0.5 && pq100 < 0.52) // ~0.5081
        assertTrue(pq1000 > 0.74 && pq1000 < 0.76) // ~0.7518
        assertEquals(1.0, pq10000, 1e-4)

        val hlg0 = HdrColorMath.linearToHlg(0.0)
        val hlgMid = HdrColorMath.linearToHlg(0.25)
        val hlg1 = HdrColorMath.linearToHlg(1.0)
        assertEquals(0.0, hlg0, 1e-6)
        assertTrue(hlgMid > hlg0 && hlgMid < hlg1)
        assertEquals(1.0, hlg1, 1e-3)
    }

    @Test
    fun bt709ToBt2020_preservesD65WhiteNeutrality() {
        val mapped = HdrColorMath.mapBt709ToBt2020(1f, 1f, 1f)
        assertEquals(1.0f, mapped[0], 0.002f)
        assertEquals(1.0f, mapped[1], 0.002f)
        assertEquals(1.0f, mapped[2], 0.002f)
    }

    @Test
    fun buildOutputFileName_neverMatchesOriginalName() {
        val orig = "clip_sunset.mp4"
        val out = HdrColorMath.buildOutputFileName(orig, HdrTargetFormat.HDR10, "mp4")
        assertNotEquals(orig, out)
        assertTrue(out.contains("HDR10"))
        assertTrue(out.endsWith(".mp4"))
    }

    @Test
    fun buildOutputFileName_includesDv84TagAndPreservesOriginal() {
        val orig = "clip_sunset.mp4"
        val out = HdrColorMath.buildOutputFileName(orig, HdrTargetFormat.DOLBY_VISION_84, "mp4")
        assertNotEquals(orig, out)
        assertTrue(out.contains("DV84"))
        assertTrue(out.endsWith(".mp4"))
    }

    @Test
    fun computeScaledEvenDimensions_preservesAspectAndEvenAlignment() {
        val (w, h) = HdrColorMath.computeScaledEvenDimensions(4032, 3024, 3840)
        assertEquals(3840, w)
        assertEquals(2880, h)
        assertEquals(0, w % 2)
        assertEquals(0, h % 2)
        assertTrue(HdrTargetFormat.DOLBY_VISION_84.isSupportedFree)
        assertFalse(HdrTargetFormat.DOLBY_VISION_84.requiresLicense)
        assertTrue(HdrTargetFormat.HDR10.isSupportedFree)
    }

    @Test
    fun colorGradeParams_detectsModifiedStateAndPresets() {
        val neutral = ColorGradeParams()
        assertFalse(neutral.isModified)
        assertTrue(GradePreset.CRISP_4K.params.isModified)
        assertTrue(GradePreset.CRISP_4K.params.sharpness > 0f)
        assertTrue(GradePreset.CINEMA.params.isModified)
        assertTrue(GradePreset.TEAL_ORANGE.params.shadowTintAmt > 0f)
        assertTrue(GradePreset.TEAL_ORANGE.params.highlightTintAmt > 0f)
        assertTrue(GradePreset.COOL_NOIR.params.monochrome == 1f)
        assertTrue(GradePreset.FILM_WARM.params.grain > 0f)
        assertTrue(neutral.copy(clarity = 0.25f).isModified)
        assertTrue(neutral.copy(hueShiftDeg = 15f).isModified)
        assertTrue(neutral.copy(vignette = 0.3f).isModified)
    }

    @Test
    fun hueHelpers_returnExactPrimariesAndPreserveNeutralAxis() {
        val red = HdrColorMath.hueDegToRgb(0f)
        assertEquals(1f, red[0], 0.001f)
        assertEquals(0f, red[1], 0.001f)
        assertEquals(0f, red[2], 0.001f)

        val cyan = HdrColorMath.hueDegToRgb(180f)
        assertEquals(0f, cyan[0], 0.001f)
        assertEquals(1f, cyan[1], 0.001f)
        assertEquals(1f, cyan[2], 0.001f)

        // Neutral gray/white must stay neutral under any hue rotation
        val m = HdrColorMath.buildHueRotationMatrix(73f)
        val r = m[0] + m[1] + m[2]
        val g = m[3] + m[4] + m[5]
        val b = m[6] + m[7] + m[8]
        assertEquals(1f, r, 0.001f)
        assertEquals(1f, g, 0.001f)
        assertEquals(1f, b, 0.001f)
    }
}
