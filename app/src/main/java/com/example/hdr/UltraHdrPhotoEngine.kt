package com.example.hdr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Gainmap
import android.graphics.ImageDecoder
import android.media.MediaCodec
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.Matrix
import android.os.Build
import com.example.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * SDR Photo -> 4K Ultra HDR JPEG (with Android 14+ Gainmap) AND
 * honest "60 fps" Photo export as a real 3-second 4K 60fps HDR Motion Clip.
 */
object UltraHdrPhotoEngine {

    data class PhotoPreviewBundle(
        val sdrPreview: Bitmap,
        val hdrTonePreview: Bitmap,
        val gainmapPreview: Bitmap,
        val sourceWidth: Int,
        val sourceHeight: Int,
        val displayName: String,
    )

    suspend fun loadPhotoBundle(
        context: Context,
        uri: Uri?,
        gainBoostStops: Float,
        grade: ColorGradeParams = ColorGradeParams(),
    ): Result<PhotoPreviewBundle> = withContext(Dispatchers.Default) {
        runCatching {
            val (fullBmp, name) = if (uri == null) {
                val resBmp = BitmapFactory.decodeResource(context.resources, R.drawable.img_sample_hdr_scene)
                    ?: error("Calibration sample drawable could not be decoded.")
                resBmp to "Alpine_Calibration.jpg"
            } else {
                val decoded = decodeUriBitmap(context, uri, maxEdge = 1440)
                val guessedName = uri.lastPathSegment?.substringAfterLast('/') ?: "photo_input.jpg"
                decoded to guessedName
            }

            val preview = scaleToMaxEdge(fullBmp, 960)
            val lift = (gainBoostStops / 2.5f).coerceIn(0.4f, 1.3f)
            val hdrPreview = HdrColorMath.applyGradeToBitmap(preview, grade, hdrHighlightLift = lift)
            val gainmapVis = buildGainmapBitmap(hdrPreview, gainBoostStops, quarterScale = false)

            PhotoPreviewBundle(
                sdrPreview = preview,
                hdrTonePreview = hdrPreview,
                gainmapPreview = gainmapVis,
                sourceWidth = fullBmp.width,
                sourceHeight = fullBmp.height,
                displayName = name,
            )
        }
    }

