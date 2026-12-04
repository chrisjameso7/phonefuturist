import wasmUrl from './pf-bench.wasm?url';
import { CPU_WORKLOADS, MEMORY_TEST_MB, type WorkloadResult } from './benchmark';

export type BenchmarkWorkerRequest = { kind: 'cpu'; passes: number } | { kind: 'memory' };

type Exports = Record<string, (...args: number[]) => number>;
const scope = self as unknown as { postMessage(message: unknown): void; onmessage: ((event: MessageEvent<BenchmarkWorkerRequest>) => void) | null };
let exportsPromise: Promise<Exports> | null = null;

function load() {
  exportsPromise ??= fetch(wasmUrl)
    .then(response => { if (!response.ok) throw new Error('Could not load the benchmark engine.'); return response.arrayBuffer(); })
    .then(bytes => WebAssembly.instantiate(bytes, {}))
    .then(result => result.instance.exports as unknown as Exports);
  return exportsPromise;
}

function runCpu(e: Exports, passes: number): WorkloadResult[] {
  return CPU_WORKLOADS.map(item => {
    let best: WorkloadResult | null = null;
    for (let pass = 0; pass < passes; pass++) {
      const start = performance.now();
      const checksum = e[item.exportName](item.size) >>> 0;
      const ms = performance.now() - start;
      if (!best || ms < best.ms) best = { id: item.id, ms, checksum };
    }
    return best!;
  });
}

function runMemory(e: Exports) {
  if (!e.mem_setup(MEMORY_TEST_MB)) throw new Error('Not enough memory for the memory test.');
  let best = Infinity;
  for (let i = 0; i < 12; i++) {
    const start = performance.now();
    e.mem_copy();
    best = Math.min(best, performance.now() - start);
  }
  return best;
}

scope.onmessage = async event => {
  try {
    const e = await load();
    if (event.data.kind === 'cpu') scope.postMessage({ kind: 'cpu', results: runCpu(e, event.data.passes) });
    else scope.postMessage({ kind: 'memory', bestMs: runMemory(e) });
  } catch (error) {
    scope.postMessage({ kind: 'error', message: error instanceof Error ? error.message : 'Benchmark failed.' });
  }
};
