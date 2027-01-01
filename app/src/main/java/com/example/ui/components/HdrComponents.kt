package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.hdr.ConversionProgress
import com.example.hdr.HdrColorMath
import com.example.hdr.HdrVerificationReport
import com.example.hdr.PipelinePhase
import com.example.ui.theme.GamutCyan
import com.example.ui.theme.HdrGold
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.LimitCoral
import com.example.ui.theme.LimitCoralContainer
import com.example.ui.theme.ObsidianOutlineVariant
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.VerifiedGreen
import com.example.ui.theme.VerifiedGreenContainer
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberContainer
import kotlin.math.roundToInt

@Composable
fun StatusPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun SpecReadoutChip(
    label: String,
    value: String,
    accent: Color = MaterialTheme.colorScheme.secondary,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = ObsidianSurfaceHigh,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ObsidianOutlineVariant),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = InkSecondary,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun PipelineProgressCard(
    progress: ConversionProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.fraction.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 300f),
        label = "pipeline_progress",
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceHigh),
        border = BorderStroke(1.dp, HdrGold.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = progress.phase.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = HdrGold,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = progress.detail.ifBlank { "Processing…" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${(animatedProgress * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { animatedProgress },
                color = HdrGold,
                trackColor = ObsidianOutlineVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
            if (progress.phase != PipelinePhase.DONE && progress.phase != PipelinePhase.CANCELLED && progress.phase != PipelinePhase.ERROR) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onCancel,
                    border = BorderStroke(1.dp, LimitCoral.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LimitCoral),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("cancel_conversion_button"),
                ) {
                    Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cancel (Keep Original Untouched)")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VerificationReportCard(
    report: HdrVerificationReport,
    context: Context,
    modifier: Modifier = Modifier,
) {
    val isFullPass = report.passed && report.isTrueHdrEncoded
    val bannerColor = when {
        isFullPass -> VerifiedGreenContainer
        report.passed -> WarningAmberContainer
        else -> LimitCoralContainer
    }
    val bannerInk = when {
        isFullPass -> VerifiedGreen
        report.passed -> WarningAmber
        else -> LimitCoral
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, bannerInk.copy(alpha = 0.5f)),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(bannerColor)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Icon(
                    imageVector = if (isFullPass) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = bannerInk,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isFullPass) "HDR Verification Passed" else "Export Complete (With Note)",
                        style = MaterialTheme.typography.titleMedium,
                        color = bannerInk,
                    )
                    Text(
                        text = report.outputFileName,
                        style = MaterialTheme.typography.labelSmall,
                        color = bannerInk.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpecReadoutChip("Profile", report.profileLabel, accent = HdrGold)
                SpecReadoutChip("Color", report.colorStandardLabel, accent = GamutCyan)
                SpecReadoutChip("Transfer", report.colorTransferLabel, accent = GamutCyan)
                SpecReadoutChip("Size", "${report.width}×${report.height}", accent = MaterialTheme.colorScheme.onBackground)
                if (report.fps > 0f) {
                    SpecReadoutChip("Rate", "${report.fps.roundToInt()} fps", accent = MaterialTheme.colorScheme.onBackground)
                }
                SpecReadoutChip("File", HdrColorMath.formatFileSize(report.fileSizeBytes), accent = MaterialTheme.colorScheme.onBackground)
                if (report.st2086MaxDisplayNits != null) {
                    SpecReadoutChip("MaxCLL / FALL", "${report.maxCllNits ?: 0} / ${report.maxFallNits ?: 0} nits", accent = HdrGold)
                }
                SpecReadoutChip("Surface", report.eglBitDepthLabel, accent = MaterialTheme.colorScheme.onBackground)
                SpecReadoutChip("Gallery", if (report.savedToGallery) "IS_PENDING ✓" else "Cache Only", accent = if (report.savedToGallery) VerifiedGreen else WarningAmber)
            }

            if (!report.st2086PrimariesLabel.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "ST 2086: ${report.st2086PrimariesLabel}\nWhite: ${report.st2086WhitePointLabel.orEmpty()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (report.notes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = ObsidianOutlineVariant)
                Spacer(modifier = Modifier.height(8.dp))
                report.notes.forEach { note ->
                    Text(
                        text = "• $note",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }

            val targetUri = report.galleryUri?.let { Uri.parse(it) }
            if (targetUri != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { openMediaInGallery(context, targetUri, report.videoMime) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_gallery_button"),
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Gallery")
                    }
                    OutlinedButton(
                        onClick = { shareMedia(context, targetUri, report.videoMime) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_output_button"),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share")
                    }
                }
            }
        }
    }
}

/** Custom Canvas plotting genuine ST 2084 PQ vs HLG vs SDR BT.709 OETF transfer curves. */
@Composable
fun HdrTransferCurveCanvas(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ObsidianSurfaceHigh)
                .padding(14.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(122.dp)) {
                val w = size.width
                val h = size.height

                // Grid lines
                for (i in 0..4) {
                    val y = h * (i / 4f)
                    drawLine(ObsidianOutlineVariant, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    val x = w * (i / 4f)
                    drawLine(ObsidianOutlineVariant, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                }

                // 1. ST 2084 PQ curve (0..1000 nits mapped over x)
                val pqPath = Path()
                val hlgPath = Path()
                val sdrPath = Path()
                val steps = 80
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val nits = t * 1000.0
                    val pqY = (1.0 - HdrColorMath.nitsToPq(nits)).toFloat() * h
                    val hlgY = (1.0 - HdrColorMath.linearToHlg(t.toDouble())).toFloat() * h
                    val sdrY = (1f - (t.coerceAtMost(0.203f) / 0.203f)).coerceIn(0f, 1f) * h
                    val x = t * w
                    if (i == 0) {
                        pqPath.moveTo(x, pqY)
                        hlgPath.moveTo(x, hlgY)
                        sdrPath.moveTo(x, sdrY)
                    } else {
                        pqPath.lineTo(x, pqY)
                        hlgPath.lineTo(x, hlgY)
                        sdrPath.lineTo(x, sdrY)
                    }
                }

                drawPath(sdrPath, color = InkSecondary.copy(alpha = 0.55f), style = Stroke(width = 3f, cap = StrokeCap.Round))
                drawPath(hlgPath, color = GamutCyan, style = Stroke(width = 4f, cap = StrokeCap.Round))
                drawPath(pqPath, color = HdrGold, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LegendDot(color = HdrGold, label = "ST 2084 PQ (HDR10)")
            LegendDot(color = GamutCyan, label = "HLG (STD-B67)")
            LegendDot(color = InkSecondary, label = "SDR (203 nits)")
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

fun openMediaInGallery(context: Context, uri: Uri, mimeType: String) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(intent) }
}

fun shareMedia(context: Context, uri: Uri, mimeType: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share HDR Export"))
    }
}
