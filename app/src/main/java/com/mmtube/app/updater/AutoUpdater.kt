package com.mmtube.app.updater

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.mmtube.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

@Serializable
data class GitHubRelease(
    val tag_name: String = "",
    val name: String = "",
    val assets: List<GitHubAsset> = emptyList()
)

@Serializable
data class GitHubAsset(
    val name: String = "",
    val browser_download_url: String = ""
)

data class UpdateInfo(
    val versionTag: String,
    val runNumber: Int,
    val apkUrl: String,
    val apkName: String
)

object AutoUpdater {

    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/dpmmxrolando529810-lang/MMTube-App/releases/latest"

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkForUpdate(client: OkHttpClient): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "MMTubeMax/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val release = json.decodeFromString<GitHubRelease>(body)
                val remoteRun = parseRunNumber(release.tag_name)
                if (remoteRun <= BuildConfig.CI_RUN_NUMBER) return@runCatching null

                val bestAsset = selectBestAbiAsset(release.assets) ?: return@runCatching null
                UpdateInfo(
                    versionTag = release.tag_name,
                    runNumber = remoteRun,
                    apkUrl = bestAsset.browser_download_url,
                    apkName = bestAsset.name
                )
            }
        }.getOrNull()
    }

    suspend fun downloadUpdateApk(
        context: Context,
        client: OkHttpClient,
        info: UpdateInfo,
        onProgress: (Int) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(dir, "mmtube_${info.runNumber}.apk")
            val req = Request.Builder()
                .url(info.apkUrl)
                .header("User-Agent", "MMTubeMax/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body ?: error("Empty APK body")
                val total = body.contentLength()
                var downloaded = 0L
                var lastPct = -1
                val buf = ByteArray(128 * 1024)

                body.byteStream().use { input ->
                    outFile.outputStream().use { out ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            downloaded += read
                            if (total > 0) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct >= lastPct + 2 || pct == 100) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
            }
            outFile
        }.getOrNull()
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    // Modern Android 12-17 PackageInstaller Session API with USER_ACTION_NOT_REQUIRED for seamless self-updates
    fun commitPackageInstallerSession(context: Context, apkFile: File): Boolean {
        return runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }

            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("mmtube_update.apk", 0, apkFile.length()).use { out ->
                    apkFile.inputStream().use { input ->
                        input.copyTo(out, 128 * 1024)
                    }
                    session.fsync(out)
                }

                val callbackIntent = Intent(context, UpdateInstallReceiver::class.java).apply {
                    action = UpdateInstallReceiver.ACTION_INSTALL_STATUS
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
                session.commit(pendingIntent.intentSender)
            }
            true
        }.getOrDefault(false)
    }

    private fun parseRunNumber(tag: String): Int {
        // Matches tags like v2.2.12 or v2.0.9 -> extracts last numeric segment
        return tag.trim().substringAfterLast(".").filter { it.isDigit() }.toIntOrNull() ?: 0
    }

    private fun selectBestAbiAsset(assets: List<GitHubAsset>): GitHubAsset? {
        val abis = Build.SUPPORTED_ABIS.map { it.lowercase() }
        val preferred = when {
            abis.any { it.contains("arm64-v8a") } -> "arm64-v8a"
            abis.any { it.contains("armeabi-v7a") } -> "armeabi-v7a"
            else -> "universal"
        }
        return assets.firstOrNull { it.name.endsWith(".apk") && it.name.contains(preferred) }
            ?: assets.firstOrNull { it.name.endsWith(".apk") && it.name.contains("universal") }
            ?: assets.firstOrNull { it.name.endsWith(".apk") }
    }
}
