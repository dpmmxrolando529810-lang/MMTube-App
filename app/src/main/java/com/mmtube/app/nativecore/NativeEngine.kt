package com.mmtube.app.nativecore

object NativeEngine {
    init {
        System.loadLibrary("mmtube_native")
    }

    external fun classifyPlatformNative(url: String): String
    external fun preallocateFileNative(path: String, sizeBytes: Long): Boolean
    external fun mergeChunksZeroCopyNative(chunkPaths: Array<String>, outputPath: String): Long
}
