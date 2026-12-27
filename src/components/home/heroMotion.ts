import { progress, ramp, stops } from './choreography';
import { deadline, heroProfile, heroQuality, resolutionController, scrollFrameGuard } from './quality';

type Chip = ReturnType<typeof import('./chipScene').createChip>;

async function artwork(src: string) {
  const image = new Image();
  image.src = src;
  await image.decode();
  return image;
}

function observeChip(host: HTMLElement, mobile: boolean) {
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
  let next = 0;
  let resolutionScale = 1;
  let consecutive = false;
  let limited = false;
  let position = 0;
  let lastScroll = 0;
  let lastSignal = 0;
  const overBudget = scrollFrameGuard();
  const resolution = resolutionController();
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
    chip!.resize(w, h, resolutionScale, limited);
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
    if (now + .5 < next) return invalidate();
    next = deadline(now, next, interval);
    try {
      // Reveal the scroll space and measure it in the same frame as the
      // first render. Failed starts and context loss leave only the hero.
      if (!canvas.isConnected) home.classList.add('signature-live');
      const scroll = scrollY;
      const dt = last ? now - last : 0;
      if (mobile && !limited && (consecutive || dt < 100) && scroll !== lastScroll && overBudget(dt)) {
        // Downgrade in place, keeping the same meshes, poses and scroll anchors.
        limited = true;
        interval = 1000 / heroProfile('mobileLite').fps;
        next = now + interval;
        home.classList.add('signature-limited');
        signals?.removeAttribute('stroke-dashoffset');
        if (!needsResize) chip.resize(layout.w, layout.h, 1, true);
      }
      lastScroll = scroll;
      if (!mobile && interval < 20 && last && !needsResize) {
        const adjusted = resolution(consecutive || now - last < 80 ? now - last : 0);
        if (adjusted !== resolutionScale) {
          resolutionScale = adjusted;
          chip.resize(layout.w, layout.h, resolutionScale);
        }
      }
      if (needsResize) {
        layout = measure();
        needsResize = false;
      }
      const { w, h, middle, endY, anchors, assemblyHeight, slot, x, y, scale } = layout;
      // Smooth small touch deltas, but track the hero exactly and snap to
      // restored scroll positions. Always render the final pose before sleeping.
      const gap = scroll - position;
      const smooth = mobile && dt > 0 && scroll > anchors.escape && Math.abs(gap) < h / 2;
      position = smooth ? scroll - gap * Math.exp(-Math.min(dt, 100) / 28) : scroll;
      if (Math.abs(position - scroll) < .2) position = scroll;
      const p = progress(position, anchors);
      const release = ramp(p, .12, .28);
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
      const targetX = mix(x, w / 2, ramp(p, .22, .36));
      const expanded = Math.min(w / 7.35, Math.min(assemblyHeight, 1.38 * (h - middle)) / 7.6);
      const closed = Math.min(w / 4, Math.max(visible, 100) / 6.8);
      const unit = mix(scale, mix(expanded, closed, ramp(p, .676, .78)), release);
      if (last) seconds += Math.min(now - last, 100) / 1000;
      last = now;
      // Stay beside the CTA until the bottom of the stack crosses the hero.
      const travel = mix(release, release * release, ramp(h / w, 1, 1.8));
      const safeX = Math.min(targetX, w - 2.1 * unit - 6);
      chip.render(seconds, p, safeX, mix(y - scroll, targetY, travel), unit);
      if (!canvas.isConnected) host.append(canvas);
      // After release only changes to scroll, geometry or lighting need frames.
      if (!limited && (!mobile || now - lastSignal >= 1000 / 24)) {
        lastSignal = now;
        if (p < .28) {
          if (!mobile) traces?.setAttribute('transform', `translate(${2 * Math.sin(seconds * .51)} ${1.6 * Math.sin(seconds * 1.15)})`);
          signals?.setAttribute('stroke-dashoffset', String(-((seconds * 10 + 32 * release) % 100)));
        } else if (p >= .32 && p <= .8) {
          assembly.style.setProperty('--pulse', String(-Math.round(840 * p)));
        }
      }
      consecutive = p < .28 || position !== scroll;
      if (consecutive) invalidate();
    } catch {
      dispose();
    }
  }

  // Probe an unattached context for five refresh intervals. A median avoids
  // rejecting a device because of one busy frame during page startup.
  const samples: number[] = [];
  let previous = 0;
  function probe(now: number) {
    if (disposed || !gl || document.hidden) return;
    if (gl.isContextLost()) return dispose();
    gl.clear(gl.COLOR_BUFFER_BIT);
    if (previous) samples.push(now - previous);
    previous = now;
    if (samples.length < 5) frame = requestAnimationFrame(probe);
    else void start(samples.sort((a, b) => a - b)[2]);
  }

  async function start(frameMs?: number) {
    loading = true;
    try {
      const device = navigator as Navigator & { deviceMemory?: number };
      const cores = device.hardwareConcurrency || 4;
      // Skip context allocation on constrained CPUs and memory budgets.
      const best = heroQuality(cores, device.deviceMemory, Infinity, mobile);
      if (best === 'low') return dispose();
      gl = canvas.getContext('webgl2', {
        alpha: true, antialias: !mobile && best !== 'lite',
        powerPreference: best === 'high' ? 'high-performance' : 'low-power',
      });
      if (!gl) return dispose();
      if (frameMs === undefined) {
        samples.length = 0;
        previous = 0;
        loading = false;
        frame = requestAnimationFrame(probe);
        return;
      }
      const textureLimit = gl.getParameter(gl.MAX_TEXTURE_SIZE);
      const floatTargets = !mobile && !!gl.getExtension('EXT_color_buffer_float');
      const tier = heroQuality(cores, device.deviceMemory, textureLimit, mobile, floatTargets, frameMs);
      if (tier === 'low') return dispose();
      const profile = heroProfile(tier);
      const [{ createChip }, mark, die, maps] = await Promise.all([
        import('./chipScene'), artwork('/assets/phonefuturist-mark.svg'),
        artwork(profile.textureSize === 512 ? '/assets/signature-die-small.webp' : '/assets/signature-die.webp'),
        tier === 'high' ? Promise.all([artwork('/assets/signature-satin.webp'), artwork('/assets/signature-board.webp')])
          .then(([satin, board]) => ({ satin, board })) : undefined,
      ]);
      if (disposed) return;
      if (document.hidden) {
        // A tab switch during the import must not start shader compilation.
        loading = false;
        return;
      }
      interval = 1000 / profile.fps;
      limited = tier === 'mobileLite';
      chip = createChip(gl, tier, mark, die, maps);
      home.classList.toggle('signature-mobile', mobile);
      home.classList.toggle('signature-limited', limited);
      home.classList.toggle('signature-economy', tier !== 'high');
      sync();
    } catch {
      // Keep the static frame if the WebGL context, artwork or module is unavailable.
      dispose();
    }
  }

  function sync() {
    cancelAnimationFrame(frame);
    last = next = 0;
    consecutive = false;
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
  // ResizeObserver follows the stable 100lvh stage, not address-bar scroll events.
  if (!mobile) window.addEventListener('resize', remeasure, { passive: true });
  window.addEventListener('pf:theme-change', invalidate);
  canvas.addEventListener('webglcontextlost', dispose);
  document.addEventListener('visibilitychange', sync);
  // The island can start while unrelated story images and ads are loading.
  sync();

  function dispose() {
    if (disposed) return;
    disposed = true;
    cancelAnimationFrame(frame);
    home.classList.remove('signature-live', 'signature-economy', 'signature-mobile', 'signature-limited');
    assembly.style.removeProperty('--pulse');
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
  const device = navigator as Navigator & { connection?: { saveData?: boolean }; userAgentData?: { mobile?: boolean } };
  if (device.connection?.saveData || !window.ResizeObserver) return;
  const motion = matchMedia('(prefers-reduced-motion: reduce)');
  // A tablet may report a fine primary pointer with a mouse attached.
  const constrained = matchMedia('(any-pointer: coarse), (pointer: coarse), (width < 1024px)');
  const handheld = navigator.maxTouchPoints > 0 || device.userAgentData?.mobile ||
    /Android|iPhone|iPad|iPod|Mobile/i.test(navigator.userAgent);
  let stop: (() => void) | undefined;
  const exit = () => {
    stop?.();
    stop = undefined;
  };
  const sync = () => {
    exit();
    if (!motion.matches && host.isConnected) stop = observeChip(host, handheld || constrained.matches);
  };
  function changeBudget() {
    // Keep the feed slots in flow while replacing a desktop context on resize.
    const live = host.closest('.nr-home.signature-live');
    sync();
    if (stop) live?.classList.add('signature-live');
  }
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
    constrained.removeEventListener('change', changeBudget);
    exit();
  }
  sync();
  window.addEventListener('pagehide', exit);
  window.addEventListener('pageshow', restore);
  document.addEventListener('astro:after-swap', afterSwap);
  motion.addEventListener('change', sync);
  if (!handheld) constrained.addEventListener('change', changeBudget);
  return cleanup;
}
