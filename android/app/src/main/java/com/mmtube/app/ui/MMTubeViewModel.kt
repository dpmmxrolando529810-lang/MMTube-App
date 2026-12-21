package com.mmtube.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.mmtube.app.MMTubeApp
import com.mmtube.app.data.DownloadHistoryItem
import com.mmtube.app.data.DownloadRequest
import com.mmtube.app.data.DownloadResponse
import com.mmtube.app.data.DownloadWorker
import com.mmtube.app.data.HardwareProbe
import com.mmtube.app.data.HardwareProfile
import com.mmtube.app.nativecore.NativeEngine
import com.mmtube.app.updater.AutoUpdater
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
import java.io.File

data class MMTubeUiState(
    val url: String = "",
    val apiEndpoint: String = DEFAULT_PRIMARY_API,
    val backupEndpoint: String = "",
    val apiOnline: Boolean = false,
    val refreshRateHz: Int = 60,
    val platform: String = "Ready",
    val linkChecked: Boolean = false,
    val hardware: HardwareProfile = HardwareProfile(),
    val statusMessage: String = "",
    val isLoading: Boolean = false,
    val downloadProgress: Int = 0,
    val downloadSpeedMbps: Double = 0.0,
    val updateStatus: String = "",
    val updateProgress: Int = 0,
    val needsInstallPermission: Boolean = false,
    val history: List<DownloadHistoryItem> = emptyList()
) {
    companion object {
        const val DEFAULT_PRIMARY_API = "https://thukhant-mmtube-api.hf.space/api/download"
        const val DEFAULT_HEALTH_URL = "https://thukhant-mmtube-api.hf.space/health"
    }
}

class MMTubeViewModel(application: Application) : AndroidViewModel(application) {

    private val json = Json { ignoreUnknownKeys = true }
    private val prefs = application.getSharedPreferences("mmtube_prefs", Application.MODE_PRIVATE)
    private val client = (application as MMTubeApp).httpClient
    private val workManager = WorkManager.getInstance(application)
    private var pendingUpdateApk: File? = null

    private val _uiState = MutableStateFlow(
        MMTubeUiState(
            apiEndpoint = prefs.getString("api_url", MMTubeUiState.DEFAULT_PRIMARY_API)
                ?.takeIf { it.isNotBlank() } ?: MMTubeUiState.DEFAULT_PRIMARY_API,
            backupEndpoint = prefs.getString("backup_api_url", "").orEmpty()
        )
    )
    val uiState: StateFlow<MMTubeUiState> = _uiState.asStateFlow()

    init {
        probeHardwareAndPrewarm()
        checkAndAutoUpdate()
    }

    fun setRefreshRateHz(hz: Int) {
        _uiState.update { it.copy(refreshRateHz = hz) }
    }

    private fun checkAndAutoUpdate() {
        viewModelScope.launch(Dispatchers.IO) {
            val update = AutoUpdater.checkForUpdate(client) ?: return@launch
            _uiState.update {
                it.copy(
                    updateStatus = "Update အသစ် (${update.versionTag}) တွေ့ရှိပါပြီ — Auto Download ဆွဲနေပါသည်...",
                    updateProgress = 1
                )
            }
            val apkFile = AutoUpdater.downloadUpdateApk(
                context = getApplication(),
                client = client,
                info = update
            ) { pct ->
                _uiState.update { it.copy(updateProgress = pct) }
            }

            if (apkFile == null || !apkFile.exists()) {
                _uiState.update { it.copy(updateStatus = "", updateProgress = 0) }
                return@launch
            }

            pendingUpdateApk = apkFile
            val appCtx = getApplication<Application>()
            if (AutoUpdater.canInstallPackages(appCtx)) {
                _uiState.update {
                    it.copy(
                        updateStatus = "Auto-Installing ${update.versionTag}...",
                        updateProgress = 100,
                        needsInstallPermission = false
                    )
                }
                val committed = AutoUpdater.commitPackageInstallerSession(appCtx, apkFile)
                if (!committed) {
                    _uiState.update { it.copy(updateStatus = "Auto-Install မအောင်မြင်ပါ — ပြန်ဖွင့်စမ်းပါ။") }
                }
            } else {
                _uiState.update {
                    it.copy(
                        updateStatus = "Update (${update.versionTag}) ဒေါင်းပြီးပါပြီ — Auto-Install ခွင့်ပြုချက် ၁ ကြိမ်ဖွင့်ပေးပါ။",
                        updateProgress = 100,
                        needsInstallPermission = true
                    )
                }
            }
        }
    }

    fun openInstallPermissionSettings() {
        AutoUpdater.openInstallPermissionSettings(getApplication())
    }

    fun retryPendingUpdateInstall() {
        val apk = pendingUpdateApk ?: return
        if (!apk.exists()) return
        val appCtx = getApplication<Application>()
        if (AutoUpdater.canInstallPackages(appCtx)) {
            pendingUpdateApk = null
            _uiState.update {
                it.copy(
                    updateStatus = "Auto-Installing Update...",
                    needsInstallPermission = false
                )
            }
            viewModelScope.launch(Dispatchers.IO) {
                AutoUpdater.commitPackageInstallerSession(appCtx, apk)
            }
        }
    }

