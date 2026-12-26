import { useEffect, useRef, useState } from 'react';
import { heroProfile, heroQuality } from './quality';

type Chip = ReturnType<typeof import('./chipScene').createChip>;
type Playback = 'poster' | 'playing' | 'paused';

function observeChip(host: HTMLElement, setPlayback: (state: Playback) => void) {
  const hero = host.closest('.home-hero');
  const signals = hero?.querySelector('[data-signals]');
  let chip: Chip | undefined;
  let visible = false;
  let loading = false;
  let disposed = false;
  let paused = false;
  let needsResize = true;
  let frame = 0;
  let last = 0;
  let seconds = 0;
  let interval = 0;
  const canvas = document.createElement('canvas');

  function draw(now: number) {
    if (!chip) return;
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
        signals?.setAttribute('stroke-dashoffset', String(-(seconds * 10 % 100)));
      } catch {
        return dispose();
      }
      if (!canvas.isConnected) {
        host.append(canvas);
        setPlayback('playing');
      }
    }
    frame = requestAnimationFrame(draw);
  }

  // Delay both WebGL allocation and the Three.js chunk until the hero is in view.
  async function start() {
    loading = true;
    try {
      const gl = canvas.getContext('webgl2', { alpha: true, antialias: true, powerPreference: 'low-power' });
      if (!gl) return dispose();
      const device = navigator as Navigator & { deviceMemory?: number };
      const tier = heroQuality(device.hardwareConcurrency || 4, device.deviceMemory,
        gl.getParameter(gl.MAX_TEXTURE_SIZE), matchMedia('(pointer: coarse)').matches);
      const mark = new Image();
      mark.src = '/assets/phonefuturist-mark.svg';
      const [{ createChip }] = await Promise.all([import('./chipScene'), mark.decode()]);
      if (disposed) return;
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
    if (disposed || !visible || document.hidden || paused || document.readyState !== 'complete') return;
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
    chip?.dispose();
    setPlayback('poster');
  }

  return {
    dispose,
    toggle() {
      paused = !paused;
      setPlayback(paused ? 'paused' : 'playing');
      sync();
    },
  };
}

export default function HeroMotion() {
  const host = useRef<HTMLDivElement>(null);
  const controller = useRef<ReturnType<typeof observeChip> | null>(null);
  const [playback, setPlayback] = useState<Playback>('poster');

  useEffect(() => {
    const device = navigator as Navigator & { connection?: { saveData?: boolean } };
    if (device.connection?.saveData || !window.IntersectionObserver || !window.ResizeObserver) return;
    const motion = matchMedia('(prefers-reduced-motion: reduce)');
    function sync() {
      controller.current?.dispose();
      controller.current = !motion.matches && host.current ? observeChip(host.current, setPlayback) : null;
    }
    sync();
    motion.addEventListener('change', sync);
    return () => {
      motion.removeEventListener('change', sync);
      controller.current?.dispose();
    };
  }, []);

  const paused = playback === 'paused';
  return <>
    <div className="chip-canvas" ref={host} aria-hidden="true" />
    {playback !== 'poster' && (
      <button type="button" className="chip-control" aria-label={paused ? 'Play animation' : 'Pause animation'}
        onClick={() => controller.current?.toggle()}>
        <svg width="16" height="16" viewBox="0 0 16 16" fill="currentColor" aria-hidden="true">
          <path d={paused ? 'M4 2L14 8 4 14Z' : 'M4 2h3v12H4zm5 0h3v12H9z'} />
        </svg>
      </button>
    )}
  </>;
}
