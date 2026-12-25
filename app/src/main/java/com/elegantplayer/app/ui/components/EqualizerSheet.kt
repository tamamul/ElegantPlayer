package com.elegantplayer.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.elegantplayer.app.player.EqualizerManager
import com.elegantplayer.app.player.PlayerUiState
import com.elegantplayer.app.ui.theme.ElegantAccent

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

            // 10-band vertical sliders (horizontal layout)
            Text("Bands", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val labels = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
                state.bandLevels.forEachIndexed { index, value ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Slider(
                            value = value,
                            onValueChange = { onBandChange(index, it) },
                            modifier = Modifier
                                .height(140.dp)
                                .width(32.dp),
                            // Note: Compose Slider is horizontal; for true vertical use custom or rotate
                            // Here we keep horizontal for simplicity & reliability
                            colors = SliderDefaults.colors(
                                thumbColor = ElegantAccent,
                                activeTrackColor = ElegantAccent
                            )
                        )
                        Text(
                            labels.getOrElse(index) { "" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Tip: Volume Boost & EQ work independently of system volume.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}