    private fun probeHardwareAndPrewarm() {
        viewModelScope.launch(Dispatchers.Default) {
            val hw = HardwareProbe.probe(getApplication())
            _uiState.update { it.copy(hardware = hw) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val online = runCatching {
                val req = Request.Builder().url(MMTubeUiState.DEFAULT_HEALTH_URL).get().build()
                client.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            _uiState.update { it.copy(apiOnline = online) }
        }
    }

    fun onUrlChange(newUrl: String) {
        _uiState.update { it.copy(url = newUrl, linkChecked = false) }
    }

    fun checkLink(overrideUrl: String? = null) {
        val raw = (overrideUrl ?: _uiState.value.url).trim()
        if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
            _uiState.update {
                it.copy(
                    url = raw,
                    platform = "Invalid",
                    linkChecked = false,
                    statusMessage = "YouTube, Facebook သို့မဟုတ် TikTok Link အမှန်ထည့်ပေးပါ။"
                )
            }
            return
        }
        val detected = NativeEngine.classifyPlatformNative(raw)
        val valid = detected != "Web" && detected != "Unknown"
        _uiState.update {
            it.copy(
                url = raw,
                platform = if (valid) detected else "Web",
                linkChecked = true,
                statusMessage = "$detected Link တွေ့ရှိပါပြီ — Video သို့မဟုတ် Music ရွေးပါ။"
            )
        }
    }

    fun startDownload(mode: String, modeLabel: String) {
        val state = _uiState.value
        val cleanUrl = state.url.trim()
        if (!cleanUrl.startsWith("http")) {
            _uiState.update { it.copy(statusMessage = "ဦးစွာ Link ထည့်ပြီး Check Link နှိပ်ပါ။") }
            return
        }

        _uiState.update {
            it.copy(
                isLoading = true,
                downloadProgress = 0,
                downloadSpeedMbps = 0.0,
                statusMessage = "${state.platform} ($modeLabel) 100% Max Quality ပြင်ဆင်နေပါသည်..."
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val payload = json.encodeToString(
                DownloadRequest(
                    url = cleanUrl,
                    mode = mode,
                    platform = state.platform,
                    codec = state.hardware.autoCodec.lowercase(),
                    hdr = state.hardware.hdrSupported,
                    screen = state.hardware.screenRes
                )
            )

            val endpoints = listOfNotNull(
                state.apiEndpoint.takeIf { it.isNotBlank() },
                state.backupEndpoint.takeIf { it.isNotBlank() }
            )

            var parsedOk: DownloadResponse? = null
            var lastError = "API ချိတ်ဆက်မရပါ"

            for (ep in endpoints) {
                val res = runCatching {
                    val req = Request.Builder()
                        .url(ep)
                        .post(payload.toRequestBody("application/json".toMediaType()))
                        .build()
                    client.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        val parsed = runCatching { json.decodeFromString<DownloadResponse>(raw) }.getOrNull()
                        if (resp.isSuccessful && parsed?.download_url != null) {
                            parsed
                        } else {
                            lastError = parsed?.message ?: "HTTP ${resp.code}"
                            null
                        }
                    }
                }.getOrElse {
                    lastError = it.message ?: "Network error"
                    null
                }
                if (res != null) {
                    parsedOk = res
                    break
                }
            }

            if (parsedOk?.download_url != null) {
                val defaultExt = if (mode.contains("audio")) "m4a" else "mp4"
                val fileName = parsedOk.filename ?: "mmtube_${System.currentTimeMillis()}.$defaultExt"
                val sizeTag = parsedOk.size_mb?.let { " (${it} MB)" } ?: ""
                val msg = "ဒေါင်းလုဒ်စတင်ပါပြီ$sizeTag → Downloads/MMTube"
                val historyId = recordHistory(cleanUrl, state.platform, modeLabel, msg)
                enqueueNativeDownload(parsedOk.download_url, fileName, historyId)
            } else {
                _uiState.update { it.copy(isLoading = false, statusMessage = "Error: $lastError") }
            }
        }
    }

    private fun recordHistory(url: String, platform: String, mode: String, msg: String): Long {
        val id = System.currentTimeMillis()
        val item = DownloadHistoryItem(
            id = id,
            url = url,
            platform = platform,
            mode = mode,
            status = msg
        )
        _uiState.update {
            it.copy(
                isLoading = false,
                statusMessage = msg,
                history = listOf(item) + it.history.take(29)
            )
        }
        return id
    }

    private fun updateHistoryStatus(historyId: Long, newStatus: String) {
        _uiState.update { state ->
            state.copy(
                history = state.history.map { if (it.id == historyId) it.copy(status = newStatus) else it }
            )
        }
    }

    private fun enqueueNativeDownload(directUrl: String, fileName: String, historyId: Long) {
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(
                workDataOf(
                    "download_url" to directUrl,
                    "file_name" to fileName
                )
            )
            .build()
        workManager.enqueue(work)

        viewModelScope.launch {
            workManager.getWorkInfoByIdFlow(work.id).collect { info ->
                if (info == null) return@collect
                val pct = info.progress.getInt("progress", 0)
                val speed = info.progress.getDouble("speed_mbps", 0.0)
                when (info.state) {
                    WorkInfo.State.RUNNING -> _uiState.update {
                        it.copy(downloadProgress = pct, downloadSpeedMbps = speed)
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        val doneMsg = "ဒေါင်းလုဒ်ပြီးဆုံးပါပြီ ✓ → Downloads/MMTube/$fileName"
                        updateHistoryStatus(historyId, doneMsg)
                        _uiState.update {
                            it.copy(
                                downloadProgress = 100,
                                downloadSpeedMbps = 0.0,
                                statusMessage = doneMsg
                            )
                        }
                    }
                    WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                        val err = info.outputData.getString("error") ?: "ပြန်စမ်းပေးပါ။"
                        val failMsg = "ဒေါင်းလုဒ် မအောင်မြင်ပါ: $err"
                        updateHistoryStatus(historyId, failMsg)
                        _uiState.update {
                            it.copy(
                                downloadProgress = 0,
                                downloadSpeedMbps = 0.0,
                                statusMessage = failMsg
                            )
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}
