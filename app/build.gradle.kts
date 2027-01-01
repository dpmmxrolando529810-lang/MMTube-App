plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val appMinor = (project.findProperty("appMinor") as String?)?.toIntOrNull() ?: 0
val appVersionName = (project.findProperty("appVersionName") as String?)
    ?.takeIf { it.isNotBlank() }
    ?: "V2.$appMinor"

android {
    namespace = "com.mmtube.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mmtube.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 300 + appMinor
        versionName = appVersionName
        buildConfigField("int", "CI_RUN_NUMBER", "$appMinor")

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++20", "-O3", "-flto", "-fvisibility=hidden")
                arguments += listOf("-DANDROID_STL=c++_static")
            }
        }
    }

    // Secure Release Signing: zero hardcoded passwords in public repo (reads from GitHub Secrets env vars)
    signingConfigs {
        create("release") {
            val ksPath = System.getenv("DOWNMAL_KEYSTORE_PATH").takeIf { !it.isNullOrBlank() }
                ?: "downmal-release.jks"
            val ksFile = file(ksPath).takeIf { it.exists() } ?: file("mmtube-release.jks")
            storeFile = ksFile
            storePassword = System.getenv("DOWNMAL_STORE_PASS").takeIf { !it.isNullOrBlank() }
                ?: System.getenv("MMTUBE_STORE_PASS").takeIf { !it.isNullOrBlank() }
                ?: ""
            keyAlias = System.getenv("DOWNMAL_KEY_ALIAS").takeIf { !it.isNullOrBlank() }
                ?: System.getenv("MMTUBE_KEY_ALIAS").takeIf { !it.isNullOrBlank() }
                ?: ""
            keyPassword = System.getenv("DOWNMAL_KEY_PASS").takeIf { !it.isNullOrBlank() }
                ?: System.getenv("MMTUBE_KEY_PASS").takeIf { !it.isNullOrBlank() }
                ?: ""
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // 16 KB Page Size Alignment (Android 15-17+) + ABI Splits
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlinOptions {
        jvmTarget = "21"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    // Jetpack Compose + Material 3 Adaptive + WindowManager 1.5.1 (Phone, Tablet, Flip, Fold, Desktop)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.window:window:1.5.1")

    // Zero-Reflection JSON Serialization + Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")

    // 2026 MAX-SPEED NETWORKING: Chromium Cronet HTTP/3 (QUIC + 0-RTT + Brotli + 16KB Ready) + OkHttp
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.chromium.net:cronet-bundled:500.1.0")
    implementation("com.google.net.cronet:cronet-okhttp:0.1.2")

    // Doze-Aware Expedited Background Download
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    // ART AOT Baseline & Startup Profile Installer for Sideload APKs
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
}
