import { progress, ramp, stops } from './choreography';
import { heroProfile, heroQuality } from './quality';

type Chip = ReturnType<typeof import('./chipScene').createChip>;

function observeChip(host: HTMLElement) {
  const home = host.closest<HTMLElement>('.nr-home')!;
  const hero = home.querySelector<HTMLElement>('.home-hero')!;
  const poster = hero.querySelector('img')!;
  const assembly = home.querySelector<HTMLElement>('.signature-window')!;
  const finish = home.querySelector<HTMLElement>('.signature-end')!;
  const signals = hero.querySelector('[data-signals]');
  const traces = hero.querySelector('[data-traces]');
  let gl: WebGL2RenderingContext | null = null;
  let chip: Chip | undefined;
  let loading = false;
  let disposed = false;
  let needsResize = true;
  let frame = 0;
  let last = 0;
  let seconds = 0;
  let interval = 0;
  const canvas = document.createElement('canvas');

  function measure() {
    const w = host.clientWidth, h = host.clientHeight;
    const box = poster.getBoundingClientRect();
    const center = (el: HTMLElement) => el.getBoundingClientRect().top + scrollY + el.offsetHeight / 2;
    const top = (document.querySelector('.nr-sections')?.clientHeight ?? 0)
      + (document.querySelector('.nr-masthead')?.clientHeight ?? 0) + 12;
    const middle = (h + top) / 2;
    const boardY = center(assembly), endY = center(finish);
    const anchors = stops(hero.offsetHeight, boardY - middle, endY - middle,
      document.documentElement.scrollHeight - document.documentElement.clientHeight, assembly.clientHeight);
    chip!.resize(w, h);
    return { w, h, middle, endY, anchors, assemblyHeight: assembly.clientHeight, slot: finish.clientHeight,
      x: box.left + box.width / 2, y: center(poster), scale: box.width / 7.2 };
  }
  let layout: ReturnType<typeof measure>;

  function invalidate() {
    if (!frame && chip && !disposed && !document.hidden) frame = requestAnimationFrame(draw);
  }

  function draw(now: number) {
    frame = 0;
    if (!chip || disposed || document.hidden) return;
    if (last && now - last < interval - 1) return invalidate();
    try {
      // Reveal the scroll space and measure it in the same frame as the
      // first render. Failed starts and context loss leave only the hero.
      if (!canvas.isConnected) home.classList.add('signature-live');
      if (needsResize) {
        layout = measure();
        needsResize = false;
      }
      const { w, h, middle, endY, anchors, assemblyHeight, slot, x, y, scale } = layout;
      const scroll = scrollY;
      const p = progress(scroll, anchors);
      const release = ramp(p, .15, .3);
      const mix = (a: number, b: number, amount: number) => a + (b - a) * amount;
      // Gently follow the openings in the feed as they pass the reading area.
      const track = (anchor: number) => {
        const d = anchor - scroll - middle;
        return d * Math.exp(-((d / (.55 * h)) ** 2));
      };
      // Settle into the visible part of the last slot above the footer, even
      // on short screens where the footer can fill the entire viewport.
      const remaining = endY - scroll + slot / 2;
      const visible = Math.max(0, Math.min(remaining, slot));
      const targetY = endY - scroll < middle
        ? remaining - visible / 2
        : middle + track(endY);
      const targetX = mix(x, w / 2, ramp(p, .24, .405));
      const expanded = Math.min(w / 7.35, Math.min(assemblyHeight, 1.38 * (h - middle)) / 7.6);
      const closed = Math.min(w / 4, Math.max(visible, 100) / 6.8);
      const unit = mix(scale, mix(expanded, closed, ramp(p, .62, .75)), release);
      if (last) seconds += Math.min(now - last, 100) / 1000;
      last = now;
      // Stay beside the CTA until the bottom of the stack crosses the hero.
      const travel = mix(release, release * release, ramp(h / w, 1, 1.8));
      const safeX = Math.min(targetX, w - 2.1 * unit - 6);
      chip.render(seconds, p, safeX, mix(y - scroll, targetY, travel), unit);
      if (!canvas.isConnected) host.append(canvas);
      // After release only changes to scroll, geometry or lighting need frames.
      if (p < .30) {
        traces?.setAttribute('transform', `translate(${2 * Math.sin(seconds * .51)} ${1.6 * Math.sin(seconds * 1.15)})`);
        signals?.setAttribute('stroke-dashoffset', String(-(seconds * 10 % 100)));
        invalidate();
      }
    } catch {
      dispose();
    }
  }

  async function start() {
    loading = true;
    try {
      const device = navigator as Navigator & { deviceMemory?: number };
      const cores = device.hardwareConcurrency || 4;
      const touch = matchMedia('(pointer: coarse)').matches;
      // Skip context allocation on constrained CPUs and memory budgets.
      const best = heroQuality(cores, device.deviceMemory, Infinity, touch);
      if (best === 'low') return dispose();
      gl = canvas.getContext('webgl2', {
        alpha: true, antialias: best !== 'lite',
        powerPreference: best === 'high' ? 'high-performance' : 'low-power',
      });
      if (!gl) return dispose();
      const textureLimit = gl.getParameter(gl.MAX_TEXTURE_SIZE);
      const tier = heroQuality(cores, device.deviceMemory, textureLimit, touch, !!gl.getExtension('EXT_color_buffer_float'));
      if (tier === 'low') return dispose();
      const mark = new Image();
      mark.src = '/assets/phonefuturist-mark.svg';
      const [{ createChip }] = await Promise.all([import('./chipScene'), mark.decode()]);
      if (disposed) return;
      if (document.hidden) {
        // A tab switch during the import must not start shader compilation.
        loading = false;
        return;
      }
      interval = 1000 / heroProfile(tier).fps;
      chip = createChip(gl, tier, mark);
      sync();
    } catch {
      // Keep the static frame if the WebGL context, artwork or module is unavailable.
      dispose();
    }
  }

  function sync() {
    cancelAnimationFrame(frame);
    last = 0;
    if (disposed || document.hidden) return;
    if (chip) frame = requestAnimationFrame(draw);
    else if (!loading) frame = requestAnimationFrame(() => void start());
  }

  const remeasure = () => {
    needsResize = true;
    invalidate();
  };
  const resize = new ResizeObserver(remeasure);
  for (const box of [host, hero, home, poster, document.body]) resize.observe(box);
  window.addEventListener('scroll', invalidate, { passive: true });
  window.addEventListener('resize', remeasure, { passive: true });
  window.addEventListener('pf:theme-change', invalidate);
  canvas.addEventListener('webglcontextlost', dispose);
  document.addEventListener('visibilitychange', sync);
  // The island can start while unrelated story images and ads are loading.
  sync();

  function dispose() {
    if (disposed) return;
    disposed = true;
    cancelAnimationFrame(frame);
    home.classList.remove('signature-live');
    window.removeEventListener('scroll', invalidate);
    window.removeEventListener('resize', remeasure);
    window.removeEventListener('pf:theme-change', invalidate);
    resize.disconnect();
    document.removeEventListener('visibilitychange', sync);
    canvas.removeEventListener('webglcontextlost', dispose);
    canvas.remove();
    signals?.removeAttribute('stroke-dashoffset');
    traces?.removeAttribute('transform');
    chip?.dispose();
    if (gl && !gl.isContextLost()) gl.getExtension('WEBGL_lose_context')?.loseContext();
    gl = null;
  }

  return dispose;
}

export function mount(host: HTMLElement) {
  const device = navigator as Navigator & { connection?: { saveData?: boolean } };
  if (device.connection?.saveData || !window.ResizeObserver) return;
  const motion = matchMedia('(prefers-reduced-motion: reduce)');
  let stop: (() => void) | undefined;
  const exit = () => {
    stop?.();
    stop = undefined;
  };
  const sync = () => {
    exit();
    if (!motion.matches && host.isConnected) stop = observeChip(host);
  };
  const restore = (event: PageTransitionEvent) => {
    if (event.persisted) sync();
  };
  function afterSwap() {
    if (!host.isConnected) cleanup();
  }
  function cleanup() {
    window.removeEventListener('pagehide', exit);
    window.removeEventListener('pageshow', restore);
    document.removeEventListener('astro:after-swap', afterSwap);
    motion.removeEventListener('change', sync);
    exit();
  }
  sync();
  window.addEventListener('pagehide', exit);
  window.addEventListener('pageshow', restore);
  document.addEventListener('astro:after-swap', afterSwap);
  motion.addEventListener('change', sync);
  return cleanup;
}
