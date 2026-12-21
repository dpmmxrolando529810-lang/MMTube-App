package com.mmtube.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmtube.app.data.DownloadHistoryItem
import java.util.Locale

@Immutable
sealed interface FoldPosture {
    data object Normal : FoldPosture
    data class Tabletop(val hingeDp: Float) : FoldPosture
    data class Book(val hingeDp: Float) : FoldPosture
}

@Composable
fun MMTubeScreen(
    viewModel: MMTubeViewModel,
    widthSizeClass: WindowWidthSizeClass,
    foldPosture: FoldPosture = FoldPosture.Normal
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        color = Color(0xFF0B1120)
    ) {
        when (foldPosture) {
            // Android Flip & Fold Tabletop Mode: Top half = Status & Recent Downloads, Bottom half = Touch Controls (Zero Crease Overlap)
            is FoldPosture.Tabletop -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (state.updateStatus.isNotBlank()) {
                            item(key = "update_banner") {
                                AutoUpdateBanner(
                                    status = state.updateStatus,
                                    progress = state.updateProgress,
                                    needsPermission = state.needsInstallPermission,
                                    onAllowPermission = viewModel::openInstallPermissionSettings
                                )
                            }
                        }
                        item(key = "tabletop_status") {
                            TabletopTopCard(state = state)
                        }
                        if (state.history.isNotEmpty()) {
                            item(key = "hist_hdr") {
                                Text("Recent Downloads", style = MaterialTheme.typography.titleSmall, color = Color.White)
                            }
                            items(state.history, key = { it.id }, contentType = { "history_item" }) { item ->
                                HistoryRow(item = item, onReuse = { viewModel.checkLink(it) })
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(foldPosture.hingeDp.dp))

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "controls") {
                            ControlCard(
                                state = state,
                                compactMode = false,
                                onUrlChange = viewModel::onUrlChange,
                                onCheckLink = { viewModel.checkLink(it) },
                                onDownload = viewModel::startDownload
                            )
                        }
                    }
                }
            }

            // Android Fold Book Mode: Hinge-Aware Left/Right Dual-Pane (Zero Content Split Across Vertical Crease)
            is FoldPosture.Book -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (state.updateStatus.isNotBlank()) {
                            item(key = "update_banner") {
                                AutoUpdateBanner(
                                    status = state.updateStatus,
                                    progress = state.updateProgress,
                                    needsPermission = state.needsInstallPermission,
                                    onAllowPermission = viewModel::openInstallPermissionSettings
                                )
                            }
                        }
                        item(key = "controls") {
                            ControlCard(
                                state = state,
                                compactMode = false,
                                onUrlChange = viewModel::onUrlChange,
                                onCheckLink = { viewModel.checkLink(it) },
                                onDownload = viewModel::startDownload
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(foldPosture.hingeDp.dp))

                    HistoryPane(
                        history = state.history,
                        onReuse = { viewModel.checkLink(it) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Standard Adaptive: Tablet / Unfolded Fold / Desktop (Two-Pane, Max 1120dp) vs Phone / Flip Cover (Single-Column)
            FoldPosture.Normal -> {
                val isWide = widthSizeClass != WindowWidthSizeClass.Compact
                if (isWide) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 1120.dp)
                                .padding(24.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            LazyColumn(
                                modifier = Modifier.weight(1.1f),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                if (state.updateStatus.isNotBlank()) {
                                    item(key = "update_banner") {
                                        AutoUpdateBanner(
                                            status = state.updateStatus,
                                            progress = state.updateProgress,
                                            needsPermission = state.needsInstallPermission,
                                            onAllowPermission = viewModel::openInstallPermissionSettings
                                        )
                                    }
                                }
                                item(key = "controls") {
                                    ControlCard(
                                        state = state,
                                        compactMode = false,
                                        onUrlChange = viewModel::onUrlChange,
                                        onCheckLink = { viewModel.checkLink(it) },
                                        onDownload = viewModel::startDownload
                                    )
                                }
                            }
                            HistoryPane(
                                history = state.history,
                                onReuse = { viewModel.checkLink(it) },
                                modifier = Modifier.weight(0.9f)
                            )
                        }
                    }
                } else {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isFlipCover = maxWidth < 340.dp || maxHeight < 420.dp
                        val pad = if (isFlipCover) 8.dp else 16.dp
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(pad),
                            verticalArrangement = Arrangement.spacedBy(if (isFlipCover) 10.dp else 16.dp)
                        ) {
                            if (state.updateStatus.isNotBlank()) {
                                item(key = "update_banner") {
                                    AutoUpdateBanner(
                                        status = state.updateStatus,
                                        progress = state.updateProgress,
                                        needsPermission = state.needsInstallPermission,
                                        onAllowPermission = viewModel::openInstallPermissionSettings
                                    )
                                }
                            }
                            item(key = "controls") {
                                ControlCard(
                                    state = state,
                                    compactMode = isFlipCover,
                                    onUrlChange = viewModel::onUrlChange,
                                    onCheckLink = { viewModel.checkLink(it) },
                                    onDownload = viewModel::startDownload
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
        }
    }
}

@Composable
private fun TabletopTopCard(state: MMTubeUiState) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131C31)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("MMTube Max • Tabletop", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    text = if (state.apiOnline) "● Online" else "● Connecting",
                    color = if (state.apiOnline) Color(0xFF4ADE80) else Color(0xFFFACC15),
                    style = MaterialTheme.typography.labelMedium
                )
            }
            if (state.statusMessage.isNotBlank()) {
                Text(state.statusMessage, style = MaterialTheme.typography.bodySmall, color = Color(0xFF34D399))
            } else {
                Text("Ready for YouTube • Facebook • TikTok (No WM)", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
            }
        }
    }
}

