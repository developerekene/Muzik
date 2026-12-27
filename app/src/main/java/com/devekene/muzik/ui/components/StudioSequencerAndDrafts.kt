package com.devekene.muzik.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.devekene.muzik.data.model.StudioDraftProject

@Composable
fun StudioSequencerCard(
    kickSteps: List<Int>,
    snareSteps: List<Int>,
    hiHatSteps: List<Int>,
    chordSteps: List<Int>,
    bpm: Int,
    sampledLoopName: String?,
    onToggleStep: (lane: String, stepIndex: Int) -> Unit,
    onResetPattern: () -> Unit,
    onTapTempo: () -> Unit,
    onClearSampledLoop: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studio_sequencer_card")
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
                        imageVector = Icons.Rounded.GridOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text("16-Step Beat Sequencer", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Tap cells to customize Kick, Snare, Hat & Chord pattern",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onResetPattern,
                    modifier = Modifier.testTag("sequencer_reset_button")
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset sequencer pattern")
                }
            }

            // Tap Tempo + Sampled Loop indicator
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                FilledTonalButton(
                    onClick = onTapTempo,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("studio_tap_tempo_button")
                ) {
                    Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tap Tempo ($bpm)")
                }

                if (sampledLoopName != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Loop,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Loop: $sampledLoopName",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onClearSampledLoop,
                                modifier = Modifier.testTag("clear_sampled_loop_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove sampled loop",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Horizontally scrollable 16-step grid for crisp tap precision
            val scrollState = rememberScrollState()
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState)
            ) {
                SequencerLaneRow(
                    label = "KICK",
                    steps = kickSteps,
                    activeColor = MaterialTheme.colorScheme.primary,
                    onToggle = { onToggleStep("kick", it) }
                )
                SequencerLaneRow(
                    label = "SNARE",
                    steps = snareSteps,
                    activeColor = MaterialTheme.colorScheme.secondary,
                    onToggle = { onToggleStep("snare", it) }
                )
                SequencerLaneRow(
                    label = "HAT",
                    steps = hiHatSteps,
                    activeColor = MaterialTheme.colorScheme.tertiary,
                    onToggle = { onToggleStep("hat", it) }
                )
                SequencerLaneRow(
                    label = "CHORD",
                    steps = chordSteps,
                    activeColor = Color(0xFF8B5CF6),
                    onToggle = { onToggleStep("chord", it) }
                )
            }
        }
    }
}

@Composable
private fun SequencerLaneRow(
    label: String,
    steps: List<Int>,
    activeColor: Color,
    onToggle: (Int) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(46.dp)
        )
        for (idx in 0 until 16) {
            val active = steps.getOrElse(idx) { 0 } == 1
            val isDownbeat = idx % 4 == 0
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(width = 30.dp, height = 34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        when {
                            active -> activeColor
                            isDownbeat -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                        }
                    )
                    .border(
                        width = if (isDownbeat && !active) 1.dp else 0.dp,
                        color = if (isDownbeat && !active) MaterialTheme.colorScheme.outlineVariant else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable { onToggle(idx) }
                    .testTag("seq_${label.lowercase()}_$idx")
            ) {
                Text(
                    text = if (isDownbeat) "${(idx / 4) + 1}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun StudioSavedDraftsCard(
    drafts: List<StudioDraftProject>,
    onSaveCurrentDraft: () -> Unit,
    onLoadDraft: (StudioDraftProject) -> Unit,
    onDeleteDraft: (Long) -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studio_drafts_card")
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
                        imageVector = Icons.Rounded.FolderCopy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text("Saved Draft Projects", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Save beat patterns, tempo, pads & prompts for later",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = onSaveCurrentDraft,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("save_studio_draft_button")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save Draft")
                }
            }

            if (drafts.isEmpty()) {
                Text(
                    text = "No saved drafts yet. Tap Save Draft to bookmark your current beat and sound palette.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    drafts.take(6).forEach { draft ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onLoadDraft(draft) }
                                .testTag("draft_item_${draft.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = draft.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${draft.style} • ${draft.bpm} BPM",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteDraft(draft.id) },
                                    modifier = Modifier.testTag("delete_draft_${draft.id}")
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete draft"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
