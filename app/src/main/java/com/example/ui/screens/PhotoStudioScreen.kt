package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.HdrPlus
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RestartAlt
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.hdr.ColorGradeParams
import com.example.hdr.HdrTargetFormat
import com.example.ui.StudioUiState
import com.example.ui.components.ColorGradePanel
import com.example.ui.components.PipelineProgressCard
import com.example.ui.components.SectionHeader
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

@Composable
fun PhotoStudioScreen(
    state: StudioUiState,
    onPhotoPicked: (Uri) -> Unit,
    onResetSample: () -> Unit,
    onGainBoostChange: (Float) -> Unit,
    onPhotoGradeChange: (ColorGradeParams) -> Unit,
    onExport4kChange: (Boolean) -> Unit,
    onMotionFormatChange: (HdrTargetFormat) -> Unit,
    onToggleGainmap: () -> Unit,
    onSplitChange: (Float) -> Unit,
    onExportUltraHdrClick: () -> Unit,
    onExportMotion60Click: () -> Unit,
    onCancelClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPhotoPicked(uri)
    }

    val compareDesc = stringResource(R.string.cd_compare_slider)

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ultra HDR Photo Lab",
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Text(
                            text = "4K Gain Map JPEG · 3s 60 fps Motion Clip",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusPill(
                        label = if (state.capabilities.supportsUltraHdrGainmapApi) "API 34+ UHDR" else "LEGACY JPEG",
                        containerColor = if (state.capabilities.supportsUltraHdrGainmapApi) VerifiedGreenContainer else WarningAmberContainer,
                        contentColor = if (state.capabilities.supportsUltraHdrGainmapApi) VerifiedGreen else WarningAmber,
                    )
                }
            }

            // Interactive Before/After HDR Split Comparison Viewport
            item {
                val bundle = state.photoBundle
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
                                .aspectRatio(4f / 3f)
                                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                                .background(ObsidianBg)
                                .semantics { contentDescription = compareDesc }
                                .pointerInput(state.showGainMapOverlay) {
                                    detectHorizontalDragGestures { change, _ ->
                                        change.consume()
                                        onSplitChange((change.position.x / size.width.toFloat()).coerceIn(0.05f, 0.95f))
                                    }
                                },
                        ) {
                            if (state.photoLoading || bundle == null) {
                                CircularProgressIndicator(
                                    color = HdrGold,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            } else if (state.showGainMapOverlay) {
                                Image(
                                    bitmap = bundle.gainmapPreview.asImageBitmap(),
                                    contentDescription = "Computed luminance gain map",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                StatusPill(
                                    label = "LUMINANCE GAIN MAP (LOG HEADROOM)",
                                    containerColor = ObsidianBg.copy(alpha = 0.85f),
                                    contentColor = HdrGold,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(12.dp),
                                )
                            } else {
                                val split = state.compareSplitFraction
                                // Right side: HDR Tone Preview
                                Image(
                                    bitmap = bundle.hdrTonePreview.asImageBitmap(),
                                    contentDescription = stringResource(R.string.cd_picked_photo),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                // Left side clipped: Original SDR input
                                Image(
                                    bitmap = bundle.sdrPreview.asImageBitmap(),
                                    contentDescription = "Original SDR side",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .drawWithContent {
                                            clipRect(right = size.width * split) {
                                                this@drawWithContent.drawContent()
                                            }
                                        },
                                )
                                // Divider line + drag handle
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
                                        .offset { IntOffset(handleX - 24, 0) }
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
                                    label = "SDR",
                                    containerColor = ObsidianBg.copy(alpha = 0.78f),
                                    contentColor = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(12.dp),
                                )
                                StatusPill(
                                    label = "HDR PREVIEW +${String.format(Locale.US, "%.1f", state.photoGainBoostStops)} EV",
                                    containerColor = HdrGoldContainer.copy(alpha = 0.92f),
                                    contentColor = HdrGold,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(12.dp),
                                )
                            }

                            if (state.selectedPhotoUri == null && bundle != null) {
                                StatusPill(
                                    label = "CALIBRATION SCENE",
                                    containerColor = GamutCyanContainer.copy(alpha = 0.9f),
                                    contentColor = GamutCyan,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(12.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pick_photo_button"),
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pick Photo")
                            }
                            OutlinedButton(
                                onClick = onToggleGainmap,
                                border = BorderStroke(
                                    1.dp,
                                    if (state.showGainMapOverlay) HdrGold else ObsidianOutlineVariant,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("toggle_gainmap_button"),
                            ) {
                                Icon(
                                    Icons.Rounded.Contrast,
                                    contentDescription = null,
                                    tint = if (state.showGainMapOverlay) HdrGold else MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (state.showGainMapOverlay) "Split View" else "Gain Map")
                            }
                            if (state.selectedPhotoUri != null) {
                                OutlinedButton(
                                    onClick = onResetSample,
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset to sample")
                                }
                            }
                        }
                    }
                }
            }

            // Tuning Controls
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                    border = BorderStroke(1.dp, ObsidianOutlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = "Gain Map & 4K Export",
                            subtitle = "Quarter-res log gain map attached to ISO 21496-1 Ultra HDR JPEG (Android 14+).",
                        )
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Specular HDR Headroom", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "+${String.format(Locale.US, "%.1f", state.photoGainBoostStops)} stops",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HdrGold,
                                )
                            }
                            Slider(
                                value = state.photoGainBoostStops,
                                onValueChange = onGainBoostChange,
                                valueRange = 1.0f..3.0f,
                                colors = SliderDefaults.colors(thumbColor = HdrGold, activeTrackColor = HdrGold),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("4K Master Export (3840 px max)", style = MaterialTheme.typography.titleSmall)
                                Text("Preserves aspect ratio cleanly", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = state.photoExport4k,
                                onCheckedChange = onExport4kChange,
                                colors = SwitchDefaults.colors(checkedThumbColor = HdrGold, checkedTrackColor = HdrGoldContainer),
                            )
                        }

                        Text(
                            text = "Motion Clip Target (for 3s 60 fps clip)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(HdrTargetFormat.HDR10, HdrTargetFormat.HLG, HdrTargetFormat.DOLBY_VISION_84).forEach { fmt ->
                                FilterChip(
                                    selected = state.motionTargetFormat == fmt,
                                    onClick = { onMotionFormatChange(fmt) },
                                    label = {
                                        Text(
                                            when (fmt) {
                                                HdrTargetFormat.DOLBY_VISION_84 -> "DV 8.4"
                                                else -> "${fmt.title} 60 fps"
                                            }
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = GamutCyanContainer,
                                        selectedLabelColor = GamutCyan,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            // Sharpness & Color Grading Panel (baked into preview, 4K Ultra HDR JPEG & 60fps clip)
            item {
                ColorGradePanel(
                    grade = state.photoGrade,
                    onGradeChange = onPhotoGradeChange,
                    title = "Sharpness & Color Grading",
                    showSaturationSlider = true,
                    tagPrefix = "photo_grade",
                )
            }

            // Honest 2-path export actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onExportUltraHdrClick,
                        enabled = !state.isPhotoRunning,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HdrGold,
                            contentColor = ObsidianBg,
                        ),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("export_ultra_hdr_photo_button"),
                    ) {
                        Icon(Icons.Rounded.HdrPlus, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (state.photoExport4k) "Export 4K Ultra HDR JPEG" else "Export 2K Ultra HDR JPEG",
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Button(
                        onClick = onExportMotion60Click,
                        enabled = !state.isPhotoRunning,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GamutCyanContainer,
                            contentColor = GamutCyan,
                        ),
                        border = BorderStroke(1.dp, GamutCyan.copy(alpha = 0.5f)),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("export_motion_60fps_button"),
                    ) {
                        Icon(Icons.Rounded.Animation, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Export 3s 4K 60 fps Motion Clip", fontWeight = FontWeight.Bold)
                    }

                    Text(
                        text = "Honest note: Still photos have no native frame rate. Selecting \"60 fps\" renders a real 3-second 60 fps HDR Motion / Live Photo video clip instead of a dead toggle.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            item {
                AnimatedVisibility(visible = state.isPhotoRunning) {
                    PipelineProgressCard(
                        progress = state.photoProgress,
                        onCancel = onCancelClick,
                    )
                }
            }

            if (state.photoError != null) {
                item {
                    Surface(
                        color = LimitCoralContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.photoError,
                            style = MaterialTheme.typography.bodySmall,
                            color = LimitCoral,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            if (state.photoReport != null) {
                item {
                    VerificationReportCard(
                        report = state.photoReport,
                        context = context,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}
