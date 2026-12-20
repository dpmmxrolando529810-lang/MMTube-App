#include <jni.h>
#include <fcntl.h>
#include <sys/sendfile.h>
#include <sys/stat.h>
#include <unistd.h>
#include <android/log.h>
#include <algorithm>
#include <cctype>
#include <string>

#define LOG_TAG "MMTubeNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::string toLowerAscii(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(), [](unsigned char c) {
        return static_cast<char>(std::tolower(c));
    });
    return s;
}

}  // namespace

extern "C" {

// Fast C++20 Platform Classifier (Zero Kotlin/JVM Regex Allocation)
JNIEXPORT jstring JNICALL
Java_com_mmtube_app_nativecore_NativeEngine_classifyPlatformNative(
        JNIEnv* env,
        jobject /* thiz */,
        jstring url_jstr) {
    if (url_jstr == nullptr) return env->NewStringUTF("Unknown");
    const char* chars = env->GetStringUTFChars(url_jstr, nullptr);
    if (!chars) return env->NewStringUTF("Unknown");

    std::string lower = toLowerAscii(std::string(chars));
    env->ReleaseStringUTFChars(url_jstr, chars);

    if (lower.find("youtube.com") != std::string::npos || lower.find("youtu.be") != std::string::npos) {
        return env->NewStringUTF("YouTube");
    }
    if (lower.find("facebook.com") != std::string::npos || lower.find("fb.watch") != std::string::npos) {
        return env->NewStringUTF("Facebook");
    }
    if (lower.find("tiktok.com") != std::string::npos) {
        return env->NewStringUTF("TikTok");
    }
    return env->NewStringUTF("Web");
}

// 2026 Max-Speed Flash Pre-Allocation (Zero-Fragmentation Contiguous Blocks via posix_fallocate)
JNIEXPORT jboolean JNICALL
Java_com_mmtube_app_nativecore_NativeEngine_preallocateFileNative(
        JNIEnv* env,
        jobject /* thiz */,
        jstring path_jstr,
        jlong size_bytes) {
    if (!path_jstr || size_bytes <= 0) return JNI_FALSE;
    const char* path = env->GetStringUTFChars(path_jstr, nullptr);
    if (!path) return JNI_FALSE;

    int fd = open(path, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    env->ReleaseStringUTFChars(path_jstr, path);
    if (fd < 0) return JNI_FALSE;

    int rc = posix_fallocate(fd, 0, static_cast<off_t>(size_bytes));
    if (rc != 0) {
        rc = ftruncate(fd, static_cast<off_t>(size_bytes));
    }
    close(fd);
    return (rc == 0) ? JNI_TRUE : JNI_FALSE;
}

// Kernel-Level Zero-Copy Chunk Merger using Linux sendfile()
JNIEXPORT jlong JNICALL
Java_com_mmtube_app_nativecore_NativeEngine_mergeChunksZeroCopyNative(
        JNIEnv* env,
        jobject /* thiz */,
        jobjectArray chunk_paths,
        jstring output_path_jstr) {
    if (!chunk_paths || !output_path_jstr) return -1;

    const char* out_path = env->GetStringUTFChars(output_path_jstr, nullptr);
    if (!out_path) return -1;

    int out_fd = open(out_path, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    env->ReleaseStringUTFChars(output_path_jstr, out_path);
    if (out_fd < 0) {
        LOGE("Failed to open output file for zero-copy merge");
        return -2;
    }

    jsize count = env->GetArrayLength(chunk_paths);
    long long total_bytes = 0;

    for (jsize i = 0; i < count; ++i) {
        auto jpath = static_cast<jstring>(env->GetObjectArrayElement(chunk_paths, i));
        const char* in_path = env->GetStringUTFChars(jpath, nullptr);
        int in_fd = open(in_path, O_RDONLY);
        env->ReleaseStringUTFChars(jpath, in_path);
        env->DeleteLocalRef(jpath);

        if (in_fd < 0) {
            close(out_fd);
            return -3;
        }

        struct stat st {};
        if (fstat(in_fd, &st) == 0 && st.st_size > 0) {
            off_t offset = 0;
            ssize_t remaining = st.st_size;
            while (remaining > 0) {
                ssize_t sent = sendfile(out_fd, in_fd, &offset, static_cast<size_t>(remaining));
                if (sent <= 0) break;
                remaining -= sent;
                total_bytes += sent;
            }
        }
        close(in_fd);
    }

    fsync(out_fd);
    close(out_fd);
    LOGI("Zero-copy merged %lld bytes across %d chunks", total_bytes, count);
    return static_cast<jlong>(total_bytes);
}

}  // extern "C"
