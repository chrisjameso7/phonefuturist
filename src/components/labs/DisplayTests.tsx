import { useEffect, useRef, useState } from 'react';
import { useInstrumentReady } from '../../lib/use-instrument-ready';

type Test = { id: string; name: string; what: string; screens: string[] };

const TESTS: Test[] = [
  { id: 'pixels', name: 'Dead and stuck pixels', what: 'Look closely at each colour for dots that stay black, white or the wrong colour.', screens: ['#000000', '#ffffff', '#ff0000', '#00ff00', '#0000ff'] },
  { id: 'uniformity', name: 'Uniformity and tint', what: 'Look for patches, a green or pink tint, or darker corners. Best at full brightness in a dark room.', screens: ['#808080', '#404040', '#1a1a1a', '#e6e6e6'] },
  { id: 'black', name: 'Black crush', what: 'Count the squares you can tell apart from black. A good OLED shows all of them.', screens: ['steps-dark'] },
  { id: 'banding', name: 'Gradient banding', what: 'Smooth gradients should have no visible stripes or steps.', screens: ['linear-gradient(90deg,#000,#fff)', 'linear-gradient(90deg,#000,#f00)', 'linear-gradient(90deg,#000,#0f0)', 'linear-gradient(90deg,#000,#00f)'] },
  { id: 'motion', name: 'Motion and refresh rate', what: 'The moving bar should look sharp and smooth. Stutter or blur shows a lower refresh rate or slow pixels.', screens: ['motion'] },
];

const DARK_STEPS = Array.from({ length: 12 }, (_, i) => i);

export default function DisplayTests() {
  useInstrumentReady('DisplayTests');
  const [active, setActive] = useState<{ test: Test; index: number } | null>(null);
  const overlay = useRef<HTMLDivElement>(null);
  const bar = useRef<HTMLDivElement>(null);

  async function open(test: Test) {
    setActive({ test, index: 0 });
    try { await document.documentElement.requestFullscreen?.(); } catch { /* not allowed */ }
  }
  function close() {
    setActive(null);
    if (document.fullscreenElement) void document.exitFullscreen?.();
  }
  function next() {
    setActive(current => !current ? null : current.index + 1 < current.test.screens.length ? { ...current, index: current.index + 1 } : null);
  }
  useEffect(() => {
    if (!active && document.fullscreenElement) void document.exitFullscreen?.();
    if (active) overlay.current?.focus();
  }, [active]);
  useEffect(() => {
    if (active?.test.screens[active.index] !== 'motion') return;
    let frame = 0, x = 0, last = performance.now();
    const loop = (time: number) => {
      const width = window.innerWidth;
      x = (x + (time - last) * width / 1500) % width; last = time;
      if (bar.current) bar.current.style.transform = `translateX(${x}px)`;
      frame = requestAnimationFrame(loop);
    };
    frame = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(frame);
  }, [active]);

  const screen = active ? active.test.screens[active.index] : null;
  return <section aria-label="Display tests">
    <p className="lab-note">Turn brightness up and wipe the screen first. Tap anywhere to go to the next screen; press Escape or tap the last screen to finish.</p>
    <div className="lab-card-grid">{TESTS.map(test => <article className="lab-panel" key={test.id}>
      <p className="lab-kicker">{test.screens.length} screen{test.screens.length > 1 ? 's' : ''}</p>
      <h2>{test.name}</h2><p>{test.what}</p>
      <div className="lab-action-row"><button type="button" onClick={() => open(test)}>Start test</button></div>
    </article>)}
      <article className="lab-panel">
        <p className="lab-kicker">Use your camera</p>
        <h2>PWM flicker check</h2>
        <p>Set brightness to about 30%, open your other phone's camera (or this one's, pointed at a monitor) and look at the screen through it. Dark bands rolling across the image mean the display dims with PWM flicker. Faster bands and thinner lines mean a higher PWM frequency.</p>
        <p><a href="/labs/display">Compare PWM waveforms in the Display PWM lab ↗</a></p>
      </article>
    </div>
    {active && screen && <div ref={overlay} className="pf-display-overlay" tabIndex={-1} role="dialog" aria-label={`${active.test.name}, screen ${active.index + 1} of ${active.test.screens.length}`}
      onClick={next} onKeyDown={event => { if (event.key === 'Escape') close(); else if (event.key === ' ' || event.key === 'Enter' || event.key === 'ArrowRight') next(); }}
      style={{ background: screen.startsWith('#') ? screen : screen.startsWith('linear') ? screen : '#000' }}>
      {screen === 'steps-dark' && <div className="pf-dark-steps">{DARK_STEPS.map(step => <span key={step} style={{ background: `rgb(${step},${step},${step})` }}>{step}</span>)}</div>}
      {screen === 'motion' && <div className="pf-motion-track"><div ref={bar} className="pf-motion-bar"/></div>}
      <span className="pf-display-hint">{active.index + 1} / {active.test.screens.length}</span>
    </div>}
  </section>;
}