    suspend fun exportUltraHdrPhoto4k(
        context: Context,
        uri: Uri?,
        displayName: String,
        masteringPreset: MasteringPreset,
        gainBoostStops: Float,
        grade: ColorGradeParams = ColorGradeParams(),
        export4k: Boolean,
        autoSaveToGallery: Boolean,
        onProgress: (ConversionProgress) -> Unit,
    ): Result<HdrVerificationReport> = withContext(Dispatchers.Default) {
        val outputFileName = HdrColorMath.buildOutputFileName(
            originalName = displayName,
            targetFormat = HdrTargetFormat.HDR10,
            extension = "jpg",
            suffixOverride = if (export4k) "UltraHDR_4K" else "UltraHDR",
        )
        val outDir = File(context.cacheDir, "hdr_exports").apply { mkdirs() }
        val outFile = File(outDir, outputFileName)
        if (outFile.exists()) outFile.delete()

        try {
            onProgress(ConversionProgress(PipelinePhase.PROBING, 0.12f, "Decoding source pixels…"))
            coroutineContext.ensureActive()

            val targetEdge = if (export4k) 3840 else 2048
            val baseBitmap = if (uri == null) {
                val raw = BitmapFactory.decodeResource(context.resources, R.drawable.img_sample_hdr_scene)
                    ?: error("Calibration sample missing")
                scaleToMaxEdge(raw, targetEdge)
            } else {
                decodeUriBitmap(context, uri, maxEdge = targetEdge)
            }

            // Apply sharpness & color grading before computing gain map
            val gradedBase = if (grade.isModified) {
                onProgress(ConversionProgress(PipelinePhase.ENCODING, 0.28f, "Applying sharpness & color grade…"))
                HdrColorMath.applyGradeToBitmap(baseBitmap, grade, hdrHighlightLift = 0f)
            } else {
                baseBitmap
            }

            // Ensure ARGB_8888 mutable copy for gain map attachment
            val working = if (gradedBase.config == Bitmap.Config.ARGB_8888 && gradedBase.isMutable) {
                gradedBase
            } else {
                gradedBase.copy(Bitmap.Config.ARGB_8888, true)
            }

            onProgress(ConversionProgress(PipelinePhase.ENCODING, 0.45f, "Computing luminance gain map…"))
            coroutineContext.ensureActive()

            val gainmapBitmap = buildGainmapBitmap(working, gainBoostStops, quarterScale = true)
            var gainmapAttached = false
            val notes = mutableListOf<String>()
            if (grade.isModified) {
                notes += "Applied sharpness (${(grade.sharpness * 100).roundToInt()}%) & color grade before encoding."
            }

            if (Build.VERSION.SDK_INT >= 34) {
                val ratioMax = 2.0.pow(gainBoostStops.toDouble()).toFloat().coerceIn(1.5f, 8.0f)
                val gainmap = Gainmap(gainmapBitmap).apply {
                    setRatioMin(1.0f, 1.0f, 1.0f)
                    setRatioMax(ratioMax, ratioMax, ratioMax)
                    setGamma(1.0f, 1.0f, 1.0f)
                    setEpsilonSdr(1f / 128f, 1f / 128f, 1f / 128f)
                    setEpsilonHdr(1f / 128f, 1f / 128f, 1f / 128f)
                    minDisplayRatioForHdrTransition = 1.0f
                    displayRatioForFullHdr = ratioMax
                }
                working.setGainmap(gainmap)
                gainmapAttached = true
            } else {
                notes += "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) lacks native Ultra HDR Gainmap JPEG encoder (requires Android 14 / API 34+). Exported 4K SDR-compatible master."
            }

            onProgress(ConversionProgress(PipelinePhase.VERIFYING, 0.78f, "Compressing & verifying Gainmap JPEG…"))
            FileOutputStream(outFile).use { fos ->
                check(working.compress(Bitmap.CompressFormat.JPEG, 95, fos)) {
                    "JPEG compression failed"
                }
            }

            var hasGainmapVerified = false
            if (Build.VERSION.SDK_INT >= 34) {
                val checkBmp = BitmapFactory.decodeFile(outFile.absolutePath)
                hasGainmapVerified = checkBmp?.hasGainmap() == true
                checkBmp?.recycle()
                if (hasGainmapVerified) {
                    notes += "Verified true Ultra HDR JPEG: Bitmap.hasGainmap() == true (${working.width}×${working.height})."
                } else {
                    notes += "Gainmap was attached before compress, but decoder did not confirm hasGainmap() on readback."
                }
            }

            var savedUri: String? = null
            var savedOk = false
            if (autoSaveToGallery) {
                onProgress(ConversionProgress(PipelinePhase.SAVING, 0.92f, "Saving to Pictures/LumaHDR…"))
                GallerySaver.savePhoto(context, outFile, outputFileName)
                    .onSuccess {
                        savedUri = it.toString()
                        savedOk = true
                    }
                    .onFailure { notes += "Gallery save error: ${it.message}" }
            }

            onProgress(ConversionProgress(PipelinePhase.DONE, 1f, "Ultra HDR photo ready"))
            Result.success(
                HdrVerificationReport(
                    passed = outFile.length() > 1024L,
                    isTrueHdrEncoded = hasGainmapVerified || gainmapAttached,
                    outputFileName = outputFileName,
                    outputPath = outFile.absolutePath,
                    galleryUri = savedUri,
                    savedToGallery = savedOk,
                    videoMime = "image/jpeg",
                    profileLabel = if (hasGainmapVerified) "Ultra HDR JPEG (Gain Map)" else "4K JPEG",
                    eglBitDepthLabel = if (hasGainmapVerified) "SDR + 8-bit Log Gainmap" else "8-bit sRGB",
                    width = working.width,
                    height = working.height,
                    fps = 0f,
                    bitrateMbps = 0.0,
                    durationMs = 0L,
                    fileSizeBytes = outFile.length(),
                    colorStandardLabel = "sRGB / BT.2020 headroom",
                    colorTransferLabel = if (hasGainmapVerified) "ISO 21496-1 Gain Map" else "sRGB",
                    colorRangeLabel = "Full",
                    hdrStaticInfoPresent = hasGainmapVerified,
                    st2086MaxDisplayNits = masteringPreset.peakNits,
                    st2086MinDisplayNits = 0.005,
                    st2086WhitePointLabel = "D65 (0.3127, 0.3290)",
                    st2086PrimariesLabel = "Ultra HDR Gainmap ratio 2^${String.format("%.1f", gainBoostStops)}",
                    maxCllNits = masteringPreset.maxCllDefault,
                    maxFallNits = masteringPreset.maxFallDefault,
                    hasAudioTrack = false,
                    hasGainMapVerified = hasGainmapVerified,
                    notes = notes,
                )
            )
        } catch (ce: CancellationException) {
            runCatching { outFile.delete() }
            onProgress(ConversionProgress(PipelinePhase.CANCELLED, 0f, "Cancelled"))
            throw ce
        } catch (t: Throwable) {
            runCatching { outFile.delete() }
            onProgress(ConversionProgress(PipelinePhase.ERROR, 0f, t.message ?: "Photo export failed"))
            Result.failure(t)
        }
    }

