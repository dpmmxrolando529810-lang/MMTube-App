package com.mmtube.app

import android.app.Application
import android.os.StrictMode
import com.google.net.cronet.okhttptransport.CronetInterceptor
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.chromium.net.CronetEngine
import java.io.File
import java.util.concurrent.TimeUnit

class MMTubeApp : Application() {

    // 2026 Ultimate Network Engine: Chromium Cronet HTTP/3 (QUIC + 0-RTT + Brotli + Connection Migration)
    val cronetEngine: CronetEngine? by lazy {
        runCatching {
            val storageDir = File(cacheDir, "cronet_h3_cache").apply { mkdirs() }
            CronetEngine.Builder(this)
                .setStoragePath(storageDir.absolutePath)
                .enableHttpCache(CronetEngine.Builder.HTTP_CACHE_DISK, 32L * 1024L * 1024L)
                .enableHttp2(true)
                .enableQuic(true)
                .enableBrotli(true)
                .addQuicHint("thukhant-mmtube-api.hf.space", 443, 443)
                .build()
        }.getOrNull()
    }

    val isHttp3Active: Boolean
        get() = cronetEngine != null

    val httpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 24
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(24, 5, TimeUnit.MINUTES))
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .apply {
                cronetEngine?.let { engine ->
                    addInterceptor(CronetInterceptor.newBuilder(engine).build())
                }
            }
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build()
            )
        }
    }
}
