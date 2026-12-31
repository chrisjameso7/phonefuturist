import { prefetch } from 'astro:prefetch';

// Sample only during route and drawer motion. Two missed 30fps deadlines
// disable blur and stagger for this document.
export function enhanceMotion(signal: AbortSignal) {
  const root = document.documentElement;
  const reduce = matchMedia('(prefers-reduced-motion: reduce)');
  const nav = navigator as Navigator & { deviceMemory?: number; connection?: { saveData?: boolean } };
  if ((nav.deviceMemory ?? 8) < 4 || nav.connection?.saveData) root.dataset.motionLite = '';

  let frame = 0;
  const stop = () => { cancelAnimationFrame(frame); frame = 0; };
  const sample = () => {
    if (frame || reduce.matches || root.hasAttribute('data-motion-lite') || document.hidden) return;
    let previous = performance.now(), late = 0;
    const until = previous + 280;
    const check = (now: number) => {
      frame = 0;
      if (now - previous > 34 && ++late >= 2) {
        root.dataset.motionLite = '';
        return;
      }
      previous = now;
      if (now < until && !document.hidden) frame = requestAnimationFrame(check);
    };
    frame = requestAnimationFrame(check);
  };
  sample();
  document.querySelector('#mobile-menu')?.addEventListener('beforetoggle', sample, { signal });
  window.addEventListener('pagehide', stop, { signal });
  window.addEventListener('pageshow', event => { if (event.persisted) sample(); }, { signal });

  // Only server-approved links opt in. Astro deduplicates hover, viewport
  // and touch intent, and respects slow connections and data saver.
  document.addEventListener('touchstart', event => {
    if (event.touches.length !== 1 || !(event.target instanceof Element)) return;
    const a = event.target.closest<HTMLAnchorElement>('a[data-astro-prefetch="hover"],a[data-astro-prefetch="viewport"]');
    if (a?.origin === location.origin) prefetch(a.href);
  }, { passive: true, signal });

  let themeTimer = 0;
  document.addEventListener('change', event => {
    if (reduce.matches || !(event.target instanceof Element) || !event.target.matches('[data-appearance]')) return;
    root.dataset.themeSwitch = '';
    clearTimeout(themeTimer);
    themeTimer = window.setTimeout(() => delete root.dataset.themeSwitch, 220);
  }, { capture: true, signal });
  signal.addEventListener('abort', () => {
    stop();
    clearTimeout(themeTimer);
    delete root.dataset.themeSwitch;
  }, { once: true });
}
