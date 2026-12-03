import { useEffect, useState } from 'react';
import { useInstrumentReady } from '../../lib/use-instrument-ready';
import {
  BENCHMARK_VERSION, CPU_WORKLOADS, EXPECTED_SIEVE_COUNT, cleanDeviceLabel, gpuScore, memoryScore, multiCoreScore,
  overallScore, platformFromUserAgent, singleCoreScore, workloadScore, type BenchmarkScores, type WorkloadResult,
} from '../../lib/labs/benchmark';
import { gpuInfo, runGpuBenchmark } from '../../lib/labs/benchmark-gpu';
import { deviceIdentity } from '../../lib/labs/device-info';

type LeaderRow = { device_label: string; platform: string; runs: number; single_core: number; multi_core: number; gpu: number | null; memory: number; overall: number };
type Run = { scores: BenchmarkScores; workloads: WorkloadResult[]; threads: number; gbps: number; gpuName: string | null };

function worker() {
  return new Worker(new URL('../../lib/labs/benchmark-worker.ts', import.meta.url), { type: 'module' });
}
function ask<T>(request: object): Promise<T> {
  return new Promise((resolve, reject) => {
    const w = worker();
    w.onmessage = event => { w.terminate(); event.data?.kind === 'error' ? reject(new Error(event.data.message)) : resolve(event.data as T); };
    w.onerror = () => { w.terminate(); reject(new Error('The benchmark worker stopped.')); };
    w.postMessage(request);
  });
}
const pause = () => new Promise(resolve => setTimeout(resolve, 400));

