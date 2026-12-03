import { useEffect, useRef, useState, type PointerEvent as ReactPointerEvent } from 'react';
import { useInstrumentReady } from '../../lib/use-instrument-ready';
import { inspectDevice, measureRefreshRate, type InspectorGroup } from '../../lib/labs/device-info';

type TouchStats = { rate: number; samples: number } | null;

export default function DeviceInspector() {
  useInstrumentReady('DeviceInspector');
  const [groups, setGroups] = useState<InspectorGroup[] | null>(null);
  const [refresh, setRefresh] = useState<number | null>(null);
  const [touch, setTouch] = useState<TouchStats>(null);
  const [copied, setCopied] = useState(false);
  const samples = useRef<number[]>([]);

  useEffect(() => { void inspectDevice(null).then(setGroups); void measureRefreshRate().then(setRefresh); }, []);
  useEffect(() => { if (refresh) void inspectDevice(refresh).then(setGroups); }, [refresh]);

  function onMove(event: ReactPointerEvent<HTMLDivElement>) {
    const native = event.nativeEvent as PointerEvent & { getCoalescedEvents?: () => PointerEvent[] };
    const events = native.getCoalescedEvents?.() ?? [native];
    for (const item of events) samples.current.push(item.timeStamp);
    const list = samples.current;
    if (list.length > 400) list.splice(0, list.length - 400);
    if (list.length > 40) {
      const gaps = list.slice(1).map((value, index) => value - list[index]).filter(gap => gap > 0.2 && gap < 50).sort((a, b) => a - b);
      if (gaps.length > 20) setTouch({ rate: Math.round(1000 / gaps[Math.floor(gaps.length / 2)]), samples: list.length });
    }
  }

  async function copy() {
    if (!groups) return;
    const text = groups.map(group => `${group.title}\n` + group.rows.map(row => `  ${row.label}: ${row.value}`).join('\n')).join('\n\n') +
      (touch ? `\n\nTouch\n  Sampling rate: ${touch.rate} Hz` : '') + '\n\nInspected with PhoneFuturist Labs · phonefuturist.com/labs/inspector';
    try { await navigator.clipboard.writeText(text); setCopied(true); setTimeout(() => setCopied(false), 2000); } catch { /* blocked */ }
  }

  return <section aria-label="Device inspector">
    <p className="lab-note">Everything here is read by your browser on this device and never leaves it. Some browsers hide details such as the model or RAM for privacy.</p>
    <div className="lab-action-row"><button type="button" onClick={copy} disabled={!groups}>{copied ? 'Copied' : 'Copy report'}</button></div>
    <article className="lab-panel">
      <p className="lab-kicker">Touch</p>
      <h2>{touch ? `${touch.rate} Hz touch sampling` : 'Draw here to measure touch sampling'}</h2>
      <div className="pf-touch-pad" onPointerMove={onMove} onPointerDown={() => { samples.current = []; }} role="application" aria-label="Touch sampling test area">
        <span>Move your finger around quickly for 2 seconds</span>
      </div>
      <p className="lab-note">Measured from the touch events your browser delivers. Browsers can batch events, so this can read lower than the panel's rated sampling rate.</p>
    </article>
    {groups === null ? <p>Reading your device…</p> : <div className="lab-card-grid">
      {groups.map(group => <article className="lab-panel" key={group.title}>
        <p className="lab-kicker">{group.title}</p>
        <dl className="lab-breakdown">{group.rows.map(row => <div key={row.label}><dt>{row.label}</dt><dd>{row.value}</dd></div>)}</dl>
      </article>)}
    </div>}
  </section>;
}
