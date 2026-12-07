# PF Labs Android app

`android/` is the native PF Labs app: Kotlin and Jetpack Compose with Material 3, package `com.phonefuturist.labs` (kept from the old web wrapper so the signing key and Play listing carry over). Minimum Android 8 (API 26).

## Layout

- `android/engine` — the PF Bench engine in portable C++ (CPU workloads with the web edition's checksums, multi-core, memory bandwidth and latency, storage with direct I/O). No Android APIs, so the iOS app can compile the same files.
- `android/shared` — Kotlin Multiplatform module for logic the future SwiftUI app will share: the capability registry (`Reading`, `Capability`), versioned scoring (`ScoreCard`, `Methodology`) and device models. No Android APIs.
- `android/app` — the Android app. `device/DeviceReader.kt` reads what Android exposes without root; anything hidden comes back as `Reading.Unavailable` with a reason, never a guess. `ui/` holds the screens.
- Phones get the floating pill navigation; foldables and tablets get a navigation rail and two-pane layouts split at the centre (the hinge on book-style folds).

PF Bench runs: single-core on each core cluster (pinned), multi-core with one pinned thread per core, an OpenGL ES 3.1 compute GPU test (Vulkan later), memory and a 256 MB storage test. Results are stored locally with Room. Native scores use the `pf-bench-native-1` method with provisional reference times until calibration.

Build plan and roadmap: the PF Labs native app build plan doc. Designs: the PF Labs design canvas.

## Builds

`.github/workflows/android.yml` runs the shared tests and builds on every change under `android/`, and on demand from **Actions → Android app → Run workflow**.

- Always: a debug `.apk` artifact for quick testing.
- With signing secrets: a release `.aab` (upload to Google Play) and a signed `.apk`.

Repository secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` (`upload`), `ANDROID_KEY_PASSWORD`.
