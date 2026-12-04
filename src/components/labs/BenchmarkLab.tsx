import { useEffect, useState } from 'react';
import { useInstrumentReady } from '../../lib/use-instrument-ready';
import {
  BENCHMARK_NAME, BENCHMARK_VERSION, CPU_WORKLOADS, MEMORY_TEST_MB, checksumsValid, cleanDeviceLabel, formFactorFromUserAgent, gpuScore,
  memoryBandwidthGbps, memoryScore, multiCoreScore, overallScore, platformFromUserAgent, singleCoreScore, workloadScore,
  type BenchmarkScores, type FormFactor, type WorkloadResult,
} from '../../lib/labs/benchmark';
import { runGpuBenchmark } from '../../lib/labs/benchmark-gpu';
import { deviceIdentity, type DeviceIdentity } from '../../lib/labs/device-info';

type LeaderRow = { device_label: string; model_code: string | null; runs: number; single_core: number; multi_core: number; gpu: number | null; memory: number; overall: number };
type Run = { scores: BenchmarkScores; workloads: WorkloadResult[]; threads: number; gbps: number; gflops: number | null; gpuLabel: string };

const BOARDS: { id: FormFactor; label: string }[] = [{ id: 'phone', label: 'Phones' }, { id: 'tablet', label: 'Tablets' }, { id: 'desktop', label: 'Computers' }];

function worker() {
  return new Worker(new URL('../../lib/labs/benchmark-worker.ts', import.meta.url), { type: 'module' });
}
function ask<T>(request: object): Promise<T> {
  return new Promise((resolve, reject) => {
    const w = worker();
    w.onmessage = event => { w.terminate(); if (event.data?.kind === 'error') reject(new Error(event.data.message)); else resolve(event.data as T); };
    w.onerror = () => { w.terminate(); reject(new Error('The benchmark engine stopped.')); };
    w.postMessage(request);
  });
}
const pause = (ms = 500) => new Promise(resolve => setTimeout(resolve, ms));

function defaultLabel(identity: DeviceIdentity) {
  if (identity.model) return identity.model;
  return [identity.platform, identity.browser?.split(' ')[0]].filter(Boolean).join(' · ');
}

