import { describe, expect, it } from 'vitest';
import { boundedForm, validOrigin, validPassword } from '../src/lib/security';
describe('authentication request boundaries', () => {
  it('rejects foreign and missing origins', () => {
    expect(validOrigin(null, 'https://phonefuturist.test')).toBe(false);
    expect(validOrigin('null', 'https://phonefuturist.test')).toBe(false);
    expect(validOrigin('https://phonefuturist.test.attacker.test', 'https://phonefuturist.test')).toBe(false);
    expect(validOrigin('https://phonefuturist.test', 'https://phonefuturist.test')).toBe(true);
  });
  it('bounds password sizes', () => { expect(validPassword('x'.repeat(7))).toBe(false); expect(validPassword('x'.repeat(8))).toBe(true); expect(validPassword('x'.repeat(129))).toBe(false); });
  it('rejects oversized bodies even without Content-Length', async () => {
    await expect(boundedForm(new Request('https://app.test', { method: 'POST', headers: {'Content-Type':'application/x-www-form-urlencoded'}, body: 'x'.repeat(17000) }))).rejects.toThrow('Form too large');
  });
  it('rejects unsupported content types', async () => {
    await expect(boundedForm(new Request('https://app.test', { method: 'POST', body: '{}' }))).rejects.toThrow('Unsupported form');
  });
});
