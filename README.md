# PhoneFuturist

Phone news, leaks and hardware analysis at [phonefuturist.com](https://phonefuturist.com), plus **PF Labs**, our app for testing your own phone or PC.

This repo holds the website and both apps. The website and the Android app share one Supabase database.

## What's in here

| Folder | What it is |
| --- | --- |
| `src/` | The website. Astro + React + TypeScript, server-rendered on Cloudflare Workers |
| `src/pages/studio/` | Studio, where the team writes, reviews and publishes stories |
| `src/pages/api/labs/` | Endpoints the app posts benchmark results to |
| `android/` | PF Labs, a native Kotlin + Jetpack Compose app ([details](docs/android-app.md)) |
| `windows/` | PF Labs for Windows, a WinUI 3 app that shares the benchmark engine ([details](windows/README.md)) |
| `supabase/migrations/` | Database schema, row-level security and functions, in order |
| `wasm/` | The C source for the browser version of PF Bench |
| `tests/` | Vitest tests for the site and API |
| `scripts/` | Build, calibration and release checks |
| `docs/` | Setup, security and app guides. Older planning notes live in `docs/archive/` |

## PF Labs

PF Labs runs the same tests on every Android phone and shows its working.

- **PF Bench**: CPU single-core and multi-core, GPU, memory and storage
- **PF Bench Full**: heavier real-world workloads (physics, photo editing, documents, maps)
- **Device Passport**: a dated health check of a phone that you can keep, compare or share as a signed report
- **Inspector, Camera Lab, display and battery tools**

Results are anonymous. A result only counts on the public leaderboard if Google Play Integrity confirms it came from the Play Store app on a real phone. The app is in closed testing on Google Play.

## Running the website locally

You need Node 22.12 or newer.

```sh
npm ci
cp .dev.vars.example .dev.vars   # then fill in APP_ORIGIN, SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY
npm run dev
```

Pages that need an account return a 503 until Supabase is configured. That's deliberate: they fail closed rather than pretending to work.

Before opening a pull request:

```sh
npm run verify   # type check, tests, calibration checks, production build
```

## Building the app

Open `android/` in Android Studio, or with Gradle 8 and JDK 21 installed:

```sh
cd android
gradle :app:assembleDebug
```

CI builds the signed Play bundle on every push to `main` and runs the app on an emulator for each pull request. Signing keys live in GitHub secrets, never in the repo.

## Deploying

Pushing to `main` deploys the website to Cloudflare Workers. Database changes go in a new file under `supabase/migrations/` and are applied in the Supabase SQL editor.

More detail: [setup](docs/setup.md), [security](docs/security.md), [backups](docs/backup-restore.md), [newsletter](docs/newsletter.md), [Play testing](docs/play-closed-test.md).

## Contact

contact@phonefuturist.com