export default function BenchmarkLab() {
  useInstrumentReady('BenchmarkLab');
  const [status, setStatus] = useState<string | null>(null);
  const [running, setRunning] = useState(false);
  const [run, setRun] = useState<Run | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [identity, setIdentity] = useState<DeviceIdentity | null>(null);
  const [label, setLabel] = useState('');
  const [board, setBoard] = useState<FormFactor>('phone');
  const [leaders, setLeaders] = useState<LeaderRow[] | null>(null);
  const [submit, setSubmit] = useState<{ state: 'idle' | 'sending' | 'done' | 'signin' | 'error'; message?: string }>({ state: 'idle' });

  const formFactor = identity ? formFactorFromUserAgent(navigator.userAgent, identity.mobile) : 'phone';

  async function loadLeaders(form: FormFactor) {
    setLeaders(null);
    try {
      const response = await fetch(`/api/labs/benchmarks?version=${BENCHMARK_VERSION}&form=${form}`);
      setLeaders(response.ok ? (await response.json()).results ?? [] : []);
    } catch { setLeaders([]); }
  }
  useEffect(() => {
    void deviceIdentity().then(found => {
      setIdentity(found);
      setLabel(current => current || defaultLabel(found));
      setBoard(formFactorFromUserAgent(navigator.userAgent, found.mobile));
    });
  }, []);
  useEffect(() => { void loadLeaders(board); }, [board]);

  async function start() {
    setRunning(true); setError(null); setRun(null); setSubmit({ state: 'idle' });
    try {
      setStatus('CPU single-core · 1 of 4');
      const single = await ask<{ results: WorkloadResult[] }>({ kind: 'cpu', passes: 2 });
      if (!checksumsValid(single.results)) throw new Error('A test returned the wrong answer, so this run was discarded.');
      await pause();

      const threads = Math.max(1, Math.min(navigator.hardwareConcurrency || 4, 16));
      setStatus(`CPU multi-core on ${threads} threads · 2 of 4`);
      const started = performance.now();
      const multi = await Promise.all(Array.from({ length: threads }, () => ask<{ results: WorkloadResult[] }>({ kind: 'cpu', passes: 1 })));
      const wall = performance.now() - started;
      if (!multi.every(item => checksumsValid(item.results))) throw new Error('A test returned the wrong answer, so this run was discarded.');
      await pause();

      setStatus('Memory bandwidth · 3 of 4');
      const memory = await ask<{ bestMs: number }>({ kind: 'memory' });
      const gbps = memoryBandwidthGbps(MEMORY_TEST_MB, memory.bestMs);
      await pause();

      setStatus('GPU compute (WebGPU) · 4 of 4');
      const gpu = await runGpuBenchmark();

      const base = {
        singleCore: singleCoreScore(single.results),
        multiCore: multiCoreScore(threads, wall),
        gpu: gpu.gflops === null ? null : gpuScore(gpu.gflops),
        memory: memoryScore(gbps),
      };
      setRun({
        scores: { ...base, overall: overallScore(base) }, workloads: single.results, threads, gbps, gflops: gpu.gflops,
        gpuLabel: gpu.gflops === null ? gpu.reason : `${gpu.gflops.toFixed(0)} GFLOPS${gpu.adapter ? ' · ' + gpu.adapter : ''}`,
      });
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'The benchmark could not finish.');
    } finally {
      setRunning(false); setStatus(null);
    }
  }

  async function post() {
    if (!run || !identity) return;
    const device = cleanDeviceLabel(label);
    if (device.length < 2) { setSubmit({ state: 'error', message: 'Enter your device name first.' }); return; }
    setSubmit({ state: 'sending' });
    try {
      const response = await fetch('/api/labs/benchmarks', {
        method: 'POST', headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          version: BENCHMARK_VERSION, device, modelCode: identity.model, browser: identity.browser, formFactor,
          platform: platformFromUserAgent(navigator.userAgent), scores: run.scores,
        }),
      });
      if (response.status === 401) { setSubmit({ state: 'signin' }); return; }
      const body = await response.json().catch(() => ({}));
      if (!response.ok) { setSubmit({ state: 'error', message: body.error ?? 'Could not post this result.' }); return; }
      setSubmit({ state: 'done' });
      setBoard(formFactor);
      void loadLeaders(formFactor);
    } catch { setSubmit({ state: 'error', message: 'Could not reach PhoneFuturist. Try again.' }); }
  }

  const metric = (name: string, value: number | null, detail: string) => (
    <div className="lab-metric-row"><span>{name}</span><strong>{value === null ? 'n/a' : value.toLocaleString()}</strong><span>{detail}</span></div>
  );

  return <section aria-label={BENCHMARK_NAME} className="pf-bench">
    <p className="lab-note">{BENCHMARK_NAME} runs in your browser: CPU and memory tests in WebAssembly, GPU in WebGPU. It ranks devices fairly, but browser results are lower and noisier than the native PF Labs app. Scores are not Geekbench or AnTuTu scores.</p>
    <article className="lab-panel">
      <p className="lab-kicker">{BENCHMARK_NAME} · About 1 minute{identity?.browser ? ` · ${identity.browser}` : ''}</p>
      <h2>{run ? run.scores.overall.toLocaleString() : running ? 'Running…' : 'Benchmark this device'}</h2>
      {!run && !running && <p>Close other apps and tabs, keep the screen on and stay on this tab. Devices slow down when hot, so let yours cool between runs.</p>}
      {status && <p role="status" aria-live="polite">{status}</p>}
      {error && <p className="lab-warning" role="alert">{error}</p>}
      <div className="lab-action-row"><button type="button" onClick={start} disabled={running}>{running ? 'Running…' : run ? 'Run again' : 'Start benchmark'}</button></div>
    </article>

    {run && <>
      <article className="lab-panel">
        <p className="lab-kicker">Your scores</p>
        {metric('CPU single-core', run.scores.singleCore, 'One thread')}
        {metric('CPU multi-core', run.scores.multiCore, `${run.threads} threads`)}
        {metric('GPU', run.scores.gpu, run.gpuLabel)}
        {metric('Memory', run.scores.memory, run.gbps.toFixed(1) + ' GB/s copy')}
        <dl className="lab-breakdown">{run.workloads.map(result => {
          const meta = CPU_WORKLOADS.find(item => item.id === result.id)!;
          return <div key={result.id}><dt>{meta.label} · {meta.detail}</dt><dd>{workloadScore(result.id, result.ms).toLocaleString()} ({result.ms.toFixed(0)} ms)</dd></div>;
        })}</dl>
      </article>
      <article className="lab-panel">
        <p className="lab-kicker">Leaderboard · {BOARDS.find(item => item.id === formFactor)?.label}</p>
        <h2>Post your result</h2>
        <div className="lab-fields lab-one">
          <label>Device name<input value={label} maxLength={80} onChange={event => setLabel(event.currentTarget.value)} placeholder="Galaxy A06"/></label>
        </div>
        {identity?.model && <p className="lab-note">Your browser reports this model as {identity.model}. Rename it to the phone's usual name; results are still grouped by model code.</p>}
        <div className="lab-action-row"><button type="button" onClick={post} disabled={submit.state === 'sending' || submit.state === 'done'}>{submit.state === 'done' ? 'Posted' : submit.state === 'sending' ? 'Posting…' : 'Post to leaderboard'}</button></div>
        {submit.state === 'signin' && <p><a href={'/login?next=' + encodeURIComponent('/labs/benchmark')}>Sign in</a> to post results. Only the device name and scores are shown.</p>}
        {submit.state === 'error' && <p className="lab-warning" role="alert">{submit.message}</p>}
      </article>
    </>}

    <article className="lab-panel">
      <p className="lab-kicker">Community results · median per model · {BENCHMARK_NAME}</p>
      <h2>Leaderboard</h2>
      <div className="lab-action-row" role="group" aria-label="Device type">{BOARDS.map(item => <button key={item.id} type="button" aria-pressed={board === item.id} onClick={() => setBoard(item.id)}>{item.label}</button>)}</div>
      {leaders === null ? <p>Loading…</p> : leaders.length === 0 ? <p>No results here yet. Run the benchmark and be the first.</p> :
        <div className="pf-table-scroll"><table className="pf-bench-table">
          <thead><tr><th scope="col">#</th><th scope="col">Device</th><th scope="col">Overall</th><th scope="col">Single</th><th scope="col">Multi</th><th scope="col">GPU</th><th scope="col">Memory</th><th scope="col">Runs</th></tr></thead>
          <tbody>{leaders.map((row, index) => <tr key={row.device_label + index}>
            <td>{index + 1}</td><td>{row.device_label}{row.model_code && row.model_code !== row.device_label ? <span className="pf-bench-code"> {row.model_code}</span> : null}</td><td><strong>{row.overall.toLocaleString()}</strong></td><td>{row.single_core.toLocaleString()}</td>
            <td>{row.multi_core.toLocaleString()}</td><td>{row.gpu === null ? 'n/a' : row.gpu.toLocaleString()}</td><td>{row.memory.toLocaleString()}</td><td>{row.runs}</td>
          </tr>)}</tbody>
        </table></div>}
    </article>
  </section>;
}
