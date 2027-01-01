package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.hdr.DeviceHdrCapabilities
import com.example.ui.components.HdrTransferCurveCanvas
import com.example.ui.components.SectionHeader
import com.example.ui.components.SpecReadoutChip
import com.example.ui.components.StatusPill
import com.example.ui.theme.GamutCyan
import com.example.ui.theme.GamutCyanContainer
import com.example.ui.theme.HdrGold
import com.example.ui.theme.HdrGoldContainer
import com.example.ui.theme.LimitCoral
import com.example.ui.theme.LimitCoralContainer
import com.example.ui.theme.ObsidianOutlineVariant
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.VerifiedGreen
import com.example.ui.theme.VerifiedGreenContainer
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberContainer

private data class RealityRow(
    val feature: String,
    val status: String,
    val truth: String,
    val chipBg: Color,
    val chipInk: Color,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RealityCheckScreen(
    capabilities: DeviceHdrCapabilities,
    onRefreshProbe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val realityRows = listOf(
        RealityRow(
            feature = "HDR10 (ST 2084 PQ)",
            status = "FREE DEFAULT",
            truth = "Open standard. Encoded via 10-bit HEVC BT.2020 with static SMPTE ST 2086 + MaxCLL/MaxFALL metadata. Real verification checks output container tags.",
            chipBg = VerifiedGreenContainer,
            chipInk = VerifiedGreen,
        ),
        RealityRow(
            feature = "HLG (ARIB STD-B67)",
            status = "SUPPORTED",
            truth = "Open broadcast HDR curve backward-compatible with SDR screens without static metadata. Fully wired in the GLSL ES 3.0 shader.",
            chipBg = GamutCyanContainer,
            chipInk = GamutCyan,
        ),
        RealityRow(
            feature = "HDR10+ (ST 2094-40)",
            status = if (capabilities.supportsHdr10PlusProfile) "HW PROFILE" else "STATIC FALLBACK",
            truth = "License-free dynamic metadata standard, but true per-frame ST 2094-40 injection requires encoder/vendor support. Falls back cleanly to static HDR10 tags.",
            chipBg = WarningAmberContainer,
            chipInk = WarningAmber,
        ),
        RealityRow(
            feature = "Dolby Vision Profile 8.4",
            status = if (capabilities.supportsDolbyVisionEncoder) "HW DV 8.4" else "HLG BASE 8.4",
            truth = "Unlocked for encoding: uses hardware DV Profile 8.4 encoder when present, otherwise outputs backward-compatible 10-bit HEVC BT.2020 HLG base layer without fake RPU boxes.",
            chipBg = if (capabilities.supportsDolbyVisionEncoder) VerifiedGreenContainer else GamutCyanContainer,
            chipInk = if (capabilities.supportsDolbyVisionEncoder) VerifiedGreen else GamutCyan,
        ),
        RealityRow(
            feature = "RAW Video / DNG Photo",
            status = "CAPTURE ONLY",
            truth = "Impossible to synthesize genuine camera RAW from compressed SDR footage—sensor Bayer data is discarded at capture time.",
            chipBg = LimitCoralContainer,
            chipInk = LimitCoral,
        ),
        RealityRow(
            feature = "Ultra HDR Gain Map Photo",
            status = if (capabilities.supportsUltraHdrGainmapApi) "API 34+ NATIVE" else "ANDROID 14+",
            truth = "Real ISO 21496-1 Gainmap attached via android.graphics.Gainmap and verified with Bitmap.hasGainmap() after JPEG compression.",
            chipBg = if (capabilities.supportsUltraHdrGainmapApi) VerifiedGreenContainer else WarningAmberContainer,
            chipInk = if (capabilities.supportsUltraHdrGainmapApi) VerifiedGreen else WarningAmber,
        ),
        RealityRow(
            feature = "60 fps Photo Option",
            status = "MOTION CLIP",
            truth = "Still images have no frame rate. Implemented honestly as a 3-second 4K (or max supported res) 60 fps HDR Motion / Live Photo video clip.",
            chipBg = HdrGoldContainer,
            chipInk = HdrGold,
        ),
        RealityRow(
            feature = "Gallery Save (IS_PENDING)",
            status = "ATOMIC WRITE",
            truth = "Android uses MediaStore IS_PENDING=1→0 inside Movies/LumaHDR & Pictures/LumaHDR. (iOS equivalent: PHPhotoLibrary addOnly preserving HDR tags.)",
            chipBg = VerifiedGreenContainer,
            chipInk = VerifiedGreen,
        ),
    )

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text(
                    text = "Reality Check & Specs",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = "Locked stack: Kotlin · Jetpack Compose · API 24–37 · MediaCodec + GLES 3.0",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Live Device Hardware Probe
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                    border = BorderStroke(1.dp, GamutCyan.copy(alpha = 0.4f)),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Memory, contentDescription = null, tint = GamutCyan, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text("Live Hardware Encoder Probe", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${capabilities.deviceModel} · Android ${capabilities.androidRelease} (API ${capabilities.androidSdkInt})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(
                                onClick = onRefreshProbe,
                                modifier = Modifier.testTag("refresh_probe_button"),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh device probe", tint = GamutCyan)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SpecReadoutChip("HEVC Encoder", capabilities.hevcEncoderName ?: "None found", accent = HdrGold)
                            SpecReadoutChip(
                                "10-bit Main10",
                                if (capabilities.supports10BitHevc) "YES" else "NO",
                                accent = if (capabilities.supports10BitHevc) VerifiedGreen else WarningAmber,
                            )
                            SpecReadoutChip(
                                "HDR10 Profile",
                                if (capabilities.supportsHdr10Profile) "YES" else "NO",
                                accent = if (capabilities.supportsHdr10Profile) VerifiedGreen else WarningAmber,
                            )
                            SpecReadoutChip(
                                "HDR10+ Profile",
                                if (capabilities.supportsHdr10PlusProfile) "YES" else "NO",
                                accent = if (capabilities.supportsHdr10PlusProfile) VerifiedGreen else WarningAmber,
                            )
                            SpecReadoutChip(
                                "DV Encoder",
                                if (capabilities.supportsDolbyVisionEncoder) "PRESENT" else "NOT LICENSED",
                                accent = if (capabilities.supportsDolbyVisionEncoder) VerifiedGreen else LimitCoral,
                            )
                            SpecReadoutChip(
                                "Max Size",
                                "${capabilities.maxHevcWidth}×${capabilities.maxHevcHeight}",
                                accent = MaterialTheme.colorScheme.onBackground,
                            )
                            SpecReadoutChip(
                                "4K Max FPS",
                                if (capabilities.maxFpsAt4k > 0) "${capabilities.maxFpsAt4k.toInt()} fps" else "Unsupported",
                                accent = if (capabilities.maxFpsAt4k >= 59.0) VerifiedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SpecReadoutChip(
                                "1080p Max FPS",
                                "${capabilities.maxFpsAt1080p.toInt()} fps",
                                accent = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            }

            // Real OETF Curve Visualization
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                    border = BorderStroke(1.dp, ObsidianOutlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SectionHeader(
                            title = "Transfer Function Curves",
                            subtitle = "Live plot of HdrColorMath.nitsToPq() & linearToHlg() over 0–1000 cd/m².",
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        HdrTransferCurveCanvas()
                    }
                }
            }

            // Honest Reality Check Table
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                    border = BorderStroke(1.dp, ObsidianOutlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SectionHeader(
                            title = "Honest Reality Check Table",
                            subtitle = "What this APK genuinely encodes vs. what requires licenses or capture-time sensor data.",
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        realityRows.forEachIndexed { idx, row ->
                            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = row.feature,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    StatusPill(row.status, row.chipBg, row.chipInk)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = row.truth,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (idx < realityRows.lastIndex) {
                                HorizontalDivider(color = ObsidianOutlineVariant)
                            }
                        }
                    }
                }
            }

            // One-paragraph locked engineering specs
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                    border = BorderStroke(1.dp, ObsidianOutlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = "Locked Kotlin Specifications",
                            subtitle = "Concise one-paragraph blueprints for each pipeline module.",
                        )
                        SpecParagraph(
                            title = "Video Conversion Engine",
                            body = "Decodes SDR video via MediaExtractor/MediaCodec onto an EGL14 OpenGL ES 3.0 SurfaceTexture (preferring 10-bit RGBA1010102), maps BT.709 linear light into BT.2020 with inverse tone-mapping, encodes ST 2084 PQ or HLG into HEVC Main10 with SMPTE ST 2086 + MaxCLL/MaxFALL static metadata and lossless audio passthrough, supports cooperative cancellation, never overwrites originals, and re-opens the output via MediaExtractor to verify real container tags.",
                        )
                        SpecParagraph(
                            title = "Photo + 60 fps Motion Clip",
                            body = "Loads user photos via the zero-permission Android Photo Picker, scales cleanly to 4K max edge, builds a luminance-weighted quarter-res Gain Map, attaches android.graphics.Gainmap on Android 14+ (verified via Bitmap.hasGainmap()), and exports a true 3-second 60 fps HDR Motion/Live Photo MP4 clip via GPU dolly rendering rather than presenting a misleading frame-rate toggle on a still image.",
                        )
                        SpecParagraph(
                            title = "Gallery Auto-Save (Android / iOS Note)",
                            body = "Writes completed exports atomically through MediaStore with IS_PENDING=1 during copy and IS_PENDING=0 once finalized into Movies/LumaHDR or Pictures/LumaHDR so MP4 HDR boxes and Ultra HDR JPEG APP1/MPF gain map segments remain intact. Cross-platform iOS builds should mirror this using PHPhotoLibrary addOnly authorization with original resource metadata preserved.",
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SpecParagraph(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (title.contains("Gallery")) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = HdrGold,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = HdrGold)
        }
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