    /**
     * Honest "60 fps" photo export: renders a real 3-second 60 fps (180 frames)
     * 10-bit HEVC HDR Motion / Live Photo clip with gentle Ken Burns dolly & specular breathing.
     */
    suspend fun exportMotionClip4k60(
        context: Context,
        uri: Uri?,
        displayName: String,
        targetFormat: HdrTargetFormat,
        masteringPreset: MasteringPreset,
        gainBoostStops: Float,
        grade: ColorGradeParams = ColorGradeParams(),
        capabilities: DeviceHdrCapabilities,
        autoSaveToGallery: Boolean,
        onProgress: (ConversionProgress) -> Unit,
    ): Result<HdrVerificationReport> = withContext(Dispatchers.Default) {
        val safeTarget = targetFormat
        val isHlg = safeTarget == HdrTargetFormat.HLG || safeTarget == HdrTargetFormat.DOLBY_VISION_84
        val fps = 60
        val durationSec = 3
        val totalFrames = fps * durationSec

        val outputFileName = HdrColorMath.buildOutputFileName(
            originalName = displayName,
            targetFormat = safeTarget,
            extension = "mp4",
            suffixOverride = "Motion60fps_${safeTarget.id}",
        )
        val outDir = File(context.cacheDir, "hdr_exports").apply { mkdirs() }
        val outFile = File(outDir, outputFileName)
        if (outFile.exists()) outFile.delete()

        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var eglCore: EglHdrCore? = null

        try {
            onProgress(ConversionProgress(PipelinePhase.PROBING, 0.05f, "Loading still frame for 60 fps motion clip…"))
            val srcBmp = if (uri == null) {
                BitmapFactory.decodeResource(context.resources, R.drawable.img_sample_hdr_scene)
                    ?: error("Sample drawable missing")
            } else {
                decodeUriBitmap(context, uri, maxEdge = 3840)
            }

            // Pick 4K 60fps if device hardware supports it, otherwise step down cleanly to best supported res
            val maxEdge = if (capabilities.maxFpsAt4k >= 59.0) 3840 else 1920
            val (outW, outH) = HdrColorMath.computeScaledEvenDimensions(srcBmp.width, srcBmp.height, maxEdge)
            val texBmp = scaleToMaxEdge(srcBmp, maxEdge.coerceAtMost(2560))

            val staticInfoBytes = if (!isHlg) {
                HdrColorMath.buildHdrStaticInfoBytes(
                    maxDisplayNits = masteringPreset.peakNits,
                    minDisplayNits = 0.005,
                    maxCllNits = masteringPreset.maxCllDefault,
                    maxFallNits = masteringPreset.maxFallDefault,
                )
            } else null

            val (createdEncoder, surface) = HdrVideoEngine.createAndConfigureEncoder(
                width = outW,
                height = outH,
                fps = fps,
                targetFormat = safeTarget,
                staticInfoBytes = staticInfoBytes,
                capabilities = capabilities,
            )
            encoder = createdEncoder
            eglCore = EglHdrCore(surface, outW, outH, useExternalOes = false)
            eglCore.uploadBitmap(texBmp)
            encoder.start()

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxerStarted = false
            var trackIdx = -1
            val bufInfo = MediaCodec.BufferInfo()
            val texMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
            // Flip Y for Bitmap -> OpenGL coordinate system
            Matrix.translateM(texMatrix, 0, 0f, 1f, 0f)
            Matrix.scaleM(texMatrix, 0, 1f, -1f, 1f)
            val mvp = FloatArray(16)

            for (frame in 0 until totalFrames) {
                coroutineContext.ensureActive()
                val t = frame.toFloat() / (totalFrames - 1).coerceAtLeast(1)
                // Smooth cinematic Ken Burns zoom (1.00 -> 1.07) + subtle drift
                val ease = t * t * (3f - 2f * t)
                val scale = 1.0f + 0.07f * ease
                val panX = sin(t * Math.PI).toFloat() * 0.012f
                val panY = (cos(t * Math.PI).toFloat() - 1f) * 0.008f
                Matrix.setIdentityM(mvp, 0)
                Matrix.translateM(mvp, 0, panX, panY, 0f)
                Matrix.scaleM(mvp, 0, scale, scale, 1f)

                val ptsNs = (frame * 1_000_000_000L) / fps
                val dynamicHighlight = (gainBoostStops / 2.2f).coerceIn(0.65f, 1.3f) *
                    (0.96f + 0.08f * sin(t * Math.PI * 2.0).toFloat())

                eglCore.drawFrame(
                    texMatrix = texMatrix,
                    mvpMatrix = mvp,
                    peakNits = masteringPreset.peakNits.toFloat(),
                    highlightStrength = dynamicHighlight,
                    saturationBoost = grade.saturationBoost,
                    grade = grade,
                    isHlg = isHlg,
                    presentationTimeNs = ptsNs,
                    grainSeed = ((frame * 0.618034f) % 10f),
                )

                // Drain encoder outputs
                var outIdx = encoder.dequeueOutputBuffer(bufInfo, 0)
                while (outIdx != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        trackIdx = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    } else if (outIdx >= 0) {
                        val encData = encoder.getOutputBuffer(outIdx)!!
                        if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) bufInfo.size = 0
                        if (bufInfo.size > 0 && muxerStarted) {
                            encData.position(bufInfo.offset)
                            encData.limit(bufInfo.offset + bufInfo.size)
                            muxer.writeSampleData(trackIdx, encData, bufInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                    }
                    outIdx = encoder.dequeueOutputBuffer(bufInfo, 0)
                }

                if (frame % 6 == 0 || frame == totalFrames - 1) {
                    onProgress(
                        ConversionProgress(
                            phase = PipelinePhase.ENCODING,
                            fraction = 0.08f + (frame.toFloat() / totalFrames) * 0.78f,
                            detail = "Frame ${frame + 1}/$totalFrames · ${outW}×${outH} @ 60 fps",
                            framesProcessed = frame + 1,
                            totalFrames = totalFrames,
                        )
                    )
                }
            }

            encoder.signalEndOfInputStream()
            var drainDone = false
            while (!drainDone) {
                val outIdx = encoder.dequeueOutputBuffer(bufInfo, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !muxerStarted) {
                    trackIdx = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                    muxerStarted = true
                } else if (outIdx >= 0) {
                    val encData = encoder.getOutputBuffer(outIdx)!!
                    if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) bufInfo.size = 0
                    if (bufInfo.size > 0 && muxerStarted) {
                        encData.position(bufInfo.offset)
                        encData.limit(bufInfo.offset + bufInfo.size)
                        muxer.writeSampleData(trackIdx, encData, bufInfo)
                    }
                    encoder.releaseOutputBuffer(outIdx, false)
                    if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        drainDone = true
                    }
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    drainDone = true
                }
            }

            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
            muxer = null

