package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vignette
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.hdr.ColorGradeParams
import com.example.hdr.GradePreset
import com.example.hdr.HdrColorMath
import com.example.ui.theme.GamutCyan
import com.example.ui.theme.GamutCyanContainer
import com.example.ui.theme.HdrGold
import com.example.ui.theme.HdrGoldContainer
import com.example.ui.theme.ObsidianOutlineVariant
import com.example.ui.theme.ObsidianSurface
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shared pro Sharpness & Color Grading panel used in both Video Converter and Photo Studio.
 * Organized into 4 tabs (Basic, Color, Split Tone, Finish) with 10 one-tap cinema looks.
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
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val basicActive = grade.sharpness > 0.005f ||
        abs(grade.clarity) > 0.01f ||
        abs(grade.exposureEv) > 0.01f ||
        abs(grade.contrast - 1f) > 0.01f ||
        abs(grade.highlights) > 0.01f ||
        abs(grade.shadows) > 0.01f ||
        abs(grade.whites) > 0.01f ||
        abs(grade.blacks) > 0.01f ||
        grade.dehaze > 0.01f
    val colorActive = abs(grade.vibrance) > 0.01f ||
        (showSaturationSlider && abs(grade.saturationBoost - 1.08f) > 0.01f) ||
        abs(grade.temperature) > 0.01f ||
        abs(grade.tint) > 0.01f ||
        abs(grade.hueShiftDeg) > 0.5f ||
        grade.monochrome > 0.01f
    val splitActive = grade.shadowTintAmt > 0.01f || grade.highlightTintAmt > 0.01f
    val finishActive = grade.fade > 0.01f ||
        abs(grade.vignette) > 0.01f ||
        grade.grain > 0.01f ||
        abs(grade.gamma - 1f) > 0.01f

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
                            text = "10 looks · Basic, Color, Split Tone & Film Finish",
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

            // One-tap cinema & photo looks
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GradePreset.entries.forEach { preset ->
                    val isSelected = isPresetSelected(grade, preset.params)
                    FilterChip(
                        selected = isSelected,
                        onClick = { onGradeChange(preset.params) },
                        label = { Text(preset.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HdrGoldContainer,
                            selectedLabelColor = HdrGold,
                        ),
                        modifier = Modifier.testTag("${tagPrefix}_preset_${preset.name.lowercase()}"),
                    )
                }
            }

            // 4-tab grading category selector
            val tabs = listOf(
                Triple("Basic", Icons.Rounded.Tune, basicActive),
                Triple("Color", Icons.Rounded.Palette, colorActive),
                Triple("Split", Icons.Rounded.AutoFixHigh, splitActive),
                Triple("Finish", Icons.Rounded.Vignette, finishActive),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tabs.forEachIndexed { index, (label, icon, hasEdits) ->
                    val selected = selectedTab == index
                    FilterChip(
                        selected = selected,
                        onClick = { selectedTab = index },
                        leadingIcon = {
                            Icon(
                                icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (selected) GamutCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        label = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(label, maxLines = 1)
                                if (hasEdits) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(HdrGold),
                                    )
                                }
                            }
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = GamutCyanContainer,
                            selectedLabelColor = GamutCyan,
                        ),
                        modifier = Modifier.testTag("${tagPrefix}_tab_${label.lowercase()}"),
                    )
                }
            }

            when (selectedTab) {
                0 -> BasicToneSection(grade = grade, onGradeChange = onGradeChange)
                1 -> ColorSection(
                    grade = grade,
                    showSaturationSlider = showSaturationSlider,
                    onGradeChange = onGradeChange,
                )
                2 -> SplitToneSection(grade = grade, onGradeChange = onGradeChange)
                else -> FinishSection(grade = grade, onGradeChange = onGradeChange)
            }
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
private fun BasicToneSection(
    grade: ColorGradeParams,
    onGradeChange: (ColorGradeParams) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GradeSlider(
            label = "Sharpness (Unsharp Mask)",
            valueText = "${(grade.sharpness * 100).roundToInt()}%",
            value = grade.sharpness,
            range = 0f..1f,
            accent = HdrGold,
            onValueChange = { onGradeChange(grade.copy(sharpness = it)) },
        )
        GradeSlider(
            label = "Clarity (Midtone Detail)",
            valueText = String.format(Locale.US, "%+d", (grade.clarity * 100).roundToInt()),
            value = grade.clarity,
            range = -0.5f..1f,
            accent = HdrGold,
            onValueChange = { onGradeChange(grade.copy(clarity = it)) },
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
            label = "Highlights",
            valueText = String.format(Locale.US, "%+d", (grade.highlights * 100).roundToInt()),
            value = grade.highlights,
            range = -1f..1f,
            accent = HdrGold,
            onValueChange = { onGradeChange(grade.copy(highlights = it)) },
        )
        GradeSlider(
            label = "Shadows",
            valueText = String.format(Locale.US, "%+d", (grade.shadows * 100).roundToInt()),
            value = grade.shadows,
            range = -0.5f..0.5f,
            accent = MaterialTheme.colorScheme.onBackground,
            onValueChange = { onGradeChange(grade.copy(shadows = it)) },
        )
        GradeSlider(
            label = "Whites",
            valueText = String.format(Locale.US, "%+d", (grade.whites * 100).roundToInt()),
            value = grade.whites,
            range = -0.5f..0.5f,
            accent = HdrGold,
            onValueChange = { onGradeChange(grade.copy(whites = it)) },
        )
        GradeSlider(
            label = "Blacks",
            valueText = String.format(Locale.US, "%+d", (grade.blacks * 100).roundToInt()),
            value = grade.blacks,
            range = -0.5f..0.5f,
            accent = MaterialTheme.colorScheme.onBackground,
            onValueChange = { onGradeChange(grade.copy(blacks = it)) },
        )
        GradeSlider(
            label = "Dehaze",
            valueText = "${(grade.dehaze * 100).roundToInt()}%",
            value = grade.dehaze,
            range = 0f..1f,
            accent = GamutCyan,
            onValueChange = { onGradeChange(grade.copy(dehaze = it)) },
        )
    }
}

