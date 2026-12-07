import type { APIRoute } from 'astro';
import { NANOREVIEW_SOC_ROWS, NANOREVIEW_SOC_SOURCE } from '../../../lib/simulation/modules/nanoreview-soc-corpus';

export const prerender = false;

// Chip scores for the app's chip compare, from the same data as /labs/chips.
export const GET: APIRoute = () => new Response(JSON.stringify({
  source: NANOREVIEW_SOC_SOURCE,
  chips: [...NANOREVIEW_SOC_ROWS]
    .sort((a, b) => b.antutu11 - a.antutu11)
    .map(r => ({ soc: r.soc, maker: r.vendor === 'other' ? 'Xiaomi' : r.vendor, gb6Single: r.gb6Single, gb6Multi: r.gb6Multi, antutu11: r.antutu11 })),
}), { headers: { 'content-type': 'application/json', 'cache-control': 'public, max-age=3600' } });
