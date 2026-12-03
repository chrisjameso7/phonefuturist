# PhoneFuturist Labs Android app

The app in `android/` is a Trusted Web Activity: it opens `https://phonefuturist.com/app` full screen in Chrome, so every Labs change ships the moment the site deploys. Package name: `com.phonefuturist.labs`.

## Builds

`.github/workflows/android.yml` builds on every change under `android/`, and on demand from **Actions → Android app → Run workflow** (optionally with a version name).

- Always: a debug `.apk` artifact for quick testing.
- With signing secrets: a release `.aab` (upload to Google Play) and a signed `.apk` (install directly).

Repository secrets: `ANDROID_KEYSTORE_BASE64` (the upload keystore, base64), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` (`upload`), `ANDROID_KEY_PASSWORD`.

## Full-screen verification (Digital Asset Links)

`/.well-known/assetlinks.json` lists the upload key's SHA-256 fingerprint. After the first Play upload, copy the **app signing key** SHA-256 from Play Console → Test and release → App integrity into the Worker variable `ANDROID_SHA256_FINGERPRINTS` (comma-separated). Until both match, Chrome shows a URL bar at the top of the app.
