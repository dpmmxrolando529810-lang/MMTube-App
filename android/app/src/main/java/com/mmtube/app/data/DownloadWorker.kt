package com.mmtube.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mmtube.app.MMTubeApp
import com.mmtube.app.nativecore.NativeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

// 2026 Max-Speed Worker: 16-Chunk Parallel Range Download + Throttled Progress + C++20 NDK sendfile() Zero-Copy Merge + MediaStore Save
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val channelId = "mmtube_downloads"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(channelId, "MMTube Downloads", NotificationManager.IMPORTANCE_LOW)
                )
            }
        }
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("MMTube Max")
            .setContentText("16-Chunk Max-Speed Download in progress...")
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(1001, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(1001, notification)
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val downloadUrl = inputData.getString("download_url") ?: return@withContext Result.failure()
        val fileName = inputData.getString("file_name") ?: "mmtube_${System.currentTimeMillis()}.mp4"
        val mimeType = inputData.getString("mime_type") ?: inferMimeType(fileName)

        val client = (applicationContext as MMTubeApp).httpClient
        val tempDir = File(applicationContext.cacheDir, "dl_${System.currentTimeMillis()}").apply { mkdirs() }
        val mergedTemp = File(tempDir, fileName)

        return@withContext runCatching {
            setProgress(workDataOf("progress" to 5))
            val (contentLength, supportsRanges) = probeFileMeta(client, downloadUrl)

            val downloadedFile = if (supportsRanges && contentLength >= 2L * 1024L * 1024L) {
                downloadMultiChunk(client, downloadUrl, contentLength, tempDir, mergedTemp)
            } else {
                downloadSingleStream(client, downloadUrl, contentLength, mergedTemp)
            }

            setProgress(workDataOf("progress" to 95))
            saveToDownloads(downloadedFile, fileName, mimeType)
            setProgress(workDataOf("progress" to 100))
            Result.success(workDataOf("file_name" to fileName))
        }.getOrElse {
            Result.retry()
        }.also {
            tempDir.deleteRecursively()
        }
    }

    private fun probeFileMeta(client: OkHttpClient, url: String): Pair<Long, Boolean> {
        val headReq = Request.Builder().url(url).head().build()
        return runCatching {
            client.newCall(headReq).execute().use { resp ->
                val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                Pair(len, acceptRanges)
            }
        }.getOrDefault(Pair(-1L, false))
    }

    private suspend fun downloadMultiChunk(
        client: OkHttpClient,
        url: String,
        totalBytes: Long,
        tempDir: File,
        mergedOutput: File
    ): File = coroutineScope {
        val chunkCount = 16
        val chunkSize = (totalBytes + chunkCount - 1) / chunkCount
        val downloadedTotal = AtomicLong(0L)
        val lastReportedPct = AtomicInteger(5)

        val chunkFiles = (0 until chunkCount).mapNotNull { idx ->
            val start = idx * chunkSize
            if (start >= totalBytes) return@mapNotNull null
            val end = minOf(totalBytes - 1, start + chunkSize - 1)
            val partFile = File(tempDir, "part_$idx.bin")

            async(Dispatchers.IO) {
                val req = Request.Builder()
                    .url(url)
                    .header("Range", "bytes=$start-$end")
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Chunk $idx HTTP ${resp.code}")
                    val body = resp.body ?: error("Empty chunk $idx")
                    val buf = ByteArray(128 * 1024)
                    body.byteStream().use { input ->
                        partFile.outputStream().use { out ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                val done = downloadedTotal.addAndGet(read.toLong())
                                val pct = ((done * 85L) / totalBytes).toInt().coerceIn(5, 90)
                                val prev = lastReportedPct.get()
                                if (pct >= prev + 2 && lastReportedPct.compareAndSet(prev, pct)) {
                                    setProgress(workDataOf("progress" to pct))
                                }
                            }
                        }
                    }
                }
                partFile
            }
        }.awaitAll()

        setProgress(workDataOf("progress" to 92))
        val paths = chunkFiles.map { it.absolutePath }.toTypedArray()
        val mergedBytes = NativeEngine.mergeChunksZeroCopyNative(paths, mergedOutput.absolutePath)
        if (mergedBytes <= 0L) error("NDK zero-copy merge failed")
        mergedOutput
    }

    private suspend fun downloadSingleStream(
        client: OkHttpClient,
        url: String,
        expectedBytes: Long,
        outputFile: File
    ): File {
        val req = Request.Builder().url(url).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body ?: error("Empty response body")
            val total = if (expectedBytes > 0) expectedBytes else body.contentLength()
            var copied = 0L
            var lastPct = 5
            val buf = ByteArray(128 * 1024)
            body.byteStream().use { input ->
                outputFile.outputStream().use { out ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        copied += read
                        if (total > 0) {
                            val pct = ((copied * 90L) / total).toInt().coerceIn(5, 90)
                            if (pct >= lastPct + 2) {
                                lastPct = pct
                                setProgress(workDataOf("progress" to pct))
                            }
                        }
                    }
                }
            }
        }
        return outputFile
    }

    private fun saveToDownloads(sourceFile: File, fileName: String, mimeType: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MMTube")
            }
            val uri = applicationContext.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                values
            ) ?: error("MediaStore insert failed")

            applicationContext.contentResolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out, 128 * 1024) }
            }
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "MMTube"
            ).apply { mkdirs() }
            sourceFile.copyTo(File(dir, fileName), overwrite = true)
        }
    }

    private fun inferMimeType(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".m4a") -> "audio/mp4"
            lower.endsWith(".opus") || lower.endsWith(".ogg") -> "audio/ogg"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".mp3") -> "audio/mpeg"
            else -> "video/mp4"
        }
    }
}
