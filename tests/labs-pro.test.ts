import { describe, expect, it } from 'vitest';
import { currentPro, needsCheck, planOf, readLifetime, readSubscription } from '../src/lib/labs/pro';

const now = Date.parse('2027-01-10T00:00:00Z');
const sub = (state: string, expiryTime = '2027-02-01T00:00:00Z', productId = 'pf_labs_pro') => ({ subscriptionState: state, lineItems: [{ productId, expiryTime }] });
const row = (over = {}) => ({ active: true, product: 'monthly' as const, expires_at: '2027-02-01T00:00:00Z', checked_at: '2027-01-09T12:00:00Z', ...over });

describe('PF Labs Pro', () => {
  it('knows only our two products', () => {
    expect([planOf('pf_labs_pro'), planOf('pf_labs_pro_lifetime'), planOf('other')]).toEqual(['monthly', 'lifetime', null]);
  });
  it('gives access while a subscription is paid for, and not otherwise', () => {
    expect(readSubscription(sub('SUBSCRIPTION_STATE_ACTIVE'), now).active).toBe(true);
    expect(readSubscription(sub('SUBSCRIPTION_STATE_CANCELED'), now).active).toBe(true);
    expect(readSubscription(sub('SUBSCRIPTION_STATE_CANCELED', '2027-01-01T00:00:00Z'), now).active).toBe(false);
    for (const s of ['SUBSCRIPTION_STATE_ON_HOLD', 'SUBSCRIPTION_STATE_PENDING', 'SUBSCRIPTION_STATE_EXPIRED', 'SUBSCRIPTION_STATE_PAUSED']) expect(readSubscription(sub(s), now).active).toBe(false);
    expect(readSubscription(sub('SUBSCRIPTION_STATE_ACTIVE', undefined, 'something_else'), now).active).toBe(false);
    expect(readSubscription({}, now).active).toBe(false);
  });
  it('reads a lifetime purchase, refunded or pending', () => {
    expect([0, 1, 2, undefined].map(purchaseState => readLifetime({ purchaseState }).active)).toEqual([true, false, false, false]);
  });
  it('works out Pro from saved purchases', () => {
    expect(currentPro([], now).pro).toBe(false);
    expect(currentPro([row({ expires_at: '2027-01-01T00:00:00Z' })], now).pro).toBe(false);
    expect(currentPro([row({ active: false })], now).pro).toBe(false);
    expect(currentPro([row(), row({ product: 'lifetime', expires_at: null })], now)).toEqual({ pro: true, plan: 'lifetime', expiresAt: null });
  });
  it('asks Google again after a period ends, or a day', () => {
    expect(needsCheck(row(), now)).toBe(false);
    expect(needsCheck(row({ expires_at: '2027-01-09T00:00:00Z' }), now)).toBe(true);
    expect(needsCheck(row({ checked_at: '2027-01-08T00:00:00Z' }), now)).toBe(true);
    expect(needsCheck(row({ active: false, checked_at: '2027-01-01T00:00:00Z' }), now)).toBe(false);
  });
});
