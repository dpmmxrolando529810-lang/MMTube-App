package com.mmtube.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.mmtube.app.MMTubeApp
import com.mmtube.app.data.DownloadHistoryItem
import com.mmtube.app.data.DownloadRequest
import com.mmtube.app.data.DownloadResponse
import com.mmtube.app.data.DownloadWorker
import com.mmtube.app.data.QualityMode
import com.mmtube.app.nativecore.NativeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class MMTubeUiState(
    val url: String = "",
    val apiEndpoint: String = "",
    val platform: String = "Ready",
    val selectedMode: QualityMode = QualityMode.VIDEO_MAX,
    val statusMessage: String = "",
    val isLoading: Boolean = false,
    val history: List<DownloadHistoryItem> = emptyList()
)

class MMTubeViewModel(application: Application) : AndroidViewModel(application) {

    private val json = Json { ignoreUnknownKeys = true }
    private val prefs = application.getSharedPreferences("mmtube_prefs", Application.MODE_PRIVATE)
    private val client = (application as MMTubeApp).httpClient

    private val _uiState = MutableStateFlow(
        MMTubeUiState(apiEndpoint = prefs.getString("api_url", "").orEmpty())
    )
    val uiState: StateFlow<MMTubeUiState> = _uiState.asStateFlow()

    fun onUrlChange(newUrl: String) {
        val detected = NativeEngine.classifyPlatformNative(newUrl)
        _uiState.update { it.copy(url = newUrl, platform = detected) }
    }

    fun onModeSelected(mode: QualityMode) {
        _uiState.update { it.copy(selectedMode = mode) }
    }

    fun onApiEndpointChange(endpoint: String) {
        prefs.edit().putString("api_url", endpoint.trim()).apply()
        _uiState.update { it.copy(apiEndpoint = endpoint.trim(), statusMessage = "API URL saved.") }
    }

    // Optimization #9: Off-Main-Thread Network & Serialization
    fun startDownload() {
        val state = _uiState.value
        val cleanUrl = state.url.trim()
        if (!cleanUrl.startsWith("http")) {
            _uiState.update { it.copy(statusMessage = "Please enter a valid YouTube, Facebook, or TikTok URL.") }
            return
        }
        if (state.apiEndpoint.isBlank()) {
            _uiState.update { it.copy(statusMessage = "Set your MMTube Cloudflare Worker API URL first.") }
            return
        }

        _uiState.update { it.copy(isLoading = true, statusMessage = "Contacting MMTube Engine...") }

        viewModelScope.launch(Dispatchers.IO) {
            val payload = json.encodeToString(
                DownloadRequest(cleanUrl, state.selectedMode.apiValue, state.platform)
            )
            val req = Request.Builder()
                .url(state.apiEndpoint)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            val resultMsg = runCatching {
                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    val parsed = runCatching { json.decodeFromString<DownloadResponse>(raw) }.getOrNull()
                    if (parsed?.download_url != null) {
                        enqueueNativeDownload(parsed.download_url)
                        "Download started in background (Downloads/MMTube)!"
                    } else {
                        parsed?.message ?: "Queued on MMTube Cloud Worker (HTTP ${resp.code})."
                    }
                }
            }.getOrElse { "Network error: ${it.message}" }

            val item = DownloadHistoryItem(
                id = System.currentTimeMillis(),
                url = cleanUrl,
                platform = state.platform,
                mode = state.selectedMode.title,
                status = resultMsg
            )

            _uiState.update {
                it.copy(
                    isLoading = false,
                    statusMessage = resultMsg,
                    history = listOf(item) + it.history.take(29)
                )
            }
        }
    }

    private fun enqueueNativeDownload(directUrl: String) {
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(workDataOf("download_url" to directUrl))
            .build()
        WorkManager.getInstance(getApplication()).enqueue(work)
    }
}
