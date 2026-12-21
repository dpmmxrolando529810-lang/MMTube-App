package com.mmtube.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.SystemClock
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
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

// 2026 MAX-CEILING Worker v2.1.1:
// Verified HTTP 206 Partial Content check + 16-Chunk Direct pwrite64 (Zero-Merge IS_PENDING MediaStore)
// + 256KB DirectByteBuffer + Live MB/s Telemetry + Clean 100% Completion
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
            .setContentTitle("MMTube Max v2.1")
            .setContentText("H3 QUIC 16-Chunk Download in progress...")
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
        val preallocatedTemp = File(tempDir, fileName)

        return@withContext runCatching {
            setProgress(workDataOf("progress" to 2, "speed_mbps" to 0.0))
            val (contentLength, verified206) = probeRangeSupport(client, downloadUrl)

            if (verified206 && contentLength >= 2L * 1024L * 1024L) {
                // Path A: Direct 16-Chunk pwrite64 straight into MediaStore IS_PENDING (1x write, 0ms merge)
                val directSaved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching {
                        downloadDirectToMediaStore(client, downloadUrl, contentLength, fileName, mimeType)
                    }.getOrDefault(false)
                } else {
                    false
                }

                if (!directSaved) {
                    // Path B: posix_fallocate() single file + 16-Chunk pwrite64 + copy to Downloads
                    NativeEngine.preallocateFileNative(preallocatedTemp.absolutePath, contentLength)
                    RandomAccessFile(preallocatedTemp, "rw").use { raf ->
                        raf.setLength(contentLength)
                        downloadParallelToChannel(client, downloadUrl, contentLength, raf.channel)
                    }
                    setProgress(workDataOf("progress" to 98, "speed_mbps" to 0.0))
                    saveToDownloads(preallocatedTemp, fileName, mimeType)
                }
            } else {
                downloadSingleStream(client, downloadUrl, contentLength, preallocatedTemp)
                setProgress(workDataOf("progress" to 98, "speed_mbps" to 0.0))
                saveToDownloads(preallocatedTemp, fileName, mimeType)
            }

            setProgress(workDataOf("progress" to 100, "speed_mbps" to 0.0))
            Result.success(workDataOf("file_name" to fileName))
        }.getOrElse {
            Result.failure(workDataOf("error" to (it.message ?: "Download failed")))
        }.also {
            tempDir.deleteRecursively()
        }
    }

    // Verify true HTTP 206 Partial Content before launching 16 parallel chunks (prevents 16x full-file downloads)
    private fun probeRangeSupport(client: OkHttpClient, url: String): Pair<Long, Boolean> {
        val rangeProbe = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-0")
            .get()
            .build()
        return runCatching {
            client.newCall(rangeProbe).execute().use { resp ->
                if (resp.code == 206) {
                    val cr = resp.header("Content-Range") // e.g. "bytes 0-0/12345678"
                    val total = cr?.substringAfter("/")?.toLongOrNull() ?: -1L
                    Pair(total, total > 0L)
                } else {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    Pair(len, false)
                }
            }
        }.getOrDefault(Pair(-1L, false))
    }

    private suspend fun downloadDirectToMediaStore(
        client: OkHttpClient,
        url: String,
        totalBytes: Long,
        fileName: String,
        mimeType: String
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val resolver = applicationContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MMTube")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false

        return try {
            resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                FileOutputStream(pfd.fileDescriptor).channel.use { channel ->
                    downloadParallelToChannel(client, url, totalBytes, channel)
                    channel.force(false)
                }
            } ?: error("Cannot open MediaStore FD")

            val doneValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, doneValues, null, null)
            true
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            false
        }
    }

    private suspend fun downloadParallelToChannel(
        client: OkHttpClient,
        url: String,
        totalBytes: Long,
        channel: FileChannel
    ) = coroutineScope {
        val chunkCount = 16
        val chunkSize = (totalBytes + chunkCount - 1) / chunkCount
        val downloadedTotal = AtomicLong(0L)
        val lastReportedPct = AtomicInteger(2)
        val startMs = SystemClock.elapsedRealtime()

        (0 until chunkCount).mapNotNull { idx ->
            val start = idx * chunkSize
            if (start >= totalBytes) return@mapNotNull null
            val end = minOf(totalBytes - 1, start + chunkSize - 1)
            val expectedChunkLen = end - start + 1

            async(Dispatchers.IO) {
                val req = Request.Builder()
                    .url(url)
                    .header("Range", "bytes=$start-$end")
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (resp.code != 206) error("Chunk $idx expected 206, got HTTP ${resp.code}")
                    val body = resp.body ?: error("Empty chunk $idx")
                    val rawBuf = ByteArray(256 * 1024)
                    val directBuf = ByteBuffer.allocateDirect(256 * 1024)
                    var writeOffset = start
                    var chunkRead = 0L

                    body.byteStream().use { input ->
                        while (chunkRead < expectedChunkLen) {
                            val toRead = minOf(rawBuf.size.toLong(), expectedChunkLen - chunkRead).toInt()
                            val read = input.read(rawBuf, 0, toRead)
                            if (read <= 0) break
                            directBuf.clear()
                            directBuf.put(rawBuf, 0, read)
                            directBuf.flip()
                            while (directBuf.hasRemaining()) {
                                val written = channel.write(directBuf, writeOffset)
                                writeOffset += written
                            }
                            chunkRead += read

                            val done = downloadedTotal.addAndGet(read.toLong())
                            val pct = ((done * 95L) / totalBytes).toInt().coerceIn(2, 97)
                            val prev = lastReportedPct.get()
                            if (pct >= prev + 2 && lastReportedPct.compareAndSet(prev, pct)) {
                                val elapsedSec = ((SystemClock.elapsedRealtime() - startMs).coerceAtLeast(100L)) / 1000.0
                                val mbps = (done / (1024.0 * 1024.0)) / elapsedSec
                                setProgress(workDataOf("progress" to pct, "speed_mbps" to mbps))
                            }
                        }
                    }
                }
            }
        }.awaitAll()
    }

    private suspend fun downloadSingleStream(
        client: OkHttpClient,
        url: String,
        expectedBytes: Long,
        outputFile: File
    ): File {
        val startMs = SystemClock.elapsedRealtime()
        val req = Request.Builder().url(url).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body ?: error("Empty response body")
            val total = if (expectedBytes > 0) expectedBytes else body.contentLength()
            var copied = 0L
            var lastPct = 2
            val buf = ByteArray(256 * 1024)
            body.byteStream().use { input ->
                outputFile.outputStream().use { out ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        copied += read
                        if (total > 0) {
                            val pct = ((copied * 95L) / total).toInt().coerceIn(2, 97)
                            if (pct >= lastPct + 2) {
                                lastPct = pct
                                val elapsedSec = ((SystemClock.elapsedRealtime() - startMs).coerceAtLeast(100L)) / 1000.0
                                val mbps = (copied / (1024.0 * 1024.0)) / elapsedSec
                                setProgress(workDataOf("progress" to pct, "speed_mbps" to mbps))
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
                sourceFile.inputStream().use { input -> input.copyTo(out, 256 * 1024) }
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
