# PF Labs: Google Play closed test

## Data safety form (Play Console → App content → Data safety)

Answers for the current app. Update them when Play Billing ships. The app has no ads and doesn't use the advertising ID (the AD_ID permission is removed in the manifest).

- Does the app collect or share user data? **Yes.**
- Is all data encrypted in transit? **Yes** (HTTPS only).
- Can users request deletion? **Yes**: in the app (Account → Delete account) and at https://phonefuturist.com/account/delete.
- Is data shared with third parties? **No.** Supabase, Cloudflare and Google Play Integrity are service providers processing on our behalf, which Play does not count as sharing.

Data types collected:

| Data type | Collected | Optional? | Purpose |
|---|---|---|---|
| Personal info → Email address | Only with an account | Optional | Account management |
| Personal info → User IDs | Account ID, only with an account | Optional | Account management |
| Device or other IDs | Random per-install ID (stored hashed), only when posting a result | Optional | Fraud prevention, security and compliance |
| App info and performance → Diagnostics | Benchmark scores, phone model, chip and test conditions, only when posting | Optional | App functionality (public leaderboard) |

Not collected: location, contacts, photos (Camera X-ray photos are analysed on the phone only and never sent, which Play doesn't count as collection), audio, files, messages, app activity, web browsing, financial info, health.

## App content forms

- **Privacy policy:** https://phonefuturist.com/privacy/labs
- **App access:** everything works without signing in; nothing is behind a login.
- **Ads:** No.
- **Content rating:** questionnaire, category "Utility"; no violence, user-generated content shown publicly is limited to aggregate scores.
- **Target audience:** 18+ (avoids the Families policy; the app isn't designed for children).
- **News app:** No.
- **Account deletion URL:** https://phonefuturist.com/account/delete
- **Foreground service / special permissions:** none. Permissions: internet, network state, Wi-Fi state, camera (Camera X-ray, asked when you start it).

## Closed test steps

1. Add the four `ANDROID_*` signing secrets in GitHub, then run **Actions → Android app → Run workflow** with a version name such as `1.0.0`. Download `pf-labs-release-1.0.0` (contains the `.aab`).
2. Play Console → Create app: name "PF Labs", app, free, default language English (UK or US).
3. Complete the App content forms above and the store listing (text and graphics from the Play listing doc).
4. Testing → Closed testing → create a track, upload the `.aab`, add the testers' Google Group (`PF Labs Testers`) and countries.
5. Share the opt-in link from the track page in the Telegram channel. Testers join the group, open the link, accept, then install from Play.
6. Personal developer accounts: keep at least 12 testers opted in for 14 continuous days before applying for production access.
7. After the first upload, copy the **app signing key** SHA-256 from Play Console → App integrity into the Cloudflare variable `ANDROID_SHA256_FINGERPRINTS`, and link a Google Cloud project there for Play Integrity (`PLAY_INTEGRITY_SERVICE_ACCOUNT`).
