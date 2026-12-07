/**
 * Optional accounts for the PF Labs app. The app never holds a Supabase key: it talks to
 * these endpoints, which use the site's publishable key and return session tokens. The
 * same PhoneFuturist account works on the website.
 */
import { validPassword } from './security';

export const APP_AUTH_SCHEME = 'phonefuturistlabs://auth';

export type AppSession = { accessToken: string; refreshToken: string; expiresAt: number; userId: string; email: string | null };

export function sessionJson(s: { access_token: string; refresh_token: string; expires_at?: number; expires_in?: number; user?: { id: string; email?: string | null } | null }): AppSession | null {
  if (!s?.access_token || !s.refresh_token || !s.user?.id) return null;
  const expiresAt = s.expires_at ?? Math.floor(Date.now() / 1000) + (s.expires_in ?? 3600);
  return { accessToken: s.access_token, refreshToken: s.refresh_token, expiresAt, userId: s.user.id, email: s.user.email ?? null };
}

export function credentials(body: unknown): { email: string; password: string } | string {
  if (!body || typeof body !== 'object') return 'Invalid request.';
  const b = body as Record<string, unknown>;
  const email = typeof b.email === 'string' ? b.email.trim() : '';
  const password = typeof b.password === 'string' ? b.password : '';
  if (!email || email.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) return 'Enter a valid email address.';
  if (!validPassword(password)) return 'Use a password of 12 to 128 characters.';
  return { email, password };
}

/** PKCE challenge from the app: base64url SHA-256, 43 characters. */
export const validChallenge = (v: string | null) => !!v && /^[A-Za-z0-9_-]{43}$/.test(v);
/** PKCE verifier: 43 to 128 unreserved characters. */
export const validVerifier = (v: unknown): v is string => typeof v === 'string' && /^[A-Za-z0-9._~-]{43,128}$/.test(v);

export function bearer(request: Request) {
  const h = request.headers.get('authorization') ?? '';
  const m = /^Bearer ([A-Za-z0-9._-]{20,4096})$/.exec(h);
  return m ? m[1] : null;
}
