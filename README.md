# MMTube App & PWA Monorepo (2026 Max-Speed Architecture)

100% Free, No-PC Monorepo containing:
- **`android/`** — Native Android App (**Kotlin 2.1 + Jetpack Compose + Material 3 Adaptive + C++20 Android NDK**) covering **Android 7.0 (API 24) to Android 17+ (API 37+)** across Phone, Tablet, Flip, and Fold.
- **`web/`** — Ultra-fast **Responsive PWA** for **iPhone, iPad, iPhone Duo (5.4" / 7.6"), Android, and Desktop** (installable on Safari Home Screen, 0$ Apple fee).
- **`.github/workflows/`** — 100% Free GitHub Actions CI/CD that automatically builds Signed/Release Android APKs (`arm64-v8a` + Universal, 16 KB page aligned) and deploys the PWA Website to GitHub Pages.

## Quick Setup (Phone Browser Only — No PC Needed)

1. Create a new GitHub repository named `MMTube-App` (Public for unlimited free GitHub Actions & GitHub Pages).
2. Upload all files from this monorepo keeping the folder structure (`android/`, `web/`, `.github/`).
3. **Deploy Website (PWA for iOS/iPad/iPhone Duo & Web)**:
   - Go to **Settings → Pages → Build and deployment → Source: GitHub Actions**.
   - Push or run **Actions → Deploy MMTube Web PWA** → Your live HTTPS PWA URL is ready!
   - On iPhone / iPad / iPhone Duo: open the URL in **Safari → Share → Add to Home Screen**.
4. **Build Android APK (No PC)**:
   - Go to **Actions → Build MMTube Android APK (Kotlin + C++20 NDK)** → **Run workflow**.
   - Download `MMTube-arm64-v8a-release.apk` from the workflow **Artifacts** (or Releases on `v*` tags).
5. **Connect to Your MMTube Backend**:
   - Open Settings inside the Website or Android App and enter your **MMTube Cloudflare Worker API URL** (or Telegram Bot username like `@YourMMTubeBot`).

## Implemented 2026 Optimizations (All 28 Layers)
- **Native Core**: C++20 Android NDK (`-O3`, `-flto`, `-Wl,-z,max-page-size=16384`), Zero-Copy `sendfile()` chunk merge, ADPF (`APerformanceHintManager`), 16 KB memory page alignment.
- **Compiler & OS**: `compileSdk = 37` / `targetSdk = 37` (Android 17 Lock-Free MessageQueue, Generational GC, Vulkan Mandatory Pipeline, Smart Activity Recreation), R8 Full Mode, Resource Shrinking, ABI Splits, Uncompressed `.so`, Baseline Profiles + `profileinstaller`.
- **Jetpack Compose**: Kotlin 2.1 K2 Compiler + Strong Skipping, Material 3 Adaptive (`WindowSizeClass` for Phone/Flip/Fold/Tablet), `collectAsStateWithLifecycle`, `LazyColumn` stable `key`/`contentType`, `derivedStateOf`, `graphicsLayer` phase deferral, `drawWithCache`, Coil 3 `AsyncImage`.
- **Network & Background**: Zero-reflection `kotlinx.serialization`, OkHttp HTTP/2 + pre-warming, Doze-aware Expedited `WorkManager` + `ForegroundService(dataSync)`, `MediaStore` direct Gallery save, Android Share Sheet (`Share -> MMTube`).
