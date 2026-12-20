package com.mmtube.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmtube.app.data.DownloadHistoryItem
import com.mmtube.app.data.HardwareProfile
import java.util.Locale

@Composable
fun MMTubeScreen(
    viewModel: MMTubeViewModel,
    widthSizeClass: WindowWidthSizeClass
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isExpanded = widthSizeClass != WindowWidthSizeClass.Compact

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        color = Color(0xFF0B1120)
    ) {
        if (isExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                LazyColumn(
                    modifier = Modifier.weight(1.1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item(key = "controls") {
                        ControlCard(
                            state = state,
                            onUrlChange = viewModel::onUrlChange,
                            onCheckLink = { viewModel.checkLink(it) },
                            onDownload = viewModel::startDownload
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(0.9f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item(key = "hardware") { HardwareCard(hw = state.hardware, hz = state.refreshRateHz) }
                    item(key = "settings") {
                        ApiSettingsCard(
                            primary = state.apiEndpoint,
                            backup = state.backupEndpoint,
                            onSave = viewModel::onApiSettingsSave
                        )
                    }
                    if (state.history.isNotEmpty()) {
                        item(key = "hist_hdr") {
                            Text("Recent Downloads", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        }
                        items(state.history, key = { it.id }, contentType = { "history_item" }) { item ->
                            HistoryRow(item = item, onReuse = { viewModel.checkLink(it) })
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "controls") {
                    ControlCard(
                        state = state,
                        onUrlChange = viewModel::onUrlChange,
                        onCheckLink = { viewModel.checkLink(it) },
                        onDownload = viewModel::startDownload
                    )
                }
                item(key = "hardware") { HardwareCard(hw = state.hardware, hz = state.refreshRateHz) }
                item(key = "settings") {
                    ApiSettingsCard(
                        primary = state.apiEndpoint,
                        backup = state.backupEndpoint,
                        onSave = viewModel::onApiSettingsSave
                    )
                }
                if (state.history.isNotEmpty()) {
                    item(key = "hist_hdr") {
                        Text("Recent Downloads", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    }
                    items(state.history, key = { it.id }, contentType = { "history_item" }) { item ->
                        HistoryRow(item = item, onReuse = { viewModel.checkLink(it) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlCard(
    state: MMTubeUiState,
    onUrlChange: (String) -> Unit,
    onCheckLink: (String?) -> Unit,
    onDownload: (String, String) -> Unit
) {
    val clipboard = LocalClipboardManager.current

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131C31)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("MMTube Max v2.1", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("YouTube • Facebook • TikTok (No WM)", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (state.apiOnline) "● Online (H3/QUIC)" else "● Connecting",
                        color = if (state.apiOnline) Color(0xFF4ADE80) else Color(0xFFFACC15),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${state.refreshRateHz}Hz • Cronet Engine",
                        color = Color(0xFF38BDF8),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.url,
                    onValueChange = onUrlChange,
                    label = { Text("YouTube / Facebook / TikTok Link") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = {
                    val clip = clipboard.getText()?.text?.trim().orEmpty()
                    if (clip.isNotBlank()) {
                        onCheckLink(clip)
                    }
                }) {
                    Text("Paste")
                }
            }

            Button(
                onClick = { onCheckLink(null) },
                enabled = !state.isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Check Link")
            }

            if (state.linkChecked) {
                Text(
                    text = "${state.platform} • Auto Codec: ${state.hardware.autoCodec}",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color(0xFF38BDF8),
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onDownload("video_max", "Video") },
                        enabled = !state.isLoading,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Video (Max)")
                    }
                    FilledTonalButton(
                        onClick = { onDownload("audio_max", "Music") },
                        enabled = !state.isLoading,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Music (Max)")
                    }
                }
            }

            if (state.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else if (state.downloadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { state.downloadProgress / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
                val speedText = if (state.downloadSpeedMbps > 0.05) {
                    String.format(Locale.US, " • %.1f MB/s", state.downloadSpeedMbps)
                } else {
                    ""
                }
                Text(
                    text = "Downloading: ${state.downloadProgress}%$speedText (H3 QUIC • 16-Chunk)",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF38BDF8)
                )
            }

            if (state.statusMessage.isNotBlank()) {
                Text(
                    text = state.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF34D399)
                )
            }
        }
    }
}

@Composable
private fun HardwareCard(hw: HardwareProfile, hz: Int) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131C31)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "MMTube Hardware Auto-Check",
                style = MaterialTheme.typography.titleMedium,
                color = Color(0xFF38BDF8),
                fontWeight = FontWeight.Bold
            )
            HwRow("Network", "Cronet HTTP/3 QUIC + 0-RTT", Color(0xFF4ADE80))
            HwRow("Display", "${hw.screenRes} @ ${hz}Hz", Color(0xFF4ADE80))
            HwRow("4K60 AV1", if (hw.av1Hw) "Hardware ✓" else "Software", if (hw.av1Hw) Color(0xFF4ADE80) else Color(0xFFFACC15))
            HwRow("4K60 VP9", if (hw.vp9Hw) "Hardware ✓" else "Software", if (hw.vp9Hw) Color(0xFF4ADE80) else Color(0xFFFACC15))
            HwRow("4K60 HEVC", if (hw.hevcHw) "Hardware ✓" else "Software", if (hw.hevcHw) Color(0xFF4ADE80) else Color(0xFFFACC15))
            HwRow("HDR", if (hw.hdrSupported) "HDR ✓" else "SDR", Color(0xFFCBD5E1))
            HwRow("Auto Codec", hw.autoCodec, Color(0xFF38BDF8))
        }
    }
}

@Composable
private fun HwRow(label: String, value: String, valueColor: Color) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodyMedium)
        Text(value, color = valueColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ApiSettingsCard(
    primary: String,
    backup: String,
    onSave: (String, String) -> Unit
) {
    var primaryText by remember(primary) { mutableStateOf(primary) }
    var backupText by remember(backup) { mutableStateOf(backup) }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131C31)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Backend API (Dual-Server Failover)", style = MaterialTheme.typography.titleSmall, color = Color.White)
            OutlinedTextField(
                value = primaryText,
                onValueChange = { primaryText = it },
                label = { Text("Primary HF MAX API URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = backupText,
                onValueChange = { backupText = it },
                label = { Text("Backup Failover API URL (Optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = { onSave(primaryText, backupText) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Settings")
            }
        }
    }
}

@Composable
private fun HistoryRow(item: DownloadHistoryItem, onReuse: (String) -> Unit) {
    Card(
        onClick = { onReuse(item.url) },
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1C2842)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.url, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = Color.White)
            Text("${item.platform} • ${item.mode}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
            Spacer(Modifier.height(2.dp))
            Text(item.status, style = MaterialTheme.typography.labelSmall, color = Color(0xFF34D399))
        }
    }
}