@Composable
private fun HistoryPane(
    history: List<DownloadHistoryItem>,
    onReuse: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "hist_hdr") {
            Text("Recent Downloads", style = MaterialTheme.typography.titleMedium, color = Color.White)
        }
        if (history.isEmpty()) {
            item(key = "hist_empty") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131C31)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "ဒေါင်းလုဒ်ဆွဲထားတဲ့ ဖိုင်စာရင်းတွေ ဒီဘက်ခြမ်းမှာ ပေါ်လာပါမယ်။",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8),
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(history, key = { it.id }, contentType = { "history_item" }) { item ->
                HistoryRow(item = item, onReuse = onReuse)
            }
        }
    }
}

@Composable
private fun AutoUpdateBanner(
    status: String,
    progress: Int,
    needsPermission: Boolean,
    onAllowPermission: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF172554)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF93C5FD),
                fontWeight = FontWeight.SemiBold
            )
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    color = Color(0xFF38BDF8),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (needsPermission) {
                Button(
                    onClick = onAllowPermission,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Allow Auto-Install Permission")
                }
            }
        }
    }
}

@Composable
private fun ControlCard(
    state: MMTubeUiState,
    compactMode: Boolean,
    onUrlChange: (String) -> Unit,
    onCheckLink: (String?) -> Unit,
    onDownload: (String, String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val cardPad = if (compactMode) 10.dp else 16.dp

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131C31)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(cardPad), verticalArrangement = Arrangement.spacedBy(if (compactMode) 8.dp else 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "MMTube Max",
                        style = if (compactMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    if (!compactMode) {
                        Text("YouTube • Facebook • TikTok (No WM)", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    }
                }
                Text(
                    text = if (state.apiOnline) "● Online" else "● Connecting",
                    color = if (state.apiOnline) Color(0xFF4ADE80) else Color(0xFFFACC15),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.url,
                    onValueChange = onUrlChange,
                    label = { Text(if (compactMode) "Link" else "YouTube / Facebook / TikTok Link") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onCheckLink(null) }),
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
                    text = "${state.platform} • Max Quality Ready",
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
                    text = "Downloading: ${state.downloadProgress}%$speedText",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF38BDF8)
                )
            } else if (state.downloadProgress == 100) {
                LinearProgressIndicator(
                    progress = { 1f },
                    color = Color(0xFF4ADE80),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "100% Completed ✓",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF4ADE80),
                    fontWeight = FontWeight.Bold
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
