import { env } from 'cloudflare:workers';
import { createClient } from '@supabase/supabase-js';
import { getSecret } from 'astro:env/server';
import { LAB_PROJECT } from './http';

/** Server-key Supabase client for the Labs project, or null when it isn't configured. Server code only. */
export function labAdmin() {
  const e = env as Record<string, unknown>;
  let key: string | null = null;
  for (const name of ['SUPABASE_SECRET_KEY', 'SUPABASE_SERVICE_ROLE_KEY']) {
    const v = e[name];
    if (typeof v === 'string' && (v.startsWith('sb_secret_') || v.split('.').length === 3)) { key = v; break; }
  }
  const url = getSecret('SUPABASE_URL');
  if (!key || !url || ![LAB_PROJECT + '.supabase.co', 'localhost', '127.0.0.1'].includes(new URL(url).hostname)) return null;
  return createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });
}