@Composable
private fun ColorSection(
    grade: ColorGradeParams,
    showSaturationSlider: Boolean,
    onGradeChange: (ColorGradeParams) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
            label = "Hue Shift",
            valueText = String.format(Locale.US, "%+d°", grade.hueShiftDeg.roundToInt()),
            value = grade.hueShiftDeg,
            range = -180f..180f,
            accent = HdrGold,
            onValueChange = { onGradeChange(grade.copy(hueShiftDeg = it)) },
        )
        GradeSlider(
            label = "Monochrome (B&W Blend)",
            valueText = "${(grade.monochrome * 100).roundToInt()}%",
            value = grade.monochrome,
            range = 0f..1f,
            accent = MaterialTheme.colorScheme.onBackground,
            onValueChange = { onGradeChange(grade.copy(monochrome = it)) },
        )
    }
}

@Composable
private fun SplitToneSection(
    grade: ColorGradeParams,
    onGradeChange: (ColorGradeParams) -> Unit,
) {
    val shColor = hueToComposeColor(grade.shadowHueDeg)
    val hiColor = hueToComposeColor(grade.highlightHueDeg)
    val spectrumColors = listOf(
        Color.Red,
        Color.Yellow,
        Color.Green,
        Color.Cyan,
        Color.Blue,
        Color.Magenta,
        Color.Red,
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Tint shadows and highlights independently for classic Teal & Orange or film looks.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Shadow Hue + swatch
        HueControlHeader(label = "Shadow Hue", hueDeg = grade.shadowHueDeg, swatch = shColor)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Brush.horizontalGradient(spectrumColors)),
        )
        Slider(
            value = grade.shadowHueDeg.coerceIn(0f, 360f),
            onValueChange = { onGradeChange(grade.copy(shadowHueDeg = it)) },
            valueRange = 0f..360f,
            colors = SliderDefaults.colors(thumbColor = shColor, activeTrackColor = shColor),
        )
        GradeSlider(
            label = "Shadow Tint Amount",
            valueText = "${(grade.shadowTintAmt * 100).roundToInt()}%",
            value = grade.shadowTintAmt,
            range = 0f..1f,
            accent = shColor,
            onValueChange = { onGradeChange(grade.copy(shadowTintAmt = it)) },
        )

        Spacer(modifier = Modifier.height(2.dp))

        // Highlight Hue + swatch
        HueControlHeader(label = "Highlight Hue", hueDeg = grade.highlightHueDeg, swatch = hiColor)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Brush.horizontalGradient(spectrumColors)),
        )
        Slider(
            value = grade.highlightHueDeg.coerceIn(0f, 360f),
            onValueChange = { onGradeChange(grade.copy(highlightHueDeg = it)) },
            valueRange = 0f..360f,
            colors = SliderDefaults.colors(thumbColor = hiColor, activeTrackColor = hiColor),
        )
        GradeSlider(
            label = "Highlight Tint Amount",
            valueText = "${(grade.highlightTintAmt * 100).roundToInt()}%",
            value = grade.highlightTintAmt,
            range = 0f..1f,
            accent = hiColor,
            onValueChange = { onGradeChange(grade.copy(highlightTintAmt = it)) },
        )

        GradeSlider(
            label = "Balance (Shadows ↔ Highlights)",
            valueText = String.format(Locale.US, "%+d", (grade.splitBalance * 100).roundToInt()),
            value = grade.splitBalance,
            range = -1f..1f,
            accent = MaterialTheme.colorScheme.onBackground,
            onValueChange = { onGradeChange(grade.copy(splitBalance = it)) },
        )
    }
}

