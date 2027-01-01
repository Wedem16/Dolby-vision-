package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ConversionRecord
import com.example.hdr.HdrColorMath
import com.example.ui.components.SpecReadoutChip
import com.example.ui.components.StatusPill
import com.example.ui.components.openMediaInGallery
import com.example.ui.components.shareMedia
import com.example.ui.theme.GamutCyan
import com.example.ui.theme.HdrGold
import com.example.ui.theme.HdrGoldContainer
import com.example.ui.theme.LimitCoral
import com.example.ui.theme.ObsidianOutlineVariant
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.VerifiedGreen
import com.example.ui.theme.VerifiedGreenContainer
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    records: List<ConversionRecord>,
    onDeleteRecord: (Long) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dateFormatter = SimpleDateFormat("MMM d · HH:mm", Locale.getDefault())

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (records.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Rounded.History,
                    contentDescription = null,
                    tint = HdrGold.copy(alpha = 0.7f),
                    modifier = Modifier.size(56.dp),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "No Conversions Yet",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Convert a video or export an Ultra HDR photo or 60 fps motion clip to inspect its verification log here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Conversion History", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                "${records.size} local verification records",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = onClearAll) {
                            Text("Clear", color = LimitCoral)
                        }
                    }
                }

                items(records, key = { it.id }) { item ->
                    val mime = if (item.mediaType == "PHOTO_UHDR") "image/jpeg" else "video/mp4"
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                        border = BorderStroke(1.dp, ObsidianOutlineVariant),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill(item.targetFormat, HdrGoldContainer, HdrGold)
                                    StatusPill(
                                        label = if (item.verifiedPassed) "VERIFIED" else "NOTE",
                                        containerColor = if (item.verifiedPassed) VerifiedGreenContainer else WarningAmberContainer,
                                        contentColor = if (item.verifiedPassed) VerifiedGreen else WarningAmber,
                                    )
                                }
                                Text(
                                    text = dateFormatter.format(Date(item.timestampMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = item.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SpecReadoutChip("Res", item.resolution, accent = MaterialTheme.colorScheme.onBackground)
                                SpecReadoutChip("FPS", item.fps, accent = MaterialTheme.colorScheme.onBackground)
                                SpecReadoutChip("Color", item.colorStandard, accent = GamutCyan)
                                SpecReadoutChip("Transfer", item.colorTransfer, accent = GamutCyan)
                                SpecReadoutChip("Size", HdrColorMath.formatFileSize(item.fileSizeBytes), accent = MaterialTheme.colorScheme.onBackground)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = item.verificationSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                if (item.outputUri.startsWith("content://")) {
                                    val uri = Uri.parse(item.outputUri)
                                    IconButton(onClick = { openMediaInGallery(context, uri, mime) }) {
                                        Icon(Icons.Rounded.OpenInNew, contentDescription = "Open in Gallery", tint = GamutCyan)
                                    }
                                    IconButton(onClick = { shareMedia(context, uri, mime) }) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Share export", tint = HdrGold)
                                    }
                                }
                                IconButton(onClick = { onDeleteRecord(item.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete record", tint = LimitCoral)
                                }
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }
}
