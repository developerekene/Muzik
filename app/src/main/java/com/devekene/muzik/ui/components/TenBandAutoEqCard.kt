package com.devekene.muzik.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.devekene.muzik.data.model.HeadphoneAutoEqProfile
import com.devekene.muzik.data.model.TenBandEqState
import com.devekene.muzik.playback.HeadphoneAutoEqCatalog
import java.util.Locale

@Composable
fun TenBandAutoEqCard(
    state: TenBandEqState,
    connectedDeviceName: String?,
    onToggleEnabled: (Boolean) -> Unit,
    onChangeBandGain: (Int, Float) -> Unit,
    onApplyProfile: (HeadphoneAutoEqProfile) -> Unit,
    onResetFlat: () -> Unit
) {
    val suggestedMatch = HeadphoneAutoEqCatalog.findBestMatchForDeviceName(connectedDeviceName)
    val activeProfileName = HeadphoneAutoEqCatalog.findById(state.activeAutoEqId)?.name ?: "Custom 10-Band"

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ten_band_autoeq_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text("10-Band Parametric & AutoEQ", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = if (state.isTenBandEnabled) {
                                "Real-time 10-band DSP • $activeProfileName"
                            } else {
                                "Precision headphone calibration (31Hz–16kHz)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onResetFlat,
                        modifier = Modifier.testTag("ten_band_reset_button")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset 10-band EQ flat")
                    }
                    Switch(
                        checked = state.isTenBandEnabled,
                        onCheckedChange = onToggleEnabled,
                        modifier = Modifier.testTag("ten_band_eq_switch")
                    )
                }
            }

            if (suggestedMatch != null && suggestedMatch.id != state.activeAutoEqId) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    onClick = { onApplyProfile(suggestedMatch) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("autoeq_suggested_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Detected $connectedDeviceName: Tap to calibrate for ${suggestedMatch.name}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 4.dp)
            ) {
                items(HeadphoneAutoEqCatalog.profiles, key = { it.id }) { profile ->
                    FilterChip(
                        selected = state.activeAutoEqId == profile.id,
                        onClick = { onApplyProfile(profile) },
                        label = { Text(profile.name) },
                        modifier = Modifier.testTag("autoeq_chip_${profile.id}")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                TenBandEqState.LABELS.forEachIndexed { idx, freqLabel ->
                    val gainDb = state.bandGainsDb.getOrElse(idx) { 0f }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${freqLabel}Hz",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(46.dp)
                        )
                        Slider(
                            value = gainDb,
                            onValueChange = { onChangeBandGain(idx, it) },
                            valueRange = -12f..12f,
                            enabled = state.isTenBandEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .testTag("ten_band_slider_$idx")
                        )
                        Text(
                            text = String.format(Locale.US, "%+.1fdB", gainDb),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.isTenBandEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(50.dp)
                        )
                    }
                }
            }
        }
    }
}