@Composable
private fun FinishSection(
    grade: ColorGradeParams,
    onGradeChange: (ColorGradeParams) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GradeSlider(
            label = "Gamma (Midtone Lift)",
            valueText = String.format(Locale.US, "%.2f", grade.gamma),
            value = grade.gamma,
            range = 0.70f..1.35f,
            accent = HdrGold,
            onValueChange = { onGradeChange(grade.copy(gamma = it)) },
        )
        GradeSlider(
            label = "Fade (Matte Blacks)",
            valueText = "${(grade.fade * 100).roundToInt()}%",
            value = grade.fade,
            range = 0f..1f,
            accent = MaterialTheme.colorScheme.onBackground,
            onValueChange = { onGradeChange(grade.copy(fade = it)) },
        )
        GradeSlider(
            label = "Vignette (Bright ↔ Dark)",
            valueText = String.format(Locale.US, "%+d", (grade.vignette * 100).roundToInt()),
            value = grade.vignette,
            range = -1f..1f,
            accent = GamutCyan,
            onValueChange = { onGradeChange(grade.copy(vignette = it)) },
        )
        GradeSlider(
            label = "Film Grain",
            valueText = "${(grade.grain * 100).roundToInt()}%",
            value = grade.grain,
            range = 0f..1f,
            accent = HdrGold,
            onValueChange = { onGradeChange(grade.copy(grain = it)) },
        )
    }
}

@Composable
private fun HueControlHeader(
    label: String,
    hueDeg: Float,
    swatch: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(swatch),
            )
            Text("${hueDeg.roundToInt()}°", style = MaterialTheme.typography.labelMedium, color = swatch)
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

private fun hueToComposeColor(hueDeg: Float): Color {
    val rgb = HdrColorMath.hueDegToRgb(hueDeg)
    return Color(rgb[0], rgb[1], rgb[2], 1f)
}

private fun isPresetSelected(a: ColorGradeParams, b: ColorGradeParams): Boolean {
    return abs(a.sharpness - b.sharpness) < 0.01f &&
        abs(a.clarity - b.clarity) < 0.01f &&
        abs(a.exposureEv - b.exposureEv) < 0.01f &&
        abs(a.contrast - b.contrast) < 0.01f &&
        abs(a.gamma - b.gamma) < 0.01f &&
        abs(a.highlights - b.highlights) < 0.01f &&
        abs(a.shadows - b.shadows) < 0.01f &&
        abs(a.whites - b.whites) < 0.01f &&
        abs(a.blacks - b.blacks) < 0.01f &&
        abs(a.dehaze - b.dehaze) < 0.01f &&
        abs(a.vibrance - b.vibrance) < 0.01f &&
        abs(a.temperature - b.temperature) < 0.01f &&
        abs(a.tint - b.tint) < 0.01f &&
        abs(a.hueShiftDeg - b.hueShiftDeg) < 0.5f &&
        abs(a.monochrome - b.monochrome) < 0.01f &&
        abs(a.shadowTintAmt - b.shadowTintAmt) < 0.01f &&
        abs(a.highlightTintAmt - b.highlightTintAmt) < 0.01f &&
        abs(a.fade - b.fade) < 0.01f &&
        abs(a.vignette - b.vignette) < 0.01f &&
        abs(a.grain - b.grain) < 0.01f
}
