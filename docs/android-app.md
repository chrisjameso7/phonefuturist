# PF Labs Android app

`android/` is the native PF Labs app: Kotlin and Jetpack Compose with Material 3, package `com.phonefuturist.labs` (kept from the old web wrapper so the signing key and Play listing carry over). Minimum Android 8 (API 26).

## Layout

- `android/engine`: the PF Bench engine in portable C++ (CPU workloads with the web edition's checksums, multi-core, memory bandwidth and latency, storage with direct I/O). No Android APIs, so the iOS app can compile the same files.
- `android/shared`: Kotlin Multiplatform module for logic the future SwiftUI app will share: the capability registry (`Reading`, `Capability`), versioned scoring (`ScoreCard`, `Methodology`) and device models. No Android APIs.
- `android/app`: the Android app. `device/DeviceReader.kt` reads what Android exposes without root; anything hidden comes back as `Reading.Unavailable` with a reason, never a guess. `ui/` holds the screens.
- Phones get the floating pill navigation; foldables and tablets get a navigation rail and two-pane layouts split at the centre (the hinge on book-style folds).

PF Bench runs: single-core on each core cluster (pinned), multi-core as measured scaling (a smaller suite repeated on one fast core, then on every core at once, with clock speeds recorded), an OpenGL ES 3.1 compute GPU test whose output is checked against the CPU (Vulkan later), memory and a 256 MB storage test (shown, not in the overall). Results are stored locally with Room. Native scores use the `pf-bench-native-2` method with provisional reference times until calibration.

Build plan and roadmap: the PF Labs native app build plan doc. Designs: the PF Labs design canvas.

## Builds

`.github/workflows/android.yml` runs the shared tests and builds on every change under `android/`, and on demand from **Actions → Android app → Run workflow**.

- Always: a debug `.apk` artifact for quick testing.
- With signing secrets: a release `.aab` (upload to Google Play) and a signed `.apk`.

Repository secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` (`upload`), `ANDROID_KEY_PASSWORD`.

## Posting results (no account)

The app posts results anonymously to `POST /api/labs/app-results`; the board is `GET /api/labs/app-results?form=phone|foldable|tablet` (medians per model). Each install has a random id (one latest result per install), the Worker checks a Play Integrity token whose nonce is a hash of the result, the database limits each network to 10 posts an hour, and runs on a charger or with under 80% coverage never count.

Cloudflare secrets for the Worker:

- `SUPABASE_SECRET_KEY` (or `SUPABASE_SERVICE_ROLE_KEY`): the Supabase secret key (`sb_secret_…`) or legacy service_role key, from Supabase → Project Settings → API keys. Required to accept posts. Website sign-in only uses the publishable key, so this is a separate secret.
- `PLAY_INTEGRITY_SERVICE_ACCOUNT`: JSON key of a Google Cloud service account in the Cloud project linked to the app in Play Console (Play Console → Test and release → App integrity), with the Play Integrity API enabled. Until it's set, posts are stored as unverified.
- `PLAY_INTEGRITY_REQUIRED`: set to `true` once the app is on Play, so the board shows only verified results.

## Optional accounts

Signing in is optional; every feature works without it. The app holds no Supabase key: it calls `/api/app/auth/{signin,signup,refresh,recover,signout,delete,exchange}` and `GET /api/app/auth/google?challenge=…` on the website, which use the publishable key and return session tokens. Tokens stay on the phone (excluded from backups). Google sign-in uses PKCE through the website and returns to the app at `phonefuturistlabs://auth`.

Setup: in Supabase → Authentication → URL Configuration, the redirect allow list must include `https://phonefuturist.com/auth/callback?app=1` (or a wildcard such as `https://phonefuturist.com/**`).

Account deletion (required by Google Play): in the app under Account, and on the web at `/account/delete`. Both call `delete_my_account()`, which refuses staff accounts and accounts with published work.

## Real work in PF Bench (pf-bench-full-3)

PF Bench and PF Bench Full used to be two tests. Now one run does both: the core tests first (about a
minute, scored exactly as before), then real work (about five more). The core result is saved before real
work starts, so stopping early or a failure there never loses it. Real work has its own scores and is
posted to its own table (`test: "full"`), shown as a column on the PF Bench board.

The tests:

- **Game physics** (C++): 3,000 discs with gravity, grid broad phase and collisions, 900 steps.
- **Text and data** (C++): a 12 MB English-like corpus; word counts in a hash table, phrase search,
  every sentence to JSON and parsed back.
- **Photo editing**: 20 photos at 12 MP (4000x3000). Each is decoded, given a tone curve,
  saturation and a soft blur in the engine, halved and re-encoded as JPEG. 8 photos on one core,
  then all 20 with as many workers as free memory allows (about 150 MB each).

Physics and text have fixed checksums, checked in CI on GCC and Clang (`engine/full_selftest.cpp`).
Scores: 2000 = the reference machine, provisional until calibrated on reference phones.

The photos are openly licensed Wikimedia Commons Featured Pictures (CC0, CC BY, CC BY-SA, public
domain). CI downloads them with `android/tools/fetch_bench_assets.py` into the `benchassets`
install-time asset pack and writes `credits.json`, shown in the app. Pin the set by copying the
titles the script prints into `android/tools/bench_photos.txt`. Debug APKs don't include asset
packs, so they run the physics and text tests only. CI also builds a universal APK from the
bundle with bundletool so testers outside Play get the photos too.

## PF Labs Pro

Sold through Google Play Billing on Android (`pro/Pro.kt`), checked by our server with Google (`/api/app/pro`) and saved to the PhoneFuturist account when signed in.

| Play Console product | Type | Price |
|---|---|---|
| `pf_labs_pro` | Subscription, one auto-renewing monthly base plan | $4.99 |
| `pf_labs_pro_lifetime` | One-time product | $49.99 |

- Every tool stays open until Google Play has offered these products on that phone. After that, each Pro tool has one free try.
- Free for everyone: camera score, camera specs, PF Bench, PF Volume (60 seconds), the 3-minute throttling test and the leaderboards.
- The server check uses the Play Integrity service account. In Play Console it also needs **View financial data** and **Manage orders and subscriptions**, and its Cloud project needs the Google Play Android Developer API turned on. Until then the app trusts Google Play on the phone.
- Table: `app_pro_entitlements`, server only.
