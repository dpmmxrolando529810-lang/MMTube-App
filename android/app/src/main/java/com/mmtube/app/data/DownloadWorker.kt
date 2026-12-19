package com.mmtube.app.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mmtube.app.MMTubeApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

// Optimization #28: Doze-Aware Background Download + Direct MediaStore Save
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val downloadUrl = inputData.getString("download_url") ?: return@withContext Result.failure()
        val fileName = inputData.getString("file_name") ?: "mmtube_${System.currentTimeMillis()}.mp4"
        val mimeType = inputData.getString("mime_type") ?: "video/mp4"

        val client = (applicationContext as MMTubeApp).httpClient
        val request = Request.Builder().url(downloadUrl).build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext Result.retry()
                val body = response.body ?: return@withContext Result.failure()

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MMTube")
                    }
                    val uri = applicationContext.contentResolver.insert(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        values
                    ) ?: return@withContext Result.failure()

                    applicationContext.contentResolver.openOutputStream(uri)?.use { out ->
                        body.byteStream().copyTo(out, bufferSize = 64 * 1024)
                    }
                } else {
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "MMTube"
                    ).apply { mkdirs() }
                    File(dir, fileName).outputStream().use { out ->
                        body.byteStream().copyTo(out, bufferSize = 64 * 1024)
                    }
                }
            }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}
