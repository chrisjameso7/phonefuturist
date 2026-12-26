import { useEffect, useRef } from 'react';
import { heroProfile, heroQuality } from './quality';

type Chip = ReturnType<typeof import('./chipScene').createChip>;

function observeChip(host: HTMLElement) {
  const hero = host.closest('.home-hero');
  const signals = hero?.querySelector('[data-signals]');
  const traces = hero?.querySelector('[data-traces]');
  let gl: WebGL2RenderingContext | null = null;
  let chip: Chip | undefined;
  let visible = false;
  let loading = false;
  let disposed = false;
  let needsResize = true;
  let frame = 0;
  let last = 0;
  let seconds = 0;
  let interval = 0;
  const canvas = document.createElement('canvas');

  function draw(now: number) {
    if (!chip || disposed) return;
    if (!last || now - last >= interval - 1) {
      if (needsResize) {
        chip.resize(host.clientWidth);
        needsResize = false;
      }
      if (last) seconds += Math.min(now - last, 100) / 1000;
      last = now;
      try {
        chip.render(seconds);
        // Advance all traces once per rendered frame, sharing the chip's clock and FPS cap.
        traces?.setAttribute('transform', `translate(${2 * Math.sin(seconds * .51)} ${1.6 * Math.sin(seconds * 1.15)})`);
        signals?.setAttribute('stroke-dashoffset', String(-(seconds * 10 % 100)));
      } catch {
        return dispose();
      }
      if (!canvas.isConnected) host.append(canvas);
    }
    frame = requestAnimationFrame(draw);
  }

  // Delay both WebGL allocation and the Three.js chunk until the hero is in view.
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
        alpha: true, antialias: true, powerPreference: best === 'high' ? 'high-performance' : 'low-power',
      });
      if (!gl) return dispose();
      const textureLimit = gl.getParameter(gl.MAX_TEXTURE_SIZE);
      const tier = heroQuality(cores, device.deviceMemory, textureLimit, touch, !!gl.getExtension('EXT_color_buffer_float'));
      if (tier === 'low') return dispose();
      const mark = new Image();
      mark.src = '/assets/phonefuturist-mark.svg';
      const [{ createChip }] = await Promise.all([import('./chipScene'), mark.decode()]);
      if (disposed) return;
      if (!visible || document.hidden) {
        // A scroll or tab switch during the import must not start shader compilation.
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
    if (disposed || !visible || document.hidden || document.readyState !== 'complete') return;
    if (chip) frame = requestAnimationFrame(draw);
    else if (!loading) frame = requestAnimationFrame(() => void start());
  }

  const view = new IntersectionObserver(([entry]) => {
    visible = entry.isIntersecting;
    sync();
  });
  const resize = new ResizeObserver(() => { needsResize = true; });
  view.observe(hero ?? host);
  resize.observe(host);
  canvas.addEventListener('webglcontextlost', dispose);
  window.addEventListener('load', sync);
  document.addEventListener('visibilitychange', sync);

  function dispose() {
    if (disposed) return;
    disposed = true;
    cancelAnimationFrame(frame);
    view.disconnect();
    resize.disconnect();
    window.removeEventListener('load', sync);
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

export default function HeroMotion() {
  const host = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const device = navigator as Navigator & { connection?: { saveData?: boolean } };
    const element = host.current;
    if (!element || device.connection?.saveData || !window.IntersectionObserver || !window.ResizeObserver) return;
    const motion = matchMedia('(prefers-reduced-motion: reduce)');
    let dispose: (() => void) | undefined;
    const sync = () => {
      dispose?.();
      dispose = motion.matches ? undefined : observeChip(element);
    };
    // Release WebGL even when history keeps this document in the back/forward cache.
    const stop = () => {
      dispose?.();
      dispose = undefined;
    };
    const restore = (event: PageTransitionEvent) => {
      if (event.persisted) sync();
    };
    sync();
    window.addEventListener('pagehide', stop);
    window.addEventListener('pageshow', restore);
    motion.addEventListener('change', sync);
    return () => {
      window.removeEventListener('pagehide', stop);
      window.removeEventListener('pageshow', restore);
      motion.removeEventListener('change', sync);
      stop();
    };
  }, []);

  return <div className="chip-canvas" ref={host} aria-hidden="true" />;
}
