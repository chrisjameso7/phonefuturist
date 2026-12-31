/**
 * Motion for the PF Labs home page. Scroll position drives pinned scenes; nothing plays on a timer,
 * so the reader is always the one moving it. CSS holds the still version for reduced motion.
 */
const clamp = (x: number) => Math.min(1, Math.max(0, x));
/** Progress of `p` through one part of a scene. */
export const part = (p: number, from: number, to: number) => clamp((p - from) / (to - from));
const ease = (x: number) => 1 - (1 - x) ** 3;

/** What the frame counter shows at scene progress `p`: first the setting, then the real recording. */
export function countAt(p: number): { second: boolean; lit: number; text: string } {
  const second = p >= 0.4;
  if (!second) { const f = part(p, 0.03, 0.3); return { second, lit: Math.round(f * 30), text: String(Math.round(f * 30)) }; }
  const f = part(p, 0.44, 0.8);
  return { second, lit: Math.round(f * 30), text: (30 - 7.1 * ease(f)).toFixed(1) };
}

/**
 * Chapter `i` of `n` at progress `p`: `screen` slides over the one before it, and `o` and `y` move the words.
 * One chapter's words are gone before the next arrive, so they never overlap.
 */
export function chapterAt(p: number, i: number, n: number) {
  const at = p * n - i, first = i === 0, last = i === n - 1;
  const come = first ? 1 : part(at, 0, 0.16), go = last ? 0 : part(at, 0.8, 0.94);
  return { screen: first ? 1 : ease(part(at, -0.16, 0.12)), o: come * (1 - go), y: 1 - come - go };
}

const all = (q: string, from: ParentNode = document) => [...from.querySelectorAll<HTMLElement>(q)];

export function start() {
  liveCounter();
  // The same condition the styles use. A phone loaded sideways starts moving once it is turned upright.
  const able = matchMedia('(prefers-reduced-motion:no-preference) and (scripting:enabled) and (min-height:480px)');
  let session: AbortController | undefined;
  const update = () => {
    session?.abort();
    if (!able.matches) return;
    session = new AbortController();
    move(session.signal);
  };
  able.addEventListener('change', update);
  update();
}

