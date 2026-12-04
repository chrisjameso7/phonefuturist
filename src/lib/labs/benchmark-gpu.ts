/**
 * GPU test: a WebGPU compute shader of chained FP32 fused multiply-adds.
 * It runs batches of dispatches, doubling the batch until a batch takes long
 * enough to time reliably, then reports sustained GFLOPS.
 */
const WORKGROUP = 256;
const GROUPS = 4096;
const ITERATIONS = 128;
/** 4 independent vec4 FMA chains per iteration = 16 FMAs = 32 FLOPs. */
const FLOPS_PER_INVOCATION = ITERATIONS * 32;

const SHADER = `
@group(0) @binding(0) var<storage, read_write> out: array<vec4f>;
@group(0) @binding(1) var<uniform> seed: vec4f;
@compute @workgroup_size(${WORKGROUP})
fn main(@builtin(global_invocation_id) id: vec3u) {
  let f = f32(id.x) * 1e-7;
  var a = seed + vec4f(f, f * 2.0, f * 3.0, f * 4.0);
  var b = a * 0.5; var c = a * 0.25; var d = a * 0.125;
  let m = vec4f(0.9999, 0.9998, 0.9997, 0.9996);
  let k = vec4f(0.0001, 0.0002, 0.0003, 0.0004);
  for (var i = 0u; i < ${ITERATIONS}u; i++) {
    a = fma(a, m, k); b = fma(b, m, k); c = fma(c, m, k); d = fma(d, m, k);
  }
  out[id.x] = a + b + c + d;
}`;

type GpuAdapterInfo = { vendor?: string; architecture?: string; device?: string; description?: string };
type GpuDevice = {
  createShaderModule(d: { code: string }): unknown;
  createComputePipeline(d: unknown): { getBindGroupLayout(i: number): unknown };
  createBuffer(d: { size: number; usage: number }): unknown;
  createBindGroup(d: unknown): unknown;
  createCommandEncoder(): { beginComputePass(): { setPipeline(p: unknown): void; setBindGroup(i: number, g: unknown): void; dispatchWorkgroups(x: number): void; end(): void }; finish(): unknown };
  queue: { submit(c: unknown[]): void; writeBuffer(b: unknown, o: number, d: ArrayBufferView): void; onSubmittedWorkDone(): Promise<void> };
  destroy(): void;
};
type GpuAdapter = { info?: GpuAdapterInfo; requestDevice(): Promise<GpuDevice> };
type Gpu = { requestAdapter(o?: { powerPreference?: string }): Promise<GpuAdapter | null> };

const STORAGE = 0x80, UNIFORM = 0x40, COPY_DST = 0x08;

export type GpuResult = { gflops: number; adapter: string | null } | { gflops: null; reason: string };

export function gpuName(info?: GpuAdapterInfo) {
  if (!info) return null;
  const name = [info.vendor, info.architecture || info.device || info.description].filter(Boolean).join(' ');
  return name || null;
}

export async function runGpuBenchmark(minBatchMs = 400, maxMs = 6000): Promise<GpuResult> {
  const gpu = (navigator as Navigator & { gpu?: Gpu }).gpu;
  if (!gpu) return { gflops: null, reason: 'This browser does not support WebGPU yet.' };
  let device: GpuDevice | null = null;
  try {
    const adapter = await gpu.requestAdapter({ powerPreference: 'high-performance' });
    if (!adapter) return { gflops: null, reason: 'No WebGPU graphics adapter is available.' };
    device = await adapter.requestDevice();
    const pipeline = device.createComputePipeline({ layout: 'auto', compute: { module: device.createShaderModule({ code: SHADER }), entryPoint: 'main' } });
    const out = device.createBuffer({ size: WORKGROUP * GROUPS * 16, usage: STORAGE });
    const seed = device.createBuffer({ size: 16, usage: UNIFORM | COPY_DST });
    device.queue.writeBuffer(seed, 0, new Float32Array([0.5, 0.25, 0.125, 0.0625]));
    const bindGroup = device.createBindGroup({ layout: pipeline.getBindGroupLayout(0), entries: [{ binding: 0, resource: { buffer: out } }, { binding: 1, resource: { buffer: seed } }] });
    const runBatch = async (dispatches: number) => {
      const encoder = device!.createCommandEncoder();
      const pass = encoder.beginComputePass();
      pass.setPipeline(pipeline); pass.setBindGroup(0, bindGroup);
      for (let i = 0; i < dispatches; i++) pass.dispatchWorkgroups(GROUPS);
      pass.end();
      const start = performance.now();
      device!.queue.submit([encoder.finish()]);
      await device!.queue.onSubmittedWorkDone();
      return performance.now() - start;
    };
    await runBatch(1); // warm-up: shader compile and clocks ramping
    let dispatches = 1, best = 0;
    const began = performance.now();
    while (performance.now() - began < maxMs) {
      const ms = await runBatch(dispatches);
      if (ms >= minBatchMs) {
        best = Math.max(best, dispatches * WORKGROUP * GROUPS * FLOPS_PER_INVOCATION / (ms / 1000) / 1e9);
        if (performance.now() - began > maxMs / 2) break;
      } else if (dispatches < 4096) dispatches *= 2;
      else { best = Math.max(best, dispatches * WORKGROUP * GROUPS * FLOPS_PER_INVOCATION / (Math.max(ms, 1) / 1000) / 1e9); break; }
    }
    if (!best) return { gflops: null, reason: 'The GPU test could not run long enough to time.' };
    return { gflops: best, adapter: gpuName(adapter.info) };
  } catch {
    return { gflops: null, reason: 'WebGPU is blocked or failed on this device.' };
  } finally {
    device?.destroy();
  }
}