export default function BenchmarkLab() {
  useInstrumentReady('BenchmarkLab');
  const [status, setStatus] = useState<string | null>(null);
  const [running, setRunning] = useState(false);
  const [run, setRun] = useState<Run | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [label, setLabel] = useState('');
  const [leaders, setLeaders] = useState<LeaderRow[] | null>(null);
  const [submit, setSubmit] = useState<{ state: 'idle' | 'sending' | 'done' | 'signin' | 'error'; message?: string }>({ state: 'idle' });

  async function loadLeaders() {
    try {
      const response = await fetch('/api/labs/benchmarks?version=' + BENCHMARK_VERSION);
      if (response.ok) setLeaders((await response.json()).results ?? []);
      else setLeaders([]);
    } catch { setLeaders([]); }
  }
  useEffect(() => {
    void loadLeaders();
    void deviceIdentity().then(identity => setLabel(current => current || identity.model || identity.platform || ''));
  }, []);

  async function start() {
    setRunning(true); setError(null); setRun(null); setSubmit({ state: 'idle' });
    try {
      setStatus('CPU single-core · 1 of 4');
      const single = await ask<{ results: WorkloadResult[] }>({ kind: 'cpu', passes: 2 });
      if (single.results.find(r => r.id === 'sieve')?.checksum !== EXPECTED_SIEVE_COUNT) throw new Error('A workload returned the wrong answer, so this run was discarded.');
      await pause();

      const threads = Math.max(1, Math.min(navigator.hardwareConcurrency || 4, 16));
      setStatus(`CPU multi-core on ${threads} threads · 2 of 4`);
      const started = performance.now();
      await Promise.all(Array.from({ length: threads }, () => ask({ kind: 'cpu', passes: 1 })));
      const wall = performance.now() - started;
      await pause();

      setStatus('Memory bandwidth · 3 of 4');
      const memory = await ask<{ gbps: number }>({ kind: 'memory' });
      await pause();

      setStatus('GPU shaders · 4 of 4');
      await new Promise(resolve => requestAnimationFrame(resolve));
      const gpuMs = runGpuBenchmark();

      const base = {
        singleCore: singleCoreScore(single.results),
        multiCore: multiCoreScore(threads, wall),
        gpu: gpuMs === null ? null : gpuScore(gpuMs),
        memory: memoryScore(memory.gbps),
      };
      setRun({ scores: { ...base, overall: overallScore(base) }, workloads: single.results, threads, gbps: memory.gbps, gpuName: gpuInfo().renderer });
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'The benchmark could not finish.');
    } finally {
      setRunning(false); setStatus(null);
    }
  }

  async function post() {
    if (!run) return;
    const device = cleanDeviceLabel(label);
    if (device.length < 2) { setSubmit({ state: 'error', message: 'Enter your device name first.' }); return; }
    setSubmit({ state: 'sending' });
    try {
      const response = await fetch('/api/labs/benchmarks', {
        method: 'POST', headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ version: BENCHMARK_VERSION, device, platform: platformFromUserAgent(navigator.userAgent), scores: run.scores }),
      });
      if (response.status === 401) { setSubmit({ state: 'signin' }); return; }
      const body = await response.json().catch(() => ({}));
      if (!response.ok) { setSubmit({ state: 'error', message: body.error ?? 'Could not post this result.' }); return; }
      setSubmit({ state: 'done' });
      void loadLeaders();
    } catch { setSubmit({ state: 'error', message: 'Could not reach PhoneFuturist. Try again.' }); }
  }

  const metric = (name: string, value: number | null, detail: string) => (
    <div className="lab-metric-row"><span>{name}</span><strong>{value === null ? 'n/a' : value.toLocaleString()}</strong><span>{detail}</span></div>
  );

  return <section aria-label="PF Bench" className="pf-bench">
    <p className="lab-note">PF Bench runs in your browser. 1,000 points equals the reference device. Scores compare devices on this benchmark only and are not Geekbench or AnTuTu scores.</p>
    <article className="lab-panel">
      <p className="lab-kicker">{BENCHMARK_VERSION.replace('pf-bench-', 'PF Bench ')} · About 1 minute</p>
      <h2>{run ? run.scores.overall.toLocaleString() : running ? 'Running…' : 'Benchmark this device'}</h2>
      {!run && !running && <p>Close other apps and keep the screen on. Phones throttle when hot, so let yours cool between runs.</p>}
      {status && <p role="status" aria-live="polite">{status}</p>}
      {error && <p className="lab-warning" role="alert">{error}</p>}
      <div className="lab-action-row"><button type="button" onClick={start} disabled={running}>{running ? 'Running…' : run ? 'Run again' : 'Start benchmark'}</button></div>
    </article>

    {run && <>
      <article className="lab-panel">
        <p className="lab-kicker">Your scores</p>
        {metric('CPU single-core', run.scores.singleCore, 'One thread')}
        {metric('CPU multi-core', run.scores.multiCore, `${run.threads} threads`)}
        {metric('GPU', run.scores.gpu, run.gpuName ?? (run.scores.gpu === null ? 'WebGL 2 unavailable' : 'WebGL 2'))}
        {metric('Memory', run.scores.memory, run.gbps.toFixed(1) + ' GB/s copy')}
        <dl className="lab-breakdown">{run.workloads.map(result => {
          const meta = CPU_WORKLOADS.find(item => item.id === result.id)!;
          return <div key={result.id}><dt>{meta.label} · {meta.detail}</dt><dd>{workloadScore(result.id, result.ms).toLocaleString()} ({result.ms.toFixed(0)} ms)</dd></div>;
        })}</dl>
      </article>
      <article className="lab-panel">
        <p className="lab-kicker">Leaderboard</p>
        <h2>Post your result</h2>
        <div className="lab-fields lab-one">
          <label>Device name<input value={label} maxLength={80} onChange={event => setLabel(event.currentTarget.value)} placeholder="e.g. Galaxy S26 Ultra"/></label>
        </div>
        <div className="lab-action-row"><button type="button" onClick={post} disabled={submit.state === 'sending' || submit.state === 'done'}>{submit.state === 'done' ? 'Posted' : submit.state === 'sending' ? 'Posting…' : 'Post to leaderboard'}</button></div>
        {submit.state === 'signin' && <p><a href={'/login?next=' + encodeURIComponent('/labs/benchmark')}>Sign in</a> to post results. Your account stays private; only the device name and scores are shown.</p>}
        {submit.state === 'error' && <p className="lab-warning" role="alert">{submit.message}</p>}
      </article>
    </>}

    <article className="lab-panel">
      <p className="lab-kicker">Community results · median per device</p>
      <h2>Leaderboard</h2>
      {leaders === null ? <p>Loading…</p> : leaders.length === 0 ? <p>No results yet. Run the benchmark and be the first.</p> :
        <div className="pf-table-scroll"><table className="pf-bench-table">
          <thead><tr><th scope="col">#</th><th scope="col">Device</th><th scope="col">Overall</th><th scope="col">Single</th><th scope="col">Multi</th><th scope="col">GPU</th><th scope="col">Memory</th><th scope="col">Runs</th></tr></thead>
          <tbody>{leaders.map((row, index) => <tr key={row.device_label + index}>
            <td>{index + 1}</td><td>{row.device_label}</td><td><strong>{row.overall.toLocaleString()}</strong></td><td>{row.single_core.toLocaleString()}</td>
            <td>{row.multi_core.toLocaleString()}</td><td>{row.gpu === null ? 'n/a' : row.gpu.toLocaleString()}</td><td>{row.memory.toLocaleString()}</td><td>{row.runs}</td>
          </tr>)}</tbody>
        </table></div>}
    </article>
  </section>;
}
