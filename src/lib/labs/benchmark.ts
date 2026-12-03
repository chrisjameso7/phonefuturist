/**
 * PF Bench: a browser benchmark for phones, tablets and PCs.
 *
 * Every workload is deterministic and returns a checksum, so the engine cannot
 * optimise the work away and results can be sanity-checked. Scores are
 * relative to a fixed reference: a device that needs exactly the reference
 * time scores 1,000, twice as fast scores 2,000. Scores are only comparable
 * within the same BENCHMARK_VERSION.
 */
export const BENCHMARK_VERSION = 'pf-bench-1';

export type CpuWorkloadId = 'integer' | 'float' | 'sort' | 'text' | 'sieve';
export type WorkloadResult = { id: CpuWorkloadId; ms: number; checksum: number };

/** Reference milliseconds for one pass of each workload (1,000 points). */
export const CPU_REFERENCE_MS: Record<CpuWorkloadId, number> = {
  integer: 100,
  float: 210,
  sort: 235,
  text: 130,
  sieve: 275,
};
/** Reference memory copy bandwidth in GB/s (1,000 points). */
export const MEMORY_REFERENCE_GBPS = 6;
/** Reference milliseconds for the GPU shader pass (1,000 points). */
export const GPU_REFERENCE_MS = 400;

export const CPU_WORKLOADS: readonly { id: CpuWorkloadId; label: string; detail: string }[] = [
  { id: 'integer', label: 'Integer', detail: 'Hashing and bit mixing' },
  { id: 'float', label: 'Floating point', detail: 'Matrix multiplication' },
  { id: 'sort', label: 'Sorting', detail: 'Sorting 600,000 numbers' },
  { id: 'text', label: 'Text', detail: 'Building and parsing JSON' },
  { id: 'sieve', label: 'Primes', detail: 'Sieve of Eratosthenes' },
];

function rng(seed: number) {
  let state = seed >>> 0 || 1;
  return () => {
    state ^= state << 13; state >>>= 0;
    state ^= state >>> 17;
    state ^= state << 5; state >>>= 0;
    return state;
  };
}

export function integerWorkload(rounds = 12_000_000) {
  let a = 0x9e3779b9 | 0, b = 0x85ebca6b | 0, h = 0;
  for (let i = 0; i < rounds; i++) {
    a = Math.imul(a ^ (a >>> 16), 0x7feb352d);
    b = (b + Math.imul(a, 0x846ca68b)) | 0;
    h = (h ^ (a >>> 7) ^ (b << 3)) | 0;
  }
  return h >>> 0;
}

export function floatWorkload(size = 300) {
  const next = rng(42);
  const a = new Float64Array(size * size), b = new Float64Array(size * size), c = new Float64Array(size * size);
  for (let i = 0; i < a.length; i++) { a[i] = (next() % 1000) / 997; b[i] = (next() % 1000) / 991; }
  for (let i = 0; i < size; i++) {
    for (let k = 0; k < size; k++) {
      const aik = a[i * size + k];
      for (let j = 0; j < size; j++) c[i * size + j] += aik * b[k * size + j];
    }
  }
  let sum = 0;
  for (let i = 0; i < c.length; i += 97) sum += c[i];
  return Math.round(sum * 1000) >>> 0;
}

export function sortWorkload(count = 600_000) {
  const next = rng(7);
  const values = new Float64Array(count);
  for (let i = 0; i < count; i++) values[i] = next() / 4294967296;
  values.sort();
  let check = 0;
  for (let i = 0; i < count; i += 1009) check = (check + Math.floor(values[i] * 1e6)) >>> 0;
  return check;
}

export function textWorkload(items = 40_000) {
  const next = rng(99);
  const rows = [];
  for (let i = 0; i < items; i++) rows.push({ id: i, name: 'device-' + (next() % 100000).toString(36), score: next() % 10000, tags: ['soc', 'gpu', String(i % 7)] });
  const parsed = JSON.parse(JSON.stringify(rows)) as { name: string; score: number }[];
  let check = 0;
  for (const row of parsed) check = (check + row.score + row.name.length) >>> 0;
  return check;
}

export function sieveWorkload(limit = 8_000_000) {
  const composite = new Uint8Array(limit + 1);
  let count = 0;
  for (let i = 2; i <= limit; i++) {
    if (composite[i]) continue;
    count++;
    for (let j = i * i; j <= limit; j += i) composite[j] = 1;
  }
  return count;
}

const RUNNERS: Record<CpuWorkloadId, () => number> = {
  integer: () => integerWorkload(),
  float: () => floatWorkload(),
  sort: () => sortWorkload(),
  text: () => textWorkload(),
  sieve: () => sieveWorkload(),
};

