import { describe, expect, it } from 'vitest';
import { bearer, credentials, sessionJson, validChallenge, validVerifier } from '../src/lib/app-auth';

describe('PF Labs app accounts', () => {
  it('applies the website password rules', () => {
    expect(credentials({ email: 'a@b.co', password: 'short' })).toBe('Use a password of 12 to 128 characters.');
    expect(credentials({ email: 'not-an-email', password: 'long enough password' })).toBe('Enter a valid email address.');
    expect(credentials({ email: ' a@b.co ', password: 'long enough password' })).toEqual({ email: 'a@b.co', password: 'long enough password' });
  });

  it('returns only what the app needs from a session', () => {
    const s = sessionJson({ access_token: 'a'.repeat(30), refresh_token: 'r'.repeat(20), expires_at: 100, user: { id: 'u1', email: 'a@b.co' } });
    expect(s).toEqual({ accessToken: 'a'.repeat(30), refreshToken: 'r'.repeat(20), expiresAt: 100, userId: 'u1', email: 'a@b.co' });
    expect(sessionJson({ access_token: 'x', refresh_token: '', user: null })).toBeNull();
  });

  it('checks PKCE values and bearer tokens', () => {
    expect(validChallenge('A'.repeat(43))).toBe(true);
    expect(validChallenge('A'.repeat(42))).toBe(false);
    expect(validVerifier('a'.repeat(64))).toBe(true);
    expect(validVerifier('a b')).toBe(false);
    expect(bearer(new Request('https://x', { headers: { authorization: 'Bearer ' + 'e'.repeat(40) } }))).toBe('e'.repeat(40));
    expect(bearer(new Request('https://x'))).toBeNull();
  });
});
