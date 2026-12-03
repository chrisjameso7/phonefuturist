import { memoryBandwidth, runCpuSuite } from './benchmark';

export type BenchmarkWorkerRequest = { kind: 'cpu'; passes: number } | { kind: 'memory' };

const scope = self as unknown as { postMessage(message: unknown): void; onmessage: ((event: MessageEvent<BenchmarkWorkerRequest>) => void) | null };

scope.onmessage = event => {
  try {
    if (event.data.kind === 'cpu') scope.postMessage({ kind: 'cpu', results: runCpuSuite(event.data.passes) });
    else scope.postMessage({ kind: 'memory', gbps: memoryBandwidth() });
  } catch (error) {
    scope.postMessage({ kind: 'error', message: error instanceof Error ? error.message : 'Benchmark failed.' });
  }
};