/** Expected checksums: a mismatch means the run was tampered with or broken. */
export const EXPECTED_SIEVE_COUNT = 539777;

export function runCpuWorkload(id: CpuWorkloadId, now: () => number = () => performance.now()): WorkloadResult {
  const start = now();
  const checksum = RUNNERS[id]();
  return { id, ms: now() - start, checksum };
}

/** Runs every CPU workload, keeping the fastest of `passes` runs for each. */
export function runCpuSuite(passes = 2, now: () => number = () => performance.now()): WorkloadResult[] {
  return CPU_WORKLOADS.map(({ id }) => {
    let best: WorkloadResult | null = null;
    for (let pass = 0; pass < passes; pass++) {
      const result = runCpuWorkload(id, now);
      if (!best || result.ms < best.ms) best = result;
    }
    return best!;
  });
}

export function workloadScore(id: CpuWorkloadId, ms: number) {
  return Math.max(1, Math.round(1000 * CPU_REFERENCE_MS[id] / Math.max(ms, 0.01)));
}

export function geometricMean(values: number[]) {
  const usable = values.filter(value => Number.isFinite(value) && value > 0);
  if (!usable.length) return 0;
  return Math.round(Math.exp(usable.reduce((sum, value) => sum + Math.log(value), 0) / usable.length));
}

export function singleCoreScore(results: WorkloadResult[]) {
  return geometricMean(results.map(result => workloadScore(result.id, result.ms)));
}

/**
 * Multi-core: `threads` workers each run the whole suite once at the same time.
 * Throughput is the reference work done (threads × suite) divided by wall time.
 */
export function multiCoreScore(threads: number, wallMs: number) {
  const referenceSuiteMs = Object.values(CPU_REFERENCE_MS).reduce((sum, ms) => sum + ms, 0);
  return Math.max(1, Math.round(1000 * threads * referenceSuiteMs / Math.max(wallMs, 0.01)));
}

/** Copies a 32 MB buffer repeatedly and returns bandwidth in GB/s (read + write). */
export function memoryBandwidth(megabytes = 32, repeats = 10, now: () => number = () => performance.now()) {
  const length = megabytes * 1024 * 1024 / 8;
  const source = new Float64Array(length), target = new Float64Array(length);
  for (let i = 0; i < length; i += 512) source[i] = i;
  target.set(source);
  let best = Infinity;
  for (let i = 0; i < repeats; i++) {
    const start = now();
    target.set(source);
    best = Math.min(best, now() - start);
  }
  const bytesMoved = length * 8 * 2;
  return bytesMoved / (Math.max(best, 0.01) / 1000) / 1e9;
}

export function memoryScore(gbps: number) {
  return Math.max(1, Math.round(1000 * gbps / MEMORY_REFERENCE_GBPS));
}

export function gpuScore(ms: number) {
  return Math.max(1, Math.round(1000 * GPU_REFERENCE_MS / Math.max(ms, 0.01)));
}

export type BenchmarkScores = { singleCore: number; multiCore: number; gpu: number | null; memory: number; overall: number };

export function overallScore(scores: Omit<BenchmarkScores, 'overall'>) {
  return geometricMean([scores.singleCore, scores.multiCore, scores.memory, ...(scores.gpu ? [scores.gpu] : [])]);
}

export const SCORE_LIMIT = 200_000;

export function validScores(value: unknown): value is BenchmarkScores {
  if (!value || typeof value !== 'object') return false;
  const scores = value as Record<string, unknown>;
  const ok = (n: unknown) => Number.isInteger(n) && (n as number) >= 1 && (n as number) <= SCORE_LIMIT;
  return ok(scores.singleCore) && ok(scores.multiCore) && ok(scores.memory) && ok(scores.overall) &&
    (scores.gpu === null || ok(scores.gpu)) && (scores.multiCore as number) >= (scores.singleCore as number) * 0.5;
}

export type Platform = 'android' | 'ios' | 'windows' | 'macos' | 'linux' | 'chromeos' | 'other';

export function platformFromUserAgent(ua: string): Platform {
  if (/Android/i.test(ua)) return 'android';
  if (/iPhone|iPad|iPod/i.test(ua)) return 'ios';
  if (/CrOS/i.test(ua)) return 'chromeos';
  if (/Windows/i.test(ua)) return 'windows';
  if (/Macintosh|Mac OS X/i.test(ua)) return 'macos';
  if (/Linux/i.test(ua)) return 'linux';
  return 'other';
}

/** Normalises a device name into the key results are grouped by. */
export function deviceKey(label: string) {
  return label.toLowerCase().normalize('NFKD').replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 80);
}

export function cleanDeviceLabel(label: string) {
  return label.replace(/[\u0000-\u001f<>]/g, '').replace(/\s+/g, ' ').trim().slice(0, 80);
}
