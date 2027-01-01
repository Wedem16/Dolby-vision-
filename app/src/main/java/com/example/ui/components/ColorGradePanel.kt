package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.hdr.ColorGradeParams
import com.example.hdr.GradePreset
import com.example.ui.theme.GamutCyan
import com.example.ui.theme.HdrGold
import com.example.ui.theme.HdrGoldContainer
import com.example.ui.theme.ObsidianOutlineVariant
import com.example.ui.theme.ObsidianSurface
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Shared Sharpness & Color Grading panel used in both Video Converter and Photo Studio.
 * Values map 1:1 to both the GLSL ES 3.0 export shader and CPU accurate preview.
 */
@Composable
fun ColorGradePanel(
    grade: ColorGradeParams,
    onGradeChange: (ColorGradeParams) -> Unit,
    title: String = "Sharpness & Color Grading",
    showSaturationSlider: Boolean = true,
    tagPrefix: String = "grade",
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, ObsidianOutlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = HdrGold, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Unsharp mask + color grade synced to preview & export",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (grade.isModified) {
                    TextButton(
                        onClick = { onGradeChange(ColorGradeParams()) },
                        modifier = Modifier.testTag("${tagPrefix}_reset_button"),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = GamutCyan)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset", color = GamutCyan)
                    }
                }
            }

            // One-tap grading presets
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GradePreset.entries.forEach { preset ->
                    val isSelected = kotlin.math.abs(grade.sharpness - preset.params.sharpness) < 0.01f &&
                        kotlin.math.abs(grade.contrast - preset.params.contrast) < 0.01f &&
                        kotlin.math.abs(grade.temperature - preset.params.temperature) < 0.01f &&
                        kotlin.math.abs(grade.vibrance - preset.params.vibrance) < 0.01f
                    FilterChip(
                        selected = isSelected,
                        onClick = { onGradeChange(preset.params) },
                        label = { Text(preset.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HdrGoldContainer,
                            selectedLabelColor = HdrGold,
                        ),
                        modifier = Modifier.testTag("${tagPrefix}_preset_${preset.name.lowercase()}"),
                    )
                }
            }

            GradeSlider(
                label = "Sharpness (Unsharp Mask)",
                valueText = "${(grade.sharpness * 100).roundToInt()}%",
                value = grade.sharpness,
                range = 0f..1f,
                accent = HdrGold,
                onValueChange = { onGradeChange(grade.copy(sharpness = it)) },
            )
            GradeSlider(
                label = "Exposure",
                valueText = String.format(Locale.US, "%+.2f EV", grade.exposureEv),
                value = grade.exposureEv,
                range = -1f..1f,
                accent = HdrGold,
                onValueChange = { onGradeChange(grade.copy(exposureEv = it)) },
            )
            GradeSlider(
                label = "Contrast",
                valueText = String.format(Locale.US, "%.2fx", grade.contrast),
                value = grade.contrast,
                range = 0.75f..1.35f,
                accent = MaterialTheme.colorScheme.onBackground,
                onValueChange = { onGradeChange(grade.copy(contrast = it)) },
            )
            GradeSlider(
                label = "Vibrance (Smart Color)",
                valueText = String.format(Locale.US, "%+d", (grade.vibrance * 100).roundToInt()),
                value = grade.vibrance,
                range = -0.5f..0.8f,
                accent = GamutCyan,
                onValueChange = { onGradeChange(grade.copy(vibrance = it)) },
            )
            if (showSaturationSlider) {
                GradeSlider(
                    label = "Saturation",
                    valueText = String.format(Locale.US, "%.2fx", grade.saturationBoost),
                    value = grade.saturationBoost,
                    range = 0.7f..1.5f,
                    accent = GamutCyan,
                    onValueChange = { onGradeChange(grade.copy(saturationBoost = it)) },
                )
            }
            GradeSlider(
                label = "Temperature (Cool ↔ Warm)",
                valueText = String.format(Locale.US, "%+d", (grade.temperature * 100).roundToInt()),
                value = grade.temperature,
                range = -1f..1f,
                accent = HdrGold,
                onValueChange = { onGradeChange(grade.copy(temperature = it)) },
            )
            GradeSlider(
                label = "Tint (Green ↔ Magenta)",
                valueText = String.format(Locale.US, "%+d", (grade.tint * 100).roundToInt()),
                value = grade.tint,
                range = -1f..1f,
                accent = GamutCyan,
                onValueChange = { onGradeChange(grade.copy(tint = it)) },
            )
            GradeSlider(
                label = "Shadows",
                valueText = String.format(Locale.US, "%+d", (grade.shadows * 100).roundToInt()),
                value = grade.shadows,
                range = -0.5f..0.5f,
                accent = MaterialTheme.colorScheme.onBackground,
                onValueChange = { onGradeChange(grade.copy(shadows = it)) },
            )
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
private fun GradeSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = accent)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
        )
    }
}