function move(signal: AbortSignal) {
  const root = document.documentElement;
  root.classList.add('motion');

  const nav = navigator as Navigator & { deviceMemory?: number; connection?: { saveData?: boolean } };
  if ((nav.deviceMemory ?? 8) < 4 || nav.connection?.saveData) root.classList.add('lite');

  // Things that rise into place once, and numbers that count up when they do.
  const seen = new IntersectionObserver(entries => {
    for (const e of entries) if (e.isIntersecting) {
      seen.unobserve(e.target); e.target.classList.add('in');
      for (const n of all('[data-to]', e.target)) countUp(n, Number(n.dataset.to), signal);
    }
  }, { rootMargin: '0px 0px -12% 0px' });
  all('[data-rise]').forEach(e => seen.observe(e));

  const light = document.querySelector<HTMLElement>('[data-light]');
  const words = light ? (light.children.length ? all('b', light) : split(light)) : [];

  type Scene = { el: HTMLElement; now: number; draw: (p: number) => void };
  const scenes: Scene[] = [];
  const add = (q: string, draw: (el: HTMLElement) => (p: number) => void) => {
    const el = document.querySelector<HTMLElement>(q);
    if (el) scenes.push({ el, now: -1, draw: draw(el) });
  };
  const set = (el: HTMLElement, name: string, v: number) => el.style.setProperty('--' + name, v.toFixed(4));

  add('[data-scene=hero]', el => p => {
    set(el, 'out', part(p, 0.02, 0.24)); set(el, 'in', ease(part(p, 0, 0.45)));
    set(el, 'one', part(p, 0.42, 0.52)); set(el, 'swap', ease(part(p, 0.6, 0.8))); set(el, 'two', part(p, 0.72, 0.84));
  });
  add('[data-scene=counted]', el => {
    const n = el.querySelector<HTMLElement>('[data-n]')!, what = el.querySelector<HTMLElement>('[data-what]')!, frames = all('.frames i', el);
    let shown = '';
    return p => {
      set(el, 'end', part(p, 0.82, 0.9));
      const c = countAt(p), key = `${c.second}${c.lit}${c.text}`;
      if (key === shown) return;
      shown = key;
      el.classList.toggle('second', c.second);
      n.textContent = c.text; what.textContent = c.second ? 'What it really recorded' : 'We set a phone to record';
      frames.forEach((f, i) => f.classList.toggle('lit', i < c.lit));
    };
  });
  add('.tour .run', el => {
    const chapters = all('.chapter', el), dots = all('.dots i', el);
    return p => chapters.forEach((c, i) => {
      const s = chapterAt(p, i, chapters.length);
      c.classList.toggle('on', s.screen > 0); set(c, 'in', s.screen); set(c, 'o', s.o); set(c, 'y', s.y);
      dots[i]?.classList.toggle('on', i === Math.min(chapters.length - 1, Math.floor(p * chapters.length)));
    });
  });

  // Read geometry on resize only. One scroll offset drives all pinned scenes.
  const bounds = (el: HTMLElement) => {
    const box = el.getBoundingClientRect();
    return { start: box.top + scrollY, height: box.height };
  };
  let h = 0, boxes: ReturnType<typeof bounds>[] = [], textBox: ReturnType<typeof bounds> | undefined;
  let visibleWords = -1;

  // Each frame eases towards where the page is, so a mouse wheel moves as smoothly as a finger.
  let pending = 0, last = 0, slow = 0, counted = 0;
  const frame = (t: number) => {
    const gap = t - last; last = t;
    // A phone that can't keep up gets the lighter version for the rest of the visit.
    if (gap < 200 && counted < 90) { counted++; if (gap > 30) slow++; if (counted === 90 && slow > 30) root.classList.add('lite'); }
    let moving = false;
    const y = scrollY;
    for (const [i, s] of scenes.entries()) {
      const { start, height } = boxes[i];
      const top = start - y;
      if (top + height < -h || top > h * 2) continue;
      const goal = clamp(-top / Math.max(1, height - h));
      const next = s.now < 0 || Math.abs(goal - s.now) < 0.0006 ? goal : s.now + (goal - s.now) * 0.2;
      if (next !== s.now) { s.now = next; s.draw(next); }
      if (next !== goal) moving = true;
    }
    if (textBox && words.length) {
      const on = Math.round(clamp((h * .82 - textBox.start + y) / (textBox.height + h * .3)) * words.length);
      if (on !== visibleWords) {
        words.forEach((w, i) => w.classList.toggle('on', i < on));
        visibleWords = on;
      }
    }
    pending = moving ? requestAnimationFrame(frame) : 0;
  };
  const kick = () => {
    if (pending) return;
    last = performance.now();
    pending = requestAnimationFrame(frame);
  };
  const measure = () => {
    h = innerHeight;
    boxes = scenes.map(s => bounds(s.el));
    textBox = light ? bounds(light) : undefined;
    kick();
  };
  const layout = new ResizeObserver(measure);
  layout.observe(document.body);
  scenes.forEach(s => layout.observe(s.el));
  addEventListener('scroll', kick, { passive: true, signal });
  addEventListener('resize', measure, { signal });
  addEventListener('pageshow', measure, { signal });
  signal.addEventListener('abort', () => {
    cancelAnimationFrame(pending);
    seen.disconnect();
    layout.disconnect();
    root.classList.remove('motion');
  }, { once: true });
  measure();
}

function split(el: HTMLElement) {
  const text = el.textContent!.trim();
  el.textContent = '';
  return text.split(/\s+/).map(word => {
    const b = document.createElement('b');
    b.textContent = word; el.append(b, ' ');
    return b;
  });
}

function countUp(el: HTMLElement, to: number, signal: AbortSignal) {
  const began = performance.now();
  const step = (t: number) => {
    const k = signal.aborted ? 1 : clamp((t - began) / 1100);
    el.textContent = String(Math.round(ease(k) * to));
    if (k < 1) requestAnimationFrame(step);
  };
  requestAnimationFrame(step);
}

/** Counts the frames this screen really draws, a second at a time, while the section is in view. */
function liveCounter() {
  const box = document.querySelector<HTMLElement>('[data-live]'), out = box?.querySelector<HTMLElement>('[data-hz]');
  if (!box || !out) return;
  box.hidden = false;
  let id = 0;
  new IntersectionObserver(([e]) => {
    cancelAnimationFrame(id); id = 0;
    if (!e.isIntersecting) return;
    let began = 0, n = 0;
    const tick = (t: number) => {
      if (!began) began = t; else n++;
      if (t - began >= 1000) { out.textContent = String(Math.round(n * 1000 / (t - began))); began = t; n = 0; }
      id = requestAnimationFrame(tick);
    };
    id = requestAnimationFrame(tick);
  }).observe(box);
}
