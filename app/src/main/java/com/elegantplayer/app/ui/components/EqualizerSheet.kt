package com.elegantplayer.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import com.elegantplayer.app.player.EqualizerManager
import com.elegantplayer.app.player.PlayerUiState
import com.elegantplayer.app.ui.theme.ElegantAccent
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerSheet(
    state: PlayerUiState,
    onDismiss: () -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onPreset: (EqualizerManager.EqPreset) -> Unit,
    onEnabled: (Boolean) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Equalizer", style = MaterialTheme.typography.titleLarge)
                Switch(
                    checked = state.eqEnabled,
                    onCheckedChange = onEnabled,
                    colors = SwitchDefaults.colors(checkedTrackColor = ElegantAccent)
                )
            }

            Spacer(Modifier.height(16.dp))

            // Presets
            Text("Presets", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EqualizerManager.PRESETS) { preset ->
                    FilterChip(
                        selected = state.currentPresetName == preset.name,
                        onClick = { onPreset(preset) },
                        label = { Text(preset.name) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElegantAccent,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Custom equalizer", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Drag to adjust",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            if (state.bandLevels.isEmpty()) {
                Text(
                    "Play a track to enable equalizer controls.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(188.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    state.bandLevels.forEachIndexed { index, value ->
                        EqualizerBand(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            value = value,
                            label = state.bandFrequencies.getOrNull(index)?.let(::formatFrequency) ?: "",
                            enabled = state.eqEnabled,
                            onValueChange = { onBandChange(index, it) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                "Volume boost and equalizer are applied to the playing track.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun EqualizerBand(
    modifier: Modifier,
    value: Float,
    label: String,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    val density = LocalDensity.current
    val activeColor = if (enabled) ElegantAccent else MaterialTheme.colorScheme.onSurfaceVariant
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant
    val normalizedValue = value.coerceIn(0f, 1f)
    val updateFromY: (Float, Float) -> Unit = { y, height ->
        onValueChange((1f - y / height.coerceAtLeast(1f)).coerceIn(0f, 1f))
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "${((normalizedValue - 0.5f) * 30).roundToInt()}",
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .semantics {
                    contentDescription = "$label equalizer band"
                    role = Role.Slider
                    progressBarRangeInfo = ProgressBarRangeInfo(normalizedValue, 0f..1f)
                    setProgress { requested ->
                        if (enabled) {
                            onValueChange(requested.coerceIn(0f, 1f))
                            true
                        } else {
                            false
                        }
                    }
                }
                .pointerInput(enabled, onValueChange) {
                    detectTapGestures { offset ->
                        if (enabled) updateFromY(offset.y, size.height.toFloat())
                    }
                }
                .pointerInput(enabled, onValueChange) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            if (enabled) updateFromY(offset.y, size.height.toFloat())
                        },
                        onDrag = { change, _ ->
                            if (enabled) {
                                updateFromY(change.position.y, size.height.toFloat())
                                change.consume()
                            }
                        }
                    )
                }
        ) {
            val x = size.width / 2f
            val top = with(density) { 8.dp.toPx() }
            val bottom = size.height - top
            val middle = (top + bottom) / 2f
            val thumbY = bottom - normalizedValue * (bottom - top)
            drawLine(
                color = inactiveColor,
                start = Offset(x, top),
                end = Offset(x, bottom),
                strokeWidth = with(density) { 4.dp.toPx() },
                cap = StrokeCap.Round
            )
            drawLine(
                color = activeColor,
                start = Offset(x, middle),
                end = Offset(x, thumbY),
                strokeWidth = with(density) { 4.dp.toPx() },
                cap = StrokeCap.Round
            )
            drawCircle(
                color = activeColor,
                radius = with(density) { 7.dp.toPx() },
                center = Offset(x, thumbY)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

private fun formatFrequency(frequencyHz: Int): String =
    if (frequencyHz >= 1000) {
        val khz = frequencyHz / 1000f
        if (khz % 1f == 0f) "${khz.roundToInt()}k" else "%.1fk".format(khz)
    } else {
        frequencyHz.toString()
    }
