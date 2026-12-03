import { useMemo, useState } from 'react';
import { useInstrumentReady } from '../../lib/use-instrument-ready';
import { NANOREVIEW_SOC_ROWS, NANOREVIEW_SOC_SOURCE, type NanoReviewSocRow } from '../../lib/simulation/modules/nanoreview-soc-corpus';

const METRICS: { key: keyof Pick<NanoReviewSocRow, 'gb6Single' | 'gb6Multi' | 'antutu11'>; label: string }[] = [
  { key: 'gb6Single', label: 'Geekbench 6 single-core' },
  { key: 'gb6Multi', label: 'Geekbench 6 multi-core' },
  { key: 'antutu11', label: 'AnTuTu 11' },
];
const COLORS = ['var(--pf-brand)', 'var(--pf-secondary)', '#d97706'];
const vendorName = (vendor: string) => vendor === 'other' ? 'Xiaomi' : vendor;

export default function ChipCompare() {
  useInstrumentReady('ChipCompare');
  const chips = useMemo(() => [...NANOREVIEW_SOC_ROWS].sort((a, b) => b.antutu11 - a.antutu11), []);
  const [picked, setPicked] = useState<string[]>(() => ['Snapdragon 8 Elite Gen 6', 'A20 Pro', 'Exynos 2600'].filter(name => chips.some(chip => chip.soc === name)));
  const rows = picked.map(name => chips.find(chip => chip.soc === name)!).filter(Boolean);

  function choose(slot: number, name: string) {
    setPicked(current => { const next = [...current]; if (name) next[slot] = name; else next.splice(slot, 1); return next.filter(Boolean); });
  }

  return <section aria-label="Chip comparison">
    <p className="lab-note">Scores from the <a href={NANOREVIEW_SOC_SOURCE.url} rel="noopener">{NANOREVIEW_SOC_SOURCE.publisher} processor ranking</a>, accessed {NANOREVIEW_SOC_SOURCE.accessedDate}. Real phones can score lower when they run hot.</p>
    <div className="lab-fields">{[0, 1, 2].map(slot => <label key={slot}>Chip {slot + 1}
      <select value={picked[slot] ?? ''} onChange={event => choose(slot, event.currentTarget.value)} disabled={slot > picked.length}>
        <option value="">{slot === 0 ? 'Choose a chip' : 'None'}</option>
        {chips.map(chip => <option key={chip.soc} value={chip.soc} disabled={picked.includes(chip.soc) && picked[slot] !== chip.soc}>{vendorName(chip.vendor)} {chip.soc}</option>)}
      </select></label>)}
    </div>
    {rows.length > 0 && <div className="lab-card-grid">{METRICS.map(metric => {
      const max = Math.max(...chips.map(chip => chip[metric.key]));
      const leader = rows.reduce((best, row) => row[metric.key] > best[metric.key] ? row : best, rows[0]);
      return <article className="lab-panel" key={metric.key}>
        <p className="lab-kicker">{metric.label}</p>
        <h2>{rows.length > 1 ? `${leader.soc} leads` : leader.soc}</h2>
        <div className="pf-bars">{rows.map((row, index) => {
          const value = row[metric.key];
          const lead = rows.length > 1 && row !== leader ? ` · ${Math.round((1 - value / leader[metric.key]) * 100)}% behind` : '';
          return <div className="pf-bar" key={row.soc}>
            <span>{row.soc}</span>
            <div className="pf-bar-track"><div style={{ width: `${(value / max) * 100}%`, background: COLORS[index] }}/></div>
            <strong>{value.toLocaleString()}{lead}</strong>
          </div>;
        })}</div>
      </article>;
    })}</div>}
    <article className="lab-panel">
      <p className="lab-kicker">All {chips.length} chips · AnTuTu 11 order</p>
      <div className="pf-table-scroll"><table className="pf-bench-table">
        <thead><tr><th scope="col">Chip</th><th scope="col">Maker</th><th scope="col">GB6 single</th><th scope="col">GB6 multi</th><th scope="col">AnTuTu 11</th></tr></thead>
        <tbody>{chips.map(chip => <tr key={chip.soc}><td>{chip.soc}</td><td>{vendorName(chip.vendor)}</td><td>{chip.gb6Single.toLocaleString()}</td><td>{chip.gb6Multi.toLocaleString()}</td><td>{chip.antutu11.toLocaleString()}</td></tr>)}</tbody>
      </table></div>
    </article>
  </section>;
}
