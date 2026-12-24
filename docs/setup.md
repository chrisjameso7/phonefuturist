# Setup

## Running locally

Use Node 22.12 or newer, then:

```sh
npm ci
cp .dev.vars.example .dev.vars
npm run dev
```

Fill in `.dev.vars`:

- `APP_ORIGIN`: the exact origin, e.g. `http://localhost:4321`, with no trailing slash.
- `SUPABASE_URL`: the project's API URL.
- `SUPABASE_PUBLISHABLE_KEY`: the publishable key. Never put the secret key here.

Without these, public pages still render, but account, sign-in and Studio pages return 503 on purpose.

## Supabase

1. Use a separate project for development and keep production on its own.
2. Keep email confirmation on, require passwords of at least 12 characters, and turn on TOTP for MFA.
3. Set up a custom SMTP sender (we use Resend) so verification and password-reset emails reach real inboxes.
4. Set the Auth Site URL to the site's origin and allow `/auth/callback` and `/auth/callback?next=/account/password` as redirects. Don't use wildcard redirects in production.
5. For Google sign-in, create an OAuth web client in Google Cloud with Supabase's callback URL (`https://PROJECT_REF.supabase.co/auth/v1/callback`) and enter the client ID and secret in Supabase, not in this repo.
6. Apply everything in `supabase/migrations/` in filename order.

## Cloudflare

The site runs on the free Workers plan. Set the same three variables in the Worker's settings, plus the secrets listed in [android-app.md](android-app.md) if the app's result posting should work.

`npm run deploy` builds and deploys with your own Wrangler login. Normally you don't need it: pushing to `main` deploys automatically. Keep preview and production variables separate, and never give pull requests from forks production credentials.

## Checklist before a big release

- [ ] `npm run verify` passes from a clean install
- [ ] Migrations replay cleanly on a fresh project and the Supabase security advisor is clear
- [ ] Sign-up, verification email, password reset, Google sign-in and MFA all work on the live site
- [ ] Signing out ends the session; suspended accounts are locked out straight away
- [ ] Pages work with the keyboard and on a phone

## Incoming email

Mail to any phonefuturist.com address arrives at Resend (the domain's MX record) and Resend calls `/api/inbound-email`, which forwards it to the owner's Gmail with replies going to the sender. The endpoint reads its signing secret from Resend with `RESEND_API_KEY`, so it needs no other setup. `INBOUND_FORWARD_TO` changes where mail goes.
