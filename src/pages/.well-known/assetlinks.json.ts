import type { APIRoute } from 'astro';
import { env } from 'cloudflare:workers';

/**
 * Digital Asset Links for the PhoneFuturist Labs Android app (a Trusted Web Activity).
 * Chrome only opens the app without a browser bar if this file lists the app's
 * signing certificates. The upload key is listed here; add Google Play's app signing
 * key (Play Console → Test and release → App integrity) as the Worker variable
 * ANDROID_SHA256_FINGERPRINTS, comma-separated.
 */
const PACKAGE = 'com.phonefuturist.labs';
const UPLOAD_KEY = 'BB:A8:0E:52:5D:C2:B5:79:5B:A2:D3:E2:4D:E4:3E:67:E0:AD:D0:9E:44:30:F2:17:5C:81:08:8B:46:6A:57:E8';
const FINGERPRINT = /^([0-9A-F]{2}:){31}[0-9A-F]{2}$/;

export const GET: APIRoute = () => {
  const extra = String((env as Record<string, unknown>).ANDROID_SHA256_FINGERPRINTS ?? '')
    .split(',').map(value => value.trim().toUpperCase()).filter(value => FINGERPRINT.test(value));
  const fingerprints = [...new Set([UPLOAD_KEY, ...extra])];
  return new Response(JSON.stringify([{
    relation: ['delegate_permission/common.handle_all_urls'],
    target: { namespace: 'android_app', package_name: PACKAGE, sha256_cert_fingerprints: fingerprints },
  }], null, 2), { headers: { 'content-type': 'application/json', 'cache-control': 'public, max-age=3600', 'access-control-allow-origin': '*' } });
};
