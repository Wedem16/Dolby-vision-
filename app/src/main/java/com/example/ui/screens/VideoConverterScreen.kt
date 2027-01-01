package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.hdr.ColorGradeParams
import com.example.hdr.HdrColorMath
import com.example.hdr.HdrTargetFormat
import com.example.hdr.MasteringPreset
import com.example.ui.StudioUiState
import com.example.ui.components.ColorGradePanel
import com.example.ui.components.PipelineProgressCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SpecReadoutChip
import com.example.ui.components.StatusPill
import com.example.ui.components.VerificationReportCard
import com.example.ui.theme.GamutCyan
import com.example.ui.theme.GamutCyanContainer
import com.example.ui.theme.HdrGold
import com.example.ui.theme.HdrGoldContainer
import com.example.ui.theme.LimitCoral
import com.example.ui.theme.LimitCoralContainer
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutlineVariant
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.VerifiedGreen
import com.example.ui.theme.VerifiedGreenContainer
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberContainer
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoConverterScreen(
    state: StudioUiState,
    onVideoPicked: (android.net.Uri) -> Unit,
    onSelectFormat: (HdrTargetFormat) -> Unit,
    onSelectMastering: (MasteringPreset) -> Unit,
    onHighlightChange: (Float) -> Unit,
    onSaturationChange: (Float) -> Unit,
    onVideoGradeChange: (ColorGradeParams) -> Unit,
    onVideoScrubTimeChange: (Long) -> Unit,
    onVideoCompareSplitChange: (Float) -> Unit,
    onKeepAudioChange: (Boolean) -> Unit,
    onAutoSaveChange: (Boolean) -> Unit,
    onConvertClick: () -> Unit,
    onCancelClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onVideoPicked(uri)
    }

    val heroPreviewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_hero_hdr_studio)
    } else null

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Hero Studio Banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 8.2f)
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(ObsidianSurface),
                ) {
                    AsyncImage(
                        model = R.drawable.img_hero_hdr_studio,
                        contentDescription = stringResource(R.string.cd_hero_studio),
                        placeholder = heroPreviewPainter,
                        error = heroPreviewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to ObsidianBg.copy(alpha = 0.94f),
                                    0.58f to ObsidianBg.copy(alpha = 0.72f),
                                    1.0f to Color.Transparent,
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                label = "10-BIT HEVC",
                                containerColor = HdrGoldContainer,
                                contentColor = HdrGold,
                            )
                            StatusPill(
                                label = if (state.capabilities.supportsHdr10Profile) "HW HDR10" else "API ${state.capabilities.androidSdkInt}",
                                containerColor = GamutCyanContainer,
                                contentColor = GamutCyan,
                            )
                        }
                        Text(
                            text = "LumaHDR Studio",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "BT.709 → BT.2020 · PQ / HLG · ST 2086\nVerified & saved without touching originals.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Pick Source Video Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                    border = BorderStroke(1.dp, ObsidianOutlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    Icons.Rounded.MovieCreation,
                                    contentDescription = null,
                                    tint = HdrGold,
                                    modifier = Modifier.size(24.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("Source Video", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = state.selectedVideo?.displayName ?: "Zero-permission Android Photo Picker",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (state.videoProbing) {
                                CircularProgressIndicator(
                                    color = HdrGold,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }

                        if (state.selectedVideo != null) {
                            val v = state.selectedVideo
                            Spacer(modifier = Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SpecReadoutChip("Res", "${v.width}×${v.height}", accent = MaterialTheme.colorScheme.onBackground)
                                SpecReadoutChip("FPS", "${v.fps.roundToInt()} fps", accent = MaterialTheme.colorScheme.onBackground)
                                SpecReadoutChip("Dur", HdrColorMath.formatDuration(v.durationMs), accent = MaterialTheme.colorScheme.onBackground)
                                SpecReadoutChip("Color", "${v.colorStandardLabel} / ${v.colorTransferLabel}", accent = if (v.isAlreadyHdr) HdrGold else GamutCyan)
                                SpecReadoutChip("Audio", if (v.hasAudio) "Passthrough" else "Silent", accent = if (v.hasAudio) VerifiedGreen else MaterialTheme.colorScheme.onSurfaceVariant)
                                SpecReadoutChip("Size", HdrColorMath.formatFileSize(v.fileSizeBytes), accent = MaterialTheme.colorScheme.onBackground)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                pickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            enabled = !state.isVideoRunning,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ObsidianSurfaceHigh,
                                contentColor = MaterialTheme.colorScheme.onBackground,
                            ),
                            border = BorderStroke(1.dp, GamutCyan.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pick_video_button"),
                        ) {
                            Icon(Icons.Rounded.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp), tint = GamutCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (state.selectedVideo == null) "Pick Video from Gallery" else "Choose Different Video")
                        }
                    }
                }
            }

            // Accurate Video Before/After Split Slider & Frame Scrubber
            if (state.selectedVideo != null) {
                item {
                    val v = state.selectedVideo
                    val sdrFrame = state.videoPreviewSdrFrame
                    val gradedFrame = state.videoPreviewGradedFrame
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                        border = BorderStroke(1.dp, ObsidianOutlineVariant),
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                                    .background(ObsidianBg)
                                    .pointerInput(sdrFrame) {
                                        detectHorizontalDragGestures { change, _ ->
                                            change.consume()
                                            onVideoCompareSplitChange((change.position.x / size.width.toFloat()).coerceIn(0.05f, 0.95f))
                                        }
                                    },
                            ) {
                                if (sdrFrame == null || gradedFrame == null) {
                                    CircularProgressIndicator(
                                        color = HdrGold,
                                        modifier = Modifier.align(Alignment.Center),
                                    )
                                } else {
                                    val split = state.videoCompareSplit
                                    Image(
                                        bitmap = gradedFrame.asImageBitmap(),
                                        contentDescription = "Graded HDR video frame preview",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Image(
                                        bitmap = sdrFrame.asImageBitmap(),
                                        contentDescription = "Original SDR video frame",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .drawWithContent {
                                                clipRect(right = size.width * split) {
                                                    this@drawWithContent.drawContent()
                                                }
                                            },
                                    )
                                    val widthPx = constraints.maxWidth.toFloat()
                                    val handleX = (widthPx * split).roundToInt()
                                    Box(
                                        modifier = Modifier
                                            .offset { IntOffset(handleX - 2, 0) }
                                            .width(2.dp)
                                            .fillMaxHeight()
                                            .background(HdrGold),
                                    )
                                    Surface(
                                        color = ObsidianBg.copy(alpha = 0.9f),
                                        border = BorderStroke(1.5.dp, HdrGold),
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .offset { IntOffset(handleX - 20, 0) }
                                            .size(36.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.CompareArrows,
                                            contentDescription = null,
                                            tint = HdrGold,
                                            modifier = Modifier.padding(6.dp),
                                        )
                                    }
                                    StatusPill(
                                        label = "SDR INPUT",
                                        containerColor = ObsidianBg.copy(alpha = 0.78f),
                                        contentColor = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                                    )
                                    StatusPill(
                                        label = "${state.videoTargetFormat.title} + GRADE",
                                        containerColor = HdrGoldContainer.copy(alpha = 0.92f),
                                        contentColor = HdrGold,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                                    )
                                    if (state.videoFrameLoading) {
                                        CircularProgressIndicator(
                                            color = HdrGold,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(10.dp)
                                                .size(20.dp),
                                        )
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Accurate Frame Scrubber", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%s.%d / %s",
                                            HdrColorMath.formatDuration(state.videoPreviewTimeMs),
                                            ((state.videoPreviewTimeMs % 1000L) / 100L).toInt(),
                                            HdrColorMath.formatDuration(v.durationMs),
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = GamutCyan,
                                    )
                                }
                                Slider(
                                    value = state.videoPreviewTimeMs.toFloat(),
                                    onValueChange = { onVideoScrubTimeChange(it.toLong()) },
                                    valueRange = 0f..v.durationMs.coerceAtLeast(100L).toFloat(),
                                    colors = SliderDefaults.colors(thumbColor = GamutCyan, activeTrackColor = GamutCyan),
                                    modifier = Modifier.testTag("video_frame_scrubber_slider"),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { onVideoScrubTimeChange((state.videoPreviewTimeMs - 1000L).coerceAtLeast(0L)) },
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) { Text("-1s") }
                                    OutlinedButton(
                                        onClick = { onVideoScrubTimeChange(v.durationMs / 2L) },
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) { Text("Mid") }
                                    OutlinedButton(
                                        onClick = { onVideoScrubTimeChange((state.videoPreviewTimeMs + 1000L).coerceAtMost(v.durationMs)) },
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) { Text("+1s") }
                                }
                            }
                        }
                    }
                }
            }

            // Target HDR Format Selector (all unlocked, including Dolby Vision 8.4)
            item {
                SectionHeader(
                    title = "Target HDR Format",
                    subtitle = "HDR10, HLG, HDR10+, and Dolby Vision 8.4 (HLG base layer) are all unlocked.",
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HdrTargetFormat.entries.forEach { fmt ->
                        val selected = state.videoTargetFormat == fmt
                        val pillColors = when (fmt) {
                            HdrTargetFormat.HDR10 -> VerifiedGreenContainer to VerifiedGreen
                            HdrTargetFormat.HLG -> GamutCyanContainer to GamutCyan
                            HdrTargetFormat.HDR10_PLUS -> WarningAmberContainer to WarningAmber
                            HdrTargetFormat.DOLBY_VISION_84 -> GamutCyanContainer to GamutCyan
                        }
                        Surface(
                            color = if (selected) ObsidianSurfaceHigh else ObsidianSurface,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) HdrGold else ObsidianOutlineVariant,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { onSelectFormat(fmt) }
                                .testTag("format_option_${fmt.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (selected) HdrGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = fmt.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onBackground,
                                        )
                                        StatusPill(fmt.badge, pillColors.first, pillColors.second)
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = fmt.shortDescription,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Color Mapping & ST 2086 Mastering Controls
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                    border = BorderStroke(1.dp, ObsidianOutlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = "Mastering & Inverse Tone Map",
                            subtitle = "ST 2086 P3-D65 display primaries · D65 white point · BT.2020 matrix",
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MasteringPreset.entries.forEach { preset ->
                                val selected = state.videoMasteringPreset == preset
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectMastering(preset) },
                                    label = { Text(preset.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HdrGoldContainer,
                                        selectedLabelColor = HdrGold,
                                    ),
                                    modifier = Modifier.testTag("nits_${preset.peakNits}"),
                                )
                            }
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Highlight Roll-off Expansion", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${(state.highlightStrength * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HdrGold,
                                )
                            }
                            Slider(
                                value = state.highlightStrength,
                                onValueChange = onHighlightChange,
                                valueRange = 0.5f..1.4f,
                                colors = SliderDefaults.colors(thumbColor = HdrGold, activeTrackColor = HdrGold),
                            )
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("BT.2020 Saturation Lift", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = String.format(Locale.US, "%.2fx", state.saturationBoost),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = GamutCyan,
                                )
                            }
                            Slider(
                                value = state.saturationBoost,
                                onValueChange = onSaturationChange,
                                valueRange = 0.95f..1.25f,
                                colors = SliderDefaults.colors(thumbColor = GamutCyan, activeTrackColor = GamutCyan),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Audio Track Passthrough", style = MaterialTheme.typography.titleSmall)
                                Text("Zero re-encode loss", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = state.keepAudioPassthrough,
                                onCheckedChange = onKeepAudioChange,
                                colors = SwitchDefaults.colors(checkedThumbColor = HdrGold, checkedTrackColor = HdrGoldContainer),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto-Save to Gallery", style = MaterialTheme.typography.titleSmall)
                                Text("MediaStore IS_PENDING → Movies/LumaHDR", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = state.autoSaveToGallery,
                                onCheckedChange = onAutoSaveChange,
                                colors = SwitchDefaults.colors(checkedThumbColor = VerifiedGreen, checkedTrackColor = VerifiedGreenContainer),
                            )
                        }
                    }
                }
            }

            // Sharpness & Color Grading Panel (synced to GPU shader + frame slider preview)
            item {
                ColorGradePanel(
                    grade = state.videoGrade,
                    onGradeChange = onVideoGradeChange,
                    title = "Sharpness & Color Grading",
                    showSaturationSlider = false,
                    tagPrefix = "video_grade",
                )
            }

            // Primary Convert Action + Non-destructive promise
            item {
                Button(
                    onClick = onConvertClick,
                    enabled = state.selectedVideo != null && !state.isVideoRunning,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HdrGold,
                        contentColor = ObsidianBg,
                        disabledContainerColor = ObsidianSurfaceHigh,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("convert_video_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (state.selectedVideo == null) {
                            "Pick a Video to Start"
                        } else {
                            "Convert & Verify ${state.videoTargetFormat.title}"
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = VerifiedGreen, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Original video is never modified or overwritten.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Live Progress / Error / Report
            item {
                AnimatedVisibility(visible = state.isVideoRunning) {
                    PipelineProgressCard(
                        progress = state.videoProgress,
                        onCancel = onCancelClick,
                    )
                }
            }

            if (state.videoError != null) {
                item {
                    Surface(
                        color = LimitCoralContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.videoError,
                            style = MaterialTheme.typography.bodySmall,
                            color = LimitCoral,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            if (state.videoReport != null) {
                item {
                    VerificationReportCard(
                        report = state.videoReport,
                        context = context,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}
