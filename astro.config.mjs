import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { defineConfig } from 'astro/config';
import cloudflare from '@astrojs/cloudflare';
import react from '@astrojs/react';

// Hash only static build inputs. Both must be available before first paint.
const hashFile = path => 'sha256-' + createHash('sha256')
  .update(readFileSync(new URL(path, import.meta.url))).digest('base64');

export default defineConfig({
  prefetch: { prefetchAll: false, defaultStrategy: 'hover' },
  output: 'server',

  // Supabase owns sessions; do not auto-provision a second session store.
  session: false,

  markdown: {
    syntaxHighlight: false,
  },

  adapter: cloudflare({
    imageService: 'passthrough',
  }),

  integrations: [react()],

  vite: {
    build: {
      rolldownOptions: {
        output: {
          codeSplitting: {
            groups: [
              { name: 'react-runtime', test: /node_modules[\\/](react|react-dom|scheduler)[\\/]/, priority: 20 },
              // Keep immutable evidence payloads out of the executable simulator chunks.
              { name: 'simulation-data', test: /data[\\/](calibration|catalog)[\\/]/, maxSize: 200000, priority: 15 },
              { name: 'simulation-modules', test: /src[\\/]lib[\\/]simulation[\\/]/, minSize: 40000, maxSize: 240000, priority: 10 },
            ],
          },
        },
      },
    },
    optimizeDeps: {
      include: [
        'astro/assets/services/noop',
        'astro/logger/json',
      ],
    },
  },

  security: {
    // Middleware enforces the exact origin allowlist for all unsafe methods, including trusted domain aliases.
    checkOrigin: false,
    csp: {
      styleDirective: { hashes: [hashFile('./src/styles/page-motion.css')], resources: ["'self'"] },
      scriptDirective: { hashes: [hashFile('./src/lib/theme-init.js')], resources: ["'self'"] },
      directives: [
        "default-src 'self'",
        // connect-src is set per page in Page.astro (ad pages need Google's ad hosts);
        // two connect-src directives would make browsers ignore the second one.
        "img-src 'self' data: blob: https:",
        "form-action 'self'",
        "base-uri 'self'",
        "object-src 'none'",
      ],
    },
  },
});
