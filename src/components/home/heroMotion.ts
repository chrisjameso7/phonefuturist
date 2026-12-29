import { labsFinish, progress, ramp, stops } from './choreography';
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
  const labs = home.querySelector<HTMLElement>('.nr-labs')!;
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
    const labsTop = labs.getBoundingClientRect().top + scrollY;
    const { middle, slot, finish, end } = labsFinish(labsTop, h, top);
    const anchors = stops(hero.offsetHeight, center(assembly) - middle, finish, end, assembly.clientHeight);
    chip!.resize(w, h, resolutionScale, limited);
    return { w, h, middle, anchors, assemblyHeight: assembly.clientHeight, labsTop, slot, parked: false,
      x: box.left + box.width / 2, y: center(poster), scale: box.width / 3.9 };
  }
  let layout: ReturnType<typeof measure>;

  function invalidate() {
    if (!needsResize && layout.parked && scrollY >= layout.labsTop && canvas.style.visibility === 'hidden') return;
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
      const { w, h, middle, anchors, assemblyHeight, labsTop, slot, x, y, scale } = layout;
      // Hold the completed phone still and let the black panel cover it.
      // Clip at its top edge even when the leaderboard is shorter than the phone.
      const parked = scroll >= anchors.finish;
      if (parked || canvas.style.clipPath) {
        const edge = labsTop - scroll;
        canvas.style.visibility = edge <= 0 ? 'hidden' : '';
        canvas.style.clipPath = parked ? `inset(0 0 ${Math.max(0, Math.min(h, h - edge))}px)` : '';
      }
      if (parked && layout.parked) return;
      layout.parked = parked;
      // Smooth small touch deltas, but track the hero exactly and snap to
      // restored scroll positions. Always render the final pose before sleeping.
      const gap = scroll - position;
      const smooth = mobile && !parked && dt > 0 && scroll > anchors.escape && Math.abs(gap) < h / 2;
      position = smooth ? scroll - gap * Math.exp(-Math.min(dt, 100) / 28) : scroll;
      if (Math.abs(position - scroll) < .2) position = scroll;
      const p = progress(Math.min(position, anchors.finish), anchors);
      // The glass illustration is the resting pose. Hand off to the 3D
      // stack as it leaves the banner, including on reverse scroll.
      const handoff = ramp(p, .09, .15);
      canvas.style.opacity = String(handoff);
      poster.style.opacity = String(1 - handoff);
      const release = ramp(p, .12, .28);
      const mix = (a: number, b: number, amount: number) => a + (b - a) * amount;
      const targetX = mix(x, w / 2, ramp(p, .22, .36));
      const expanded = Math.min(w / 4.45, (2 * (h - middle)) / 8.1, assemblyHeight / 8.1);
      const closed = Math.min(w / 4, slot / 6.8);
      const unit = mix(scale, mix(expanded, closed, ramp(p, .8, .925)), ramp(p, .2, .28));
      if (last) seconds += Math.min(now - last, 100) / 1000;
      // Scrolling past the parked frame isn't a sample for the GPU budget.
      last = parked ? 0 : now;
      // Stay beside the CTA until the bottom of the stack crosses the hero.
      const travel = mix(release, release * release, ramp(h / w, 1, 1.8));
      const safeX = Math.min(targetX, w - 2.1 * unit - 6);
      chip.render(seconds, p, safeX, mix(y - scroll, middle, travel), unit);
      if (!canvas.isConnected) host.append(canvas);
      // After release only changes to scroll, geometry or lighting need frames.
      if (p < .28 && !limited && (!mobile || now - lastSignal >= 1000 / 24)) {
        lastSignal = now;
        if (!mobile) traces?.setAttribute('transform', `translate(${2 * Math.sin(seconds * .51)} ${1.6 * Math.sin(seconds * 1.15)})`);
        signals?.setAttribute('stroke-dashoffset', String(-((seconds * 10 + 32 * release) % 100)));
      }
      consecutive = (handoff > 0 && p < .28) || position !== scroll;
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
      const tier = heroQuality(cores, device.deviceMemory, textureLimit, mobile, frameMs);
      if (tier === 'low') return dispose();
      const profile = heroProfile(tier);
      const [{ createChip }, sheet, die] = await Promise.all([
        import('./chipScene'), artwork(tier === 'high' ? '/assets/studio-phone-3072.webp' : '/assets/studio-phone-1024.webp'),
        artwork(profile.textureSize === 512 ? '/assets/signature-die-small.webp' : '/assets/signature-die.webp'),
      ]);
      if (disposed) return;
      if (document.hidden) {
        // A tab switch during the import must not start shader compilation.
        loading = false;
        return;
      }
      interval = 1000 / profile.fps;
      limited = tier === 'mobileLite';
      chip = createChip(gl, tier, sheet, die);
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
  for (const box of [host, hero, home, poster, assembly, labs, document.body]) resize.observe(box);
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
    window.removeEventListener('scroll', invalidate);
    window.removeEventListener('resize', remeasure);
    window.removeEventListener('pf:theme-change', invalidate);
    resize.disconnect();
    document.removeEventListener('visibilitychange', sync);
    canvas.removeEventListener('webglcontextlost', dispose);
    canvas.remove();
    poster.style.removeProperty('opacity');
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
    // Keep the assembly space in flow while replacing a desktop context on resize.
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
