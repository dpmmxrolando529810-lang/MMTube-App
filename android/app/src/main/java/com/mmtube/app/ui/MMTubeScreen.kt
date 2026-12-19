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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmtube.app.data.DownloadHistoryItem
import com.mmtube.app.data.QualityMode

@Composable
fun MMTubeScreen(
    viewModel: MMTubeViewModel,
    widthSizeClass: WindowWidthSizeClass
) {
    // Optimization #9: Lifecycle-aware StateFlow collection
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isExpanded = widthSizeClass != WindowWidthSizeClass.Compact

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        if (isExpanded) {
            // Adaptive Two-Pane Layout for Android Tablet, Fold, and Desktop Windows
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                ControlPane(
                    state = state,
                    onUrlChange = viewModel::onUrlChange,
                    onModeSelected = viewModel::onModeSelected,
                    onApiChange = viewModel::onApiEndpointChange,
                    onDownload = viewModel::startDownload,
                    modifier = Modifier.weight(1.1f)
                )
                HistoryPane(
                    history = state.history,
                    onReuse = viewModel::onUrlChange,
                    modifier = Modifier.weight(0.9f)
                )
            }
        } else {
            // Single-Column Layout for Android Phone & Flip
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "controls", contentType = "controls") {
                    ControlPane(
                        state = state,
                        onUrlChange = viewModel::onUrlChange,
                        onModeSelected = viewModel::onModeSelected,
                        onApiChange = viewModel::onApiEndpointChange,
                        onDownload = viewModel::startDownload,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (state.history.isNotEmpty()) {
                    item(key = "hist_header", contentType = "header") {
                        Text("Recent Downloads", style = MaterialTheme.typography.titleMedium)
                    }
                    // Optimization #7: Stable keys & contentType for zero-jank 120fps scrolling
                    items(
                        items = state.history,
                        key = { it.id },
                        contentType = { "history_item" }
                    ) { item ->
                        HistoryRow(item = item, onReuse = viewModel::onUrlChange)
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlPane(
    state: MMTubeUiState,
    onUrlChange: (String) -> Unit,
    onModeSelected: (QualityMode) -> Unit,
    onApiChange: (String) -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "MMTube Max • ${state.platform}",
            style = MaterialTheme.typography.headlineSmall
        )
        OutlinedTextField(
            value = state.url,
            onValueChange = onUrlChange,
            label = { Text("YouTube / Facebook / TikTok URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            QualityMode.entries.chunked(2).forEach { rowModes ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowModes.forEach { mode ->
                        FilterChip(
                            selected = state.selectedMode == mode,
                            onClick = { onModeSelected(mode) },
                            label = { Text(mode.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        Button(
            onClick = onDownload,
            enabled = !state.isLoading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (state.isLoading) "Processing..." else "Download Max Quality")
        }
        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (state.statusMessage.isNotBlank()) {
            Text(
                text = state.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = state.apiEndpoint,
            onValueChange = onApiChange,
            label = { Text("MMTube Cloudflare Worker API URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun HistoryPane(
    history: List<DownloadHistoryItem>,
    onReuse: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Recent Downloads", style = MaterialTheme.typography.titleMedium)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(
                items = history,
                key = { it.id },
                contentType = { "history_item" }
            ) { item ->
                HistoryRow(item = item, onReuse = onReuse)
            }
        }
    }
}

@Composable
private fun HistoryRow(item: DownloadHistoryItem, onReuse: (String) -> Unit) {
    Card(
        onClick = { onReuse(item.url) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.url, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text("${item.platform} • ${item.mode}", style = MaterialTheme.typography.labelSmall)
        }
    }
}
