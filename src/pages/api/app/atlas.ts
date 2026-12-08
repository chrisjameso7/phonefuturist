import type { APIRoute } from 'astro';
import { ATLAS_SOURCES, atlasChips } from '../../../lib/labs/silicon-atlas';

export const prerender = false;

// PF Silicon Atlas for the app: benchmarks, measured efficiency curves and sourced specs per chip.
export const GET: APIRoute = () => new Response(JSON.stringify({ sources: ATLAS_SOURCES, chips: atlasChips() }), {
  headers: { 'content-type': 'application/json', 'cache-control': 'public, max-age=3600' },
});
