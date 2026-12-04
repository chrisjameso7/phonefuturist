/**
 * PF Bench Lite: the browser edition of PF Bench.
 *
 * CPU and memory workloads are C compiled to WebAssembly (wasm/pf-bench.c), so
 * they run close to native speed. The GPU test is a WebGPU compute shader.
 * Every CPU workload returns a fixed checksum; a run with a wrong checksum is
 * discarded. Scores are relative to fixed references and only comparable
 * within the same BENCHMARK_VERSION and form factor.
 */
export const BENCHMARK_VERSION = 'pf-bench-2';
export const BENCHMARK_NAME = 'PF Bench Lite 2';

export type CpuWorkloadId = 'integer' | 'float' | 'sort' | 'compress' | 'sieve';
export type WorkloadResult = { id: CpuWorkloadId; ms: number; checksum: number };

export type CpuWorkload = {
  id: CpuWorkloadId;
  label: string;
  detail: string;
  /** Name of the WebAssembly export that runs it. */
  exportName: string;
  /** Argument passed to the export (work size). */
  size: number;
  /** Checksum the export must return for this size. */
  checksum: number;
  /** Milliseconds that score exactly 1,000 points. */
  referenceMs: number;
};

export const CPU_WORKLOADS: readonly CpuWorkload[] = [
  { id: 'integer', label: 'Integer', detail: 'Hash mixing, 40M rounds', exportName: 'run_integer', size: 40_000_000, checksum: 2713122172, referenceMs: 140 },
  { id: 'float', label: 'Floating point', detail: '512 × 512 matrix multiply', exportName: 'run_float', size: 512, checksum: 350019022, referenceMs: 155 },
  { id: 'sort', label: 'Sorting', detail: 'Quicksort, 1M integers', exportName: 'run_sort', size: 1_000_000, checksum: 4032107516, referenceMs: 180 },
  { id: 'compress', label: 'Compression', detail: 'LZ77 on 16 MB of text', exportName: 'run_compress', size: 16_000_000, checksum: 183008838, referenceMs: 175 },
  { id: 'sieve', label: 'Primes', detail: 'Sieve up to 12 million', exportName: 'run_sieve', size: 12_000_000, checksum: 788060, referenceMs: 140 },
];

/** Memory copy bandwidth that scores 1,000 points, in GB/s (read + write). */
export const MEMORY_REFERENCE_GBPS = 10;
/** GPU: points per GFLOPS of sustained FP32 compute. */
export const GPU_POINTS_PER_GFLOPS = 10;
export const MEMORY_TEST_MB = 32;

export function workload(id: CpuWorkloadId) {
  return CPU_WORKLOADS.find(item => item.id === id)!;
}

export function checksumsValid(results: WorkloadResult[]) {
  return CPU_WORKLOADS.every(item => results.find(result => result.id === item.id)?.checksum === item.checksum);
}

export function workloadScore(id: CpuWorkloadId, ms: number) {
  return Math.max(1, Math.round(1000 * workload(id).referenceMs / Math.max(ms, 0.01)));
}

export function geometricMean(values: number[]) {
  const usable = values.filter(value => Number.isFinite(value) && value > 0);
  if (!usable.length) return 0;
  return Math.round(Math.exp(usable.reduce((sum, value) => sum + Math.log(value), 0) / usable.length));
}

export function singleCoreScore(results: WorkloadResult[]) {
  return geometricMean(results.map(result => workloadScore(result.id, result.ms)));
}

/** Multi-core: `threads` workers each run the whole suite once at the same time. */
export function multiCoreScore(threads: number, wallMs: number) {
  const referenceSuiteMs = CPU_WORKLOADS.reduce((sum, item) => sum + item.referenceMs, 0);
  return Math.max(1, Math.round(1000 * threads * referenceSuiteMs / Math.max(wallMs, 0.01)));
}

export function memoryBandwidthGbps(megabytes: number, bestMs: number) {
  return megabytes * 1024 * 1024 * 2 / (Math.max(bestMs, 0.001) / 1000) / 1e9;
}

export function memoryScore(gbps: number) {
  return Math.max(1, Math.round(1000 * gbps / MEMORY_REFERENCE_GBPS));
}

export function gpuScore(gflops: number) {
  return Math.max(1, Math.round(gflops * GPU_POINTS_PER_GFLOPS));
}

export type BenchmarkScores = { singleCore: number; multiCore: number; gpu: number | null; memory: number; overall: number };

export function overallScore(scores: Omit<BenchmarkScores, 'overall'>) {
  return geometricMean([scores.singleCore, scores.multiCore, scores.memory, ...(scores.gpu ? [scores.gpu] : [])]);
}

export const SCORE_LIMIT = 1_000_000;

export function validScores(value: unknown): value is BenchmarkScores {
  if (!value || typeof value !== 'object') return false;
  const scores = value as Record<string, unknown>;
  const ok = (n: unknown) => Number.isInteger(n) && (n as number) >= 1 && (n as number) <= SCORE_LIMIT;
  if (!(ok(scores.singleCore) && ok(scores.multiCore) && ok(scores.memory) && ok(scores.overall) && (scores.gpu === null || ok(scores.gpu)))) return false;
  if ((scores.multiCore as number) < (scores.singleCore as number) * 0.5) return false;
  const expected = overallScore({ singleCore: scores.singleCore as number, multiCore: scores.multiCore as number, memory: scores.memory as number, gpu: scores.gpu as number | null });
  return Math.abs(expected - (scores.overall as number)) <= 1;
}

export type Platform = 'android' | 'ios' | 'windows' | 'macos' | 'linux' | 'chromeos' | 'other';
export type FormFactor = 'phone' | 'tablet' | 'desktop';
export const FORM_FACTORS: readonly FormFactor[] = ['phone', 'tablet', 'desktop'];

export function platformFromUserAgent(ua: string): Platform {
  if (/Android/i.test(ua)) return 'android';
  if (/iPhone|iPad|iPod/i.test(ua)) return 'ios';
  if (/CrOS/i.test(ua)) return 'chromeos';
  if (/Windows/i.test(ua)) return 'windows';
  if (/Macintosh|Mac OS X/i.test(ua)) return 'macos';
  if (/Linux/i.test(ua)) return 'linux';
  return 'other';
}

export function formFactorFromUserAgent(ua: string, mobileHint?: boolean): FormFactor {
  if (/iPhone|iPod/i.test(ua)) return 'phone';
  if (/iPad/i.test(ua)) return 'tablet';
  if (/Android/i.test(ua)) return mobileHint === false || !/Mobile/i.test(ua) ? 'tablet' : 'phone';
  return 'desktop';
}

/** Normalises a device name or model code into the key results are grouped by. */
export function deviceKey(label: string) {
  return label.toLowerCase().normalize('NFKD').replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 80);
}

export function cleanDeviceLabel(label: string) {
  return label.replace(/[\u0000-\u001f<>]/g, '').replace(/\s+/g, ' ').trim().slice(0, 80);
}

/** A manufacturer model code such as SM-A065F; null when the value does not look like one. */
export function cleanModelCode(value: unknown) {
  if (typeof value !== 'string') return null;
  const code = value.trim();
  return /^[A-Za-z0-9][A-Za-z0-9 _.+-]{1,39}$/.test(code) ? code : null;
}

export function cleanBrowser(value: unknown) {
  if (typeof value !== 'string') return null;
  const browser = value.replace(/[^A-Za-z0-9 .]/g, '').replace(/\s+/g, ' ').trim().slice(0, 40);
  return browser.length >= 2 ? browser : null;
}
