import { APP_PACKAGE, googleAccessToken, sha256Hex, type ServiceAccount } from './app-results';

/** Product IDs in Play Console. They can't be changed once created there. */
export const PLAY_PRODUCTS = { monthly: 'pf_labs_pro', lifetime: 'pf_labs_pro_lifetime' } as const;
export type ProPlan = keyof typeof PLAY_PRODUCTS;

export interface PlayPurchase { active: boolean; plan: ProPlan; expiresAt: string | null; accountHash: string | null }

export function planOf(productId: unknown): ProPlan | null {
  return productId === PLAY_PRODUCTS.monthly ? 'monthly' : productId === PLAY_PRODUCTS.lifetime ? 'lifetime' : null;
}

/** The app sends this hash with a purchase, so Google can tell us which account bought it. */
export const accountHash = (userId: string) => sha256Hex('pro-account:' + userId);

// Cancelled still has access until the period ends; on hold, paused, pending and expired don't.
const ACTIVE_STATES = ['SUBSCRIPTION_STATE_ACTIVE', 'SUBSCRIPTION_STATE_IN_GRACE_PERIOD', 'SUBSCRIPTION_STATE_CANCELED'];

export function readSubscription(body: any, now = Date.now()): PlayPurchase {
  const line = (Array.isArray(body?.lineItems) ? body.lineItems : []).find((l: any) => l?.productId === PLAY_PRODUCTS.monthly);
  const expires = Date.parse(line?.expiryTime ?? '');
  return {
    plan: 'monthly',
    active: ACTIVE_STATES.includes(body?.subscriptionState) && Number.isFinite(expires) && expires > now,
    expiresAt: Number.isFinite(expires) ? new Date(expires).toISOString() : null,
    accountHash: body?.externalAccountIdentifiers?.obfuscatedExternalAccountId ?? null,
  };
}

export function readLifetime(body: any): PlayPurchase {
  return { plan: 'lifetime', active: body?.purchaseState === 0, expiresAt: null, accountHash: body?.obfuscatedExternalAccountId ?? null };
}

/** Asks Google about a purchase. Null means Google doesn't know it; throws when Google can't answer. */
export async function checkPlayPurchase(sa: ServiceAccount, plan: ProPlan, token: string): Promise<PlayPurchase | null> {
  const access = await googleAccessToken(sa, 'https://www.googleapis.com/auth/androidpublisher');
  const base = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${APP_PACKAGE}/purchases`;
  const path = plan === 'monthly'
    ? `/subscriptionsv2/tokens/${encodeURIComponent(token)}`
    : `/products/${PLAY_PRODUCTS.lifetime}/tokens/${encodeURIComponent(token)}`;
  const res = await fetch(base + path, { headers: { authorization: 'Bearer ' + access } });
  if ([400, 404, 410].includes(res.status)) return null;
  if (!res.ok) throw new Error('Google Play purchase check failed: ' + res.status);
  const body = await res.json();
  return plan === 'monthly' ? readSubscription(body) : readLifetime(body);
}

export interface EntitlementRow { active: boolean; product: ProPlan; expires_at: string | null; checked_at: string }

/** Pro right now, from the saved rows. Lifetime wins over a subscription. */
export function currentPro(rows: EntitlementRow[], now = Date.now()): { pro: boolean; plan: ProPlan | null; expiresAt: string | null } {
  const live = rows.filter(r => r.active && (r.product === 'lifetime' || Date.parse(r.expires_at ?? '') > now));
  const best = live.find(r => r.product === 'lifetime')
    ?? live.sort((a, b) => Date.parse(b.expires_at ?? '') - Date.parse(a.expires_at ?? ''))[0];
  return best ? { pro: true, plan: best.product, expiresAt: best.expires_at } : { pro: false, plan: null, expiresAt: null };
}

/** Ask the seller again once a subscription period has passed, and daily so refunds take effect. */
export const needsCheck = (r: EntitlementRow, now = Date.now()) => r.active
  && ((r.expires_at !== null && Date.parse(r.expires_at) <= now) || now - Date.parse(r.checked_at) > 86_400_000);
