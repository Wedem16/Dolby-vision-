package com.example.hdr

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.Matrix
import android.provider.OpenableColumns
import android.view.Surface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Real SDR -> HDR10 / HLG video conversion engine using Android MediaExtractor,
 * hardware MediaCodec (10-bit HEVC BT.2020 PQ/HLG when supported), EglHdrCore GPU shader,
 * audio passthrough, cooperative cancellation, post-encode verification, and MediaStore IS_PENDING save.
 * Never overwrites the original source file.
 */
object HdrVideoEngine {

    suspend fun probeVideo(context: Context, uri: Uri): Result<VideoMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "video_input.mp4"
            var fileSize = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !c.isNull(nameIdx)) displayName = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) fileSize = c.getLong(sizeIdx)
                }
            }

            val extractor = MediaExtractor()
            var width = 0
            var height = 0
            var durationMs = 0L
            var fps = 30f
            var mime = "video/unknown"
            var colorStd = -1
            var colorTrf = -1
            var colorRng = -1
            var hasAudio = false

            try {
                extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val trackMime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (trackMime.startsWith("video/") && width == 0) {
                        mime = trackMime
                        if (fmt.containsKey(MediaFormat.KEY_WIDTH)) width = fmt.getInteger(MediaFormat.KEY_WIDTH)
                        if (fmt.containsKey(MediaFormat.KEY_HEIGHT)) height = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                        if (fmt.containsKey(MediaFormat.KEY_DURATION)) durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000L
                        if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) fps = fmt.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                        if (fmt.containsKey(MediaFormat.KEY_COLOR_STANDARD)) colorStd = fmt.getInteger(MediaFormat.KEY_COLOR_STANDARD)
                        if (fmt.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) colorTrf = fmt.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                        if (fmt.containsKey(MediaFormat.KEY_COLOR_RANGE)) colorRng = fmt.getInteger(MediaFormat.KEY_COLOR_RANGE)
                    } else if (trackMime.startsWith("audio/")) {
                        hasAudio = true
                    }
                }
            } finally {
                runCatching { extractor.release() }
            }

            val retriever = MediaMetadataRetriever()
            var rotation = 0
            var bitrate = 0L
            try {
                retriever.setDataSource(context, uri)
                rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
                if (durationMs <= 0L) {
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                }
                if (width == 0) {
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1920
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1080
                }
            } finally {
                runCatching { retriever.release() }
            }

            val isAlreadyHdr = colorTrf == MediaFormat.COLOR_TRANSFER_ST2084 ||
                colorTrf == MediaFormat.COLOR_TRANSFER_HLG

            VideoMetadata(
                uri = uri,
                displayName = displayName,
                width = width,
                height = height,
                durationMs = durationMs,
                fps = fps.coerceAtLeast(1f),
                bitrateBps = bitrate,
                codecMime = mime,
                rotationDegrees = rotation,
                colorStandardLabel = HdrVideoVerifier.colorStandardName(colorStd),
                colorTransferLabel = HdrVideoVerifier.colorTransferName(colorTrf),
                colorRangeLabel = HdrVideoVerifier.colorRangeName(colorRng),
                fileSizeBytes = fileSize,
                isAlreadyHdr = isAlreadyHdr,
                hasAudio = hasAudio,
            )
        }
    }

    suspend fun extractVideoFrame(
        context: Context,
        uri: Uri,
        timeMs: Long,
        maxEdge: Int = 960,
    ): Result<android.graphics.Bitmap> = withContext(Dispatchers.IO) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val timeUs = (timeMs.coerceAtLeast(0L)) * 1000L
                val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: error("Could not extract frame at ${timeMs}ms")
                val (w, h) = HdrColorMath.computeScaledEvenDimensions(raw.width, raw.height, maxEdge)
                val scaled = if (w == raw.width && h == raw.height) {
                    raw
                } else {
                    android.graphics.Bitmap.createScaledBitmap(raw, w, h, true).also {
                        if (it !== raw) raw.recycle()
                    }
                }
                scaled
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    suspend fun convertVideo(
        context: Context,
        metadata: VideoMetadata,
        targetFormat: HdrTargetFormat,
        masteringPreset: MasteringPreset,
        highlightStrength: Float,
        saturationBoost: Float,
        grade: ColorGradeParams = ColorGradeParams(
            highlightStrength = highlightStrength,
            saturationBoost = saturationBoost,
        ),
        keepAudio: Boolean,
        autoSaveToGallery: Boolean,
        capabilities: DeviceHdrCapabilities,
        onProgress: (ConversionProgress) -> Unit,
    ): Result<HdrVerificationReport> = withContext(Dispatchers.Default) {
        val outputFileName = HdrColorMath.buildOutputFileName(metadata.displayName, targetFormat, "mp4")
        val workDir = File(context.cacheDir, "hdr_exports").apply { mkdirs() }
        val tempOutputFile = File(workDir, outputFileName)
        if (tempOutputFile.exists()) tempOutputFile.delete()

        val isHlg = targetFormat == HdrTargetFormat.HLG || targetFormat == HdrTargetFormat.DOLBY_VISION_84
        val isDv84 = targetFormat == HdrTargetFormat.DOLBY_VISION_84
        val maxEdge = max(capabilities.maxHevcWidth, capabilities.maxHevcHeight).coerceAtLeast(1920)
        val fpsInt = metadata.fps.roundToInt().coerceIn(24, 60)
        val staticInfoBytes = if (!isHlg) {
            HdrColorMath.buildHdrStaticInfoBytes(
                maxDisplayNits = masteringPreset.peakNits,
                minDisplayNits = 0.005,
                maxCllNits = masteringPreset.maxCllDefault,
                maxFallNits = masteringPreset.maxFallDefault,
            )
        } else null

        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var eglCore: EglHdrCore? = null
        var decoderSurface: Surface? = null
        var decoderSurfaceTexture: SurfaceTexture? = null
        var eglBitDepth = "8-bit RGBA8"

        try {
            onProgress(ConversionProgress(PipelinePhase.PROBING, 0.04f, "Preparing hardware pipeline…"))
            coroutineContext.ensureActive()

            videoExtractor = MediaExtractor().apply { setDataSource(context, metadata.uri, null) }
            val videoTrackIdx = (0 until videoExtractor.trackCount).firstOrNull {
                videoExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("Source video contains no video track.")
            videoExtractor.selectTrack(videoTrackIdx)
            val inputVideoFormat = videoExtractor.getTrackFormat(videoTrackIdx)
            val inputMime = inputVideoFormat.getString(MediaFormat.KEY_MIME) ?: error("Missing video MIME")
            val formatRotation = if (inputVideoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                inputVideoFormat.getInteger(MediaFormat.KEY_ROTATION)
            } else {
                0
            }
            val effectiveRotation = ((if (metadata.rotationDegrees != 0) metadata.rotationDegrees else formatRotation) % 360 + 360) % 360
            val isSideways = effectiveRotation == 90 || effectiveRotation == 270
            val rawWidth = if (inputVideoFormat.containsKey(MediaFormat.KEY_WIDTH)) {
                inputVideoFormat.getInteger(MediaFormat.KEY_WIDTH)
            } else {
                metadata.width
            }
            val rawHeight = if (inputVideoFormat.containsKey(MediaFormat.KEY_HEIGHT)) {
                inputVideoFormat.getInteger(MediaFormat.KEY_HEIGHT)
            } else {
                metadata.height
            }
            val displayWidth = if (isSideways) rawHeight else rawWidth
            val displayHeight = if (isSideways) rawWidth else rawHeight
            val (outWidth, outHeight) = HdrColorMath.computeScaledEvenDimensions(
                srcWidth = displayWidth,
                srcHeight = displayHeight,
                maxLongEdge = maxEdge.coerceAtMost(3840),
            )

            // Optional audio passthrough track
            var audioTrackIndex = -1
            var inputAudioFormat: MediaFormat? = null
            if (keepAudio && metadata.hasAudio) {
                audioExtractor = MediaExtractor().apply { setDataSource(context, metadata.uri, null) }
                audioTrackIndex = (0 until audioExtractor.trackCount).firstOrNull {
                    audioExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: -1
                if (audioTrackIndex >= 0) {
                    audioExtractor.selectTrack(audioTrackIndex)
                    inputAudioFormat = audioExtractor.getTrackFormat(audioTrackIndex)
                }
            }

            // Configure best available encoder (HEVC 10-bit HDR10 -> HEVC Main10 -> HEVC -> AVC fallback)
            val (createdEncoder, encoderInputSurface) = createAndConfigureEncoder(
                width = outWidth,
                height = outHeight,
                fps = fpsInt,
                targetFormat = targetFormat,
                staticInfoBytes = staticInfoBytes,
                capabilities = capabilities,
            )
            encoder = createdEncoder
            eglCore = EglHdrCore(
                outputSurface = encoderInputSurface,
                outputWidth = outWidth,
                outputHeight = outHeight,
                useExternalOes = true,
            )
            eglBitDepth = eglCore.bitDepthLabel

            decoderSurfaceTexture = SurfaceTexture(eglCore.externalTextureId)
            val frameSync = Object()
            var frameAvailable = false
            decoderSurfaceTexture.setOnFrameAvailableListener {
                synchronized(frameSync) {
                    frameAvailable = true
                    frameSync.notifyAll()
                }
            }
            decoderSurface = Surface(decoderSurfaceTexture)

            decoder = MediaCodec.createDecoderByType(inputMime).apply {
                configure(inputVideoFormat, decoderSurface, null, 0)
                start()
            }
            encoder.start()

            muxer = MediaMuxer(tempOutputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            // Encoded frames are rendered upright to (outWidth, outHeight), so orientation hint stays 0
            // to prevent double-rotation and aspect-ratio stretching in gallery players.

            var muxerStarted = false
            var muxerVideoTrack = -1
            var muxerAudioTrack = -1
            var audioDone = inputAudioFormat == null
            val audioBuffer = ByteBuffer.allocate(256 * 1024)
            val audioBufferInfo = MediaCodec.BufferInfo()

            val bufferInfo = MediaCodec.BufferInfo()
            val texMatrix = FloatArray(16)
            val mvpMatrix = FloatArray(16)
            var inputDone = false
            var decodeDone = false
            var encodeDone = false
            val estTotalFrames = max(1, ((metadata.durationMs / 1000f) * fpsInt).roundToInt())
            var framesRendered = 0

            onProgress(
                ConversionProgress(
                    phase = PipelinePhase.ENCODING,
                    fraction = 0.08f,
                    detail = "${outWidth}×${outHeight} · ${targetFormat.title} · $eglBitDepth",
                    framesProcessed = 0,
                    totalFrames = estTotalFrames,
                )
            )

            while (!encodeDone) {
                coroutineContext.ensureActive()

                // Feed decoder
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = videoExtractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, videoExtractor.sampleTime, 0)
                            videoExtractor.advance()
                        }
                    }
                }

                // Drain decoder -> render via GLSL HDR shader -> encoder input Surface
                if (!decodeDone) {
                    val outIdx = decoder.dequeueOutputBuffer(bufferInfo, 10_000)
                    when {
                        outIdx >= 0 -> {
                            val doRender = bufferInfo.size > 0
                            decoder.releaseOutputBuffer(outIdx, doRender)
                            if (doRender) {
                                synchronized(frameSync) {
                                    val deadline = System.currentTimeMillis() + 500
                                    while (!frameAvailable && System.currentTimeMillis() < deadline) {
                                        frameSync.wait(100)
                                    }
                                    frameAvailable = false
                                }
                                decoderSurfaceTexture.updateTexImage()
                                decoderSurfaceTexture.getTransformMatrix(texMatrix)
                                Matrix.setIdentityM(mvpMatrix, 0)
                                val texAxisSwapped = abs(texMatrix[1]) > abs(texMatrix[0])
                                val texRotated180 = !texAxisSwapped && texMatrix[0] < 0f && texMatrix[5] > 0f
                                when (effectiveRotation) {
                                    90 -> if (!texAxisSwapped) Matrix.rotateM(mvpMatrix, 0, -90f, 0f, 0f, 1f)
                                    270 -> if (!texAxisSwapped) Matrix.rotateM(mvpMatrix, 0, 90f, 0f, 0f, 1f)
                                    180 -> if (!texRotated180) Matrix.rotateM(mvpMatrix, 0, 180f, 0f, 0f, 1f)
                                }
                                eglCore.drawFrame(
                                    texMatrix = texMatrix,
                                    mvpMatrix = mvpMatrix,
                                    peakNits = masteringPreset.peakNits.toFloat(),
                                    diffuseWhiteNits = 203f,
                                    highlightStrength = highlightStrength,
                                    saturationBoost = saturationBoost,
                                    grade = grade,
                                    isHlg = isHlg,
                                    presentationTimeNs = bufferInfo.presentationTimeUs * 1000L,
                                    grainSeed = ((framesRendered * 0.618034f) % 10f),
                                )
                                framesRendered++
                                val frac = (bufferInfo.presentationTimeUs / 1000f / max(1L, metadata.durationMs).toFloat())
                                    .coerceIn(0f, 0.99f)
                                if (framesRendered % 3 == 0 || framesRendered == 1) {
                                    onProgress(
                                        ConversionProgress(
                                            phase = PipelinePhase.ENCODING,
                                            fraction = 0.08f + frac * 0.72f,
                                            detail = "Frame $framesRendered / ~$estTotalFrames · BT.709→BT.2020",
                                            framesProcessed = framesRendered,
                                            totalFrames = estTotalFrames,
                                        )
                                    )
                                }
                            }
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                decodeDone = true
                                encoder.signalEndOfInputStream()
                            }
                        }
                    }
                }

                // Drain encoder -> muxer
                var encOutIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000)
                while (encOutIdx != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        check(!muxerStarted) { "Encoder format changed twice" }
                        val outFmt = encoder.outputFormat
                        muxerVideoTrack = muxer.addTrack(outFmt)
                        if (inputAudioFormat != null) {
                            muxerAudioTrack = muxer.addTrack(inputAudioFormat)
                        }
                        muxer.start()
                        muxerStarted = true
                    } else if (encOutIdx >= 0) {
                        val encData = encoder.getOutputBuffer(encOutIdx)!!
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0 && muxerStarted) {
                            encData.position(bufferInfo.offset)
                            encData.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(muxerVideoTrack, encData, bufferInfo)
                            // Interleave audio passthrough up to video timestamp
                            if (!audioDone && audioExtractor != null && muxerAudioTrack >= 0) {
                                while (audioExtractor.sampleTime in 0..bufferInfo.presentationTimeUs) {
                                    val size = audioExtractor.readSampleData(audioBuffer, 0)
                                    if (size < 0) {
                                        audioDone = true
                                        break
                                    }
                                    audioBufferInfo.offset = 0
                                    audioBufferInfo.size = size
                                    audioBufferInfo.presentationTimeUs = audioExtractor.sampleTime
                                    audioBufferInfo.flags = audioExtractor.sampleFlags
                                    muxer.writeSampleData(muxerAudioTrack, audioBuffer, audioBufferInfo)
                                    if (!audioExtractor.advance()) {
                                        audioDone = true
                                        break
                                    }
                                }
                            }
                        }
                        encoder.releaseOutputBuffer(encOutIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encodeDone = true
                            break
                        }
                    }
                    encOutIdx = encoder.dequeueOutputBuffer(bufferInfo, 0)
                }
            }

            // Flush any remaining tail audio samples
            if (muxerStarted && !audioDone && audioExtractor != null && muxerAudioTrack >= 0) {
                onProgress(ConversionProgress(PipelinePhase.MUXING, 0.84f, "Finalizing audio passthrough…"))
                while (true) {
                    coroutineContext.ensureActive()
                    val size = audioExtractor.readSampleData(audioBuffer, 0)
                    if (size < 0) break
                    audioBufferInfo.offset = 0
                    audioBufferInfo.size = size
                    audioBufferInfo.presentationTimeUs = audioExtractor.sampleTime
                    audioBufferInfo.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(muxerAudioTrack, audioBuffer, audioBufferInfo)
                    if (!audioExtractor.advance()) break
                }
            }

            onProgress(ConversionProgress(PipelinePhase.MUXING, 0.87f, "Closing MP4 HDR boxes…"))
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
            muxer = null

            // Real Verification Step
            onProgress(ConversionProgress(PipelinePhase.VERIFYING, 0.91f, "Inspecting ST 2086 / BT.2020 tags…"))
            val rawReport = HdrVideoVerifier.verify(
                outputFile = tempOutputFile,
                requestedFormat = targetFormat,
                eglBitDepthLabel = eglBitDepth,
                expectedStaticInfoBytes = staticInfoBytes,
            )

            // Auto-save to Gallery via MediaStore IS_PENDING
            var savedGalleryUri: String? = null
            var savedOk = false
            val extraNotes = rawReport.notes.toMutableList()
            if (isDv84) {
                if (rawReport.videoMime.equals("video/dolby-vision", ignoreCase = true)) {
                    extraNotes += "Encoded with device hardware Dolby Vision Profile 8.4 encoder."
                } else {
                    extraNotes += "Dolby Vision 8.4 mode encoded as backward-compatible 10-bit HEVC BT.2020 HLG base layer (no hardware DV encoder exposed on this device)."
                }
            }
            if (grade.isModified) {
                val activeExtras = buildList {
                    if (grade.clarity != 0f) add("clarity ${(grade.clarity * 100).roundToInt()}%")
                    if (grade.dehaze > 0.01f) add("dehaze ${(grade.dehaze * 100).roundToInt()}%")
                    if (grade.shadowTintAmt > 0.01f || grade.highlightTintAmt > 0.01f) add("split-tone")
                    if (grade.monochrome > 0.01f) add("B&W ${(grade.monochrome * 100).roundToInt()}%")
                    if (grade.fade > 0.01f) add("fade ${(grade.fade * 100).roundToInt()}%")
                    if (abs(grade.vignette) > 0.01f) add("vignette ${(grade.vignette * 100).roundToInt()}%")
                    if (grade.grain > 0.01f) add("grain ${(grade.grain * 100).roundToInt()}%")
                }
                val suffix = if (activeExtras.isEmpty()) "" else ", ${activeExtras.joinToString(", ")}"
                extraNotes += "Applied custom shader grading (sharpness ${(grade.sharpness * 100).roundToInt()}%, exp ${String.format("%.2f", grade.exposureEv)} EV, contrast ${String.format("%.2f", grade.contrast)}x$suffix)."
            }
            if (autoSaveToGallery && rawReport.passed) {
                onProgress(ConversionProgress(PipelinePhase.SAVING, 0.96f, "Saving to Movies/LumaHDR…"))
                GallerySaver.saveVideo(context, tempOutputFile, outputFileName)
                    .onSuccess { uri ->
                        savedGalleryUri = uri.toString()
                        savedOk = true
                    }
                    .onFailure { err ->
                        extraNotes += "Gallery save failed: ${err.message}"
                    }
            }

            val finalReport = rawReport.copy(
                galleryUri = savedGalleryUri,
                savedToGallery = savedOk,
                notes = extraNotes,
            )

            onProgress(ConversionProgress(PipelinePhase.DONE, 1f, "Done — original untouched"))
            Result.success(finalReport)
        } catch (ce: CancellationException) {
            runCatching { tempOutputFile.delete() }
            onProgress(ConversionProgress(PipelinePhase.CANCELLED, 0f, "Cancelled — original untouched"))
            throw ce
        } catch (t: Throwable) {
            runCatching { tempOutputFile.delete() }
            onProgress(ConversionProgress(PipelinePhase.ERROR, 0f, t.message ?: "Encoding failed"))
            Result.failure(t)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { decoderSurface?.release() }
            runCatching { decoderSurfaceTexture?.release() }
            runCatching { eglCore?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { muxer?.release() }
            runCatching { videoExtractor?.release() }
            runCatching { audioExtractor?.release() }
        }
    }

    internal fun createAndConfigureEncoder(
        width: Int,
        height: Int,
        fps: Int,
        targetFormat: HdrTargetFormat,
        staticInfoBytes: ByteArray?,
        capabilities: DeviceHdrCapabilities,
    ): Pair<MediaCodec, Surface> {
        val bitrate = estimateHdrBitrate(width, height, fps)
        val isHlg = targetFormat == HdrTargetFormat.HLG || targetFormat == HdrTargetFormat.DOLBY_VISION_84
        val candidates = mutableListOf<Triple<String, Int?, Boolean>>()

        if (targetFormat == HdrTargetFormat.DOLBY_VISION_84 && capabilities.supportsDolbyVisionEncoder) {
            candidates += Triple(
                "video/dolby-vision",
                MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheSt,
                true,
            )
        }
        if (capabilities.supportsHdr10Profile && !isHlg) {
            candidates += Triple(
                MediaFormat.MIMETYPE_VIDEO_HEVC,
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10,
                true,
            )
        }
        if (capabilities.supports10BitHevc) {
            candidates += Triple(
                MediaFormat.MIMETYPE_VIDEO_HEVC,
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10,
                true,
            )
        }
        candidates += Triple(MediaFormat.MIMETYPE_VIDEO_HEVC, null, true)
        candidates += Triple(MediaFormat.MIMETYPE_VIDEO_AVC, null, false)

        var lastError: Throwable? = null
        for ((mime, profile, attachHdrTags) in candidates) {
            var codec: MediaCodec? = null
            try {
                codec = MediaCodec.createEncoderByType(mime)
                val format = MediaFormat.createVideoFormat(mime, width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                    if (profile != null) {
                        setInteger(MediaFormat.KEY_PROFILE, profile)
                    }
                    if (attachHdrTags) {
                        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT2020)
                        setInteger(
                            MediaFormat.KEY_COLOR_TRANSFER,
                            if (isHlg) MediaFormat.COLOR_TRANSFER_HLG else MediaFormat.COLOR_TRANSFER_ST2084,
                        )
                        setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                        if (staticInfoBytes != null) {
                            setByteBuffer(MediaFormat.KEY_HDR_STATIC_INFO, ByteBuffer.wrap(staticInfoBytes))
                        }
                    }
                }
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                val surface = codec.createInputSurface()
                return codec to surface
            } catch (t: Throwable) {
                lastError = t
                runCatching { codec?.release() }
            }
        }
        throw IllegalStateException("No usable video encoder configured: ${lastError?.message}", lastError)
    }

    private fun estimateHdrBitrate(width: Int, height: Int, fps: Int): Int {
        val pixelsPerSec = width.toLong() * height.toLong() * fps.toLong()
        val bitsPerPixel = 0.11 // generous 10-bit HEVC HDR quality target
        return (pixelsPerSec * bitsPerPixel).toLong().coerceIn(4_000_000L, 45_000_000L).toInt()
    }
}