            onProgress(ConversionProgress(PipelinePhase.VERIFYING, 0.90f, "Verifying 60 fps HDR motion clip…"))
            val rawReport = HdrVideoVerifier.verify(
                outputFile = outFile,
                requestedFormat = safeTarget,
                eglBitDepthLabel = eglCore.bitDepthLabel,
                expectedStaticInfoBytes = staticInfoBytes,
            )

            val extraNotes = rawReport.notes.toMutableList()
            if (maxEdge < 3840) {
                extraNotes += "Encoder reported max 60 fps below 4K on this device; exported cleanly at ${outW}×${outH} @ 60 fps."
            }
            extraNotes += "Built as a 3-second 60 fps Motion/Live Photo clip because still photographs have no native frame rate."

            var savedUri: String? = null
            var savedOk = false
            if (autoSaveToGallery && rawReport.passed) {
                onProgress(ConversionProgress(PipelinePhase.SAVING, 0.96f, "Saving to Movies/LumaHDR…"))
                GallerySaver.saveVideo(context, outFile, outputFileName)
                    .onSuccess {
                        savedUri = it.toString()
                        savedOk = true
                    }
                    .onFailure { extraNotes += "Gallery save failed: ${it.message}" }
            }

            onProgress(ConversionProgress(PipelinePhase.DONE, 1f, "3s 60 fps HDR motion clip ready"))
            Result.success(rawReport.copy(galleryUri = savedUri, savedToGallery = savedOk, notes = extraNotes))
        } catch (ce: CancellationException) {
            runCatching { outFile.delete() }
            onProgress(ConversionProgress(PipelinePhase.CANCELLED, 0f, "Cancelled"))
            throw ce
        } catch (t: Throwable) {
            runCatching { outFile.delete() }
            onProgress(ConversionProgress(PipelinePhase.ERROR, 0f, t.message ?: "Motion clip failed"))
            Result.failure(t)
        } finally {
            runCatching { eglCore?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { muxer?.release() }
        }
    }

    private fun decodeUriBitmap(context: Context, uri: Uri, maxEdge: Int): Bitmap {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val (w, h) = HdrColorMath.computeScaledEvenDimensions(info.size.width, info.size.height, maxEdge)
                decoder.setTargetSize(w, h)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > maxEdge * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: error("Unable to decode selected photo")
            scaleToMaxEdge(decoded, maxEdge)
        }
    }

    private fun scaleToMaxEdge(src: Bitmap, maxEdge: Int): Bitmap {
        val (w, h) = HdrColorMath.computeScaledEvenDimensions(src.width, src.height, maxEdge)
        return if (w == src.width && h == src.height) src else Bitmap.createScaledBitmap(src, w, h, true)
    }

    /** Builds a luminance-based single-channel gain map bitmap (saved in RGB grayscale for API 34 compatibility). */
    private fun buildGainmapBitmap(src: Bitmap, boostStops: Float, quarterScale: Boolean): Bitmap {
        val targetW = if (quarterScale) (src.width / 2).coerceAtLeast(32) else src.width
        val targetH = if (quarterScale) (src.height / 2).coerceAtLeast(32) else src.height
        val work = if (targetW == src.width && targetH == src.height) src else Bitmap.createScaledBitmap(src, targetW, targetH, true)
        val pixels = IntArray(work.width * work.height)
        work.getPixels(pixels, 0, work.width, 0, 0, work.width, work.height)
        val out = IntArray(pixels.size)
        val strength = (boostStops / 3.0f).coerceIn(0.35f, 1.0f)

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
            // Highlight-weighted gain curve: shadows near 0 gain, specular highlights near max gain
            val t = ((luma - 0.30f) / 0.70f).coerceIn(0f, 1f)
            val gainVal = (t.pow(1.45f) * strength * 255f).roundToInt().coerceIn(0, 255)
            out[i] = Color.argb(255, gainVal, gainVal, gainVal)
        }
        return Bitmap.createBitmap(out, work.width, work.height, Bitmap.Config.ARGB_8888)
    }

    /** Renders a visually accurate local preview simulating lifted HDR highlight contrast & BT.2020 warmth. */
    private fun buildHdrPreviewBitmap(src: Bitmap, boostStops: Float): Bitmap {
        val pixels = IntArray(src.width * src.height)
        src.getPixels(pixels, 0, src.width, 0, 0, src.width, src.height)
        val out = IntArray(pixels.size)
        val lift = (boostStops / 2.5f).coerceIn(0.4f, 1.3f)

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
            // Subtle micro-contrast + specular pop + shadow depth
            val sCurve = if (luma > 0.55f) {
                1f + ((luma - 0.55f) / 0.45f).pow(1.3f) * 0.24f * lift
            } else {
                0.94f + 0.06f * (luma / 0.55f)
            }
            val nr = ((luma + (r - luma) * 1.14f) * sCurve * 255f).roundToInt().coerceIn(0, 255)
            val ng = ((luma + (g - luma) * 1.14f) * sCurve * 255f).roundToInt().coerceIn(0, 255)
            val nb = ((luma + (b - luma) * 1.14f) * sCurve * 255f).roundToInt().coerceIn(0, 255)
            out[i] = Color.argb(255, nr, ng, nb)
        }
        return Bitmap.createBitmap(out, src.width, src.height, Bitmap.Config.ARGB_8888)
    }
}
