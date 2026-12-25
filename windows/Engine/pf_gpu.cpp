// The phone app's GPU test (GpuBench.kt) as a Direct3D 11 compute shader. Same maths, same amount of
// work per dispatch, same check: every dispatch adds to the buffer, so the total proves none was skipped.
#include <windows.h>
#include <d3d11.h>
#include <d3dcompiler.h>
#include <dxgi1_6.h>
#include <cmath>
#include <cstring>
#include <vector>
#include "pf_bench.h"
#include "pf_windows.h"

namespace {

constexpr int kWorkgroup = 256, kGroups = 4096, kIterations = 128;
constexpr double kFlopsPerInvocation = kIterations * 32.0;
constexpr UINT kBytes = kWorkgroup * kGroups * 16;
constexpr float kSeed[4] = {0.5f, 0.25f, 0.125f, 0.0625f};
constexpr float kC[4] = {0.3f, 0.4f, 0.5f, 0.6f};

const char kShader[] = R"(
cbuffer P : register(b0) { float4 seed; float4 c; };
RWStructuredBuffer<float4> data : register(u0);
[numthreads(256, 1, 1)]
void main(uint3 id : SV_DispatchThreadID) {
  float f = float(id.x) * 1e-7;
  float4 a = seed + float4(f, f * 2.0, f * 3.0, f * 4.0);
  float4 b = a * 0.75; float4 e = a * 0.5; float4 d = a * 0.25;
  [loop] for (int i = 0; i < 128; i++) {
    a = c - a * a; b = c - b * b; e = c - e * e; d = c - d * d;
  }
  data[id.x] += a + b + e + d;
}
)";

template <class T> struct Com {
  T *p = nullptr;
  Com() = default;
  Com(const Com &) = delete;
  Com &operator=(const Com &) = delete;
  ~Com() { if (p) p->Release(); }
  T *operator->() const { return p; }
  void **out() { return reinterpret_cast<void **>(&p); }
};

float expected(int id, int k) {
  float f = id * 1e-7f;
  float a = kSeed[k] + f * (k + 1), b = a * 0.75f, e = a * 0.5f, d = a * 0.25f;
  for (int i = 0; i < kIterations; i++) { a = kC[k] - a * a; b = kC[k] - b * b; e = kC[k] - e * e; d = kC[k] - d * d; }
  return a + b + e + d;
}

void copy(wchar_t *to, int capacity, const wchar_t *from) {
  if (to && capacity > 0) lstrcpynW(to, from, capacity);
}

// The fastest real graphics chip, or Windows' software renderer when that's allowed (CI machines).
bool pick_adapter(bool allow_software, Com<IDXGIAdapter1> &out, DXGI_ADAPTER_DESC1 &desc) {
  Com<IDXGIFactory1> factory;
  if (FAILED(CreateDXGIFactory1(__uuidof(IDXGIFactory1), factory.out()))) return false;
  Com<IDXGIFactory6> factory6;
  factory->QueryInterface(__uuidof(IDXGIFactory6), factory6.out());
  for (int pass = 0; pass < (allow_software ? 2 : 1); pass++)
    for (UINT i = 0;; i++) {
      Com<IDXGIAdapter1> a;
      HRESULT hr = factory6.p ? factory6->EnumAdapterByGpuPreference(i, DXGI_GPU_PREFERENCE_HIGH_PERFORMANCE, __uuidof(IDXGIAdapter1), a.out())
                              : factory->EnumAdapters1(i, &a.p);
      if (FAILED(hr)) break;
      a->GetDesc1(&desc);
      const bool software = (desc.Flags & DXGI_ADAPTER_FLAG_SOFTWARE) != 0;
      if (software == (pass == 1)) { out.p = a.p; a.p = nullptr; return true; }
    }
  return false;
}

}  // namespace

PF_API int pf_gpu(int allow_software, double budget_ms, double *gflops, wchar_t *name, int name_capacity, wchar_t *reason, int reason_capacity) {
  auto fail = [&](const wchar_t *why) { copy(reason, reason_capacity, why); return 0; };
  *gflops = 0;
  Com<IDXGIAdapter1> adapter;
  DXGI_ADAPTER_DESC1 desc{};
  if (!pick_adapter(allow_software != 0, adapter, desc)) return fail(L"No graphics processor found");
  copy(name, name_capacity, desc.Description);

  Com<ID3D11Device> device;
  Com<ID3D11DeviceContext> ctx;
  const D3D_FEATURE_LEVEL wanted[] = {D3D_FEATURE_LEVEL_11_0};
  if (FAILED(D3D11CreateDevice(adapter.p, D3D_DRIVER_TYPE_UNKNOWN, nullptr, 0, wanted, 1, D3D11_SDK_VERSION, &device.p, nullptr, &ctx.p)))
    return fail(L"Needs Direct3D 11 graphics");

  Com<ID3DBlob> code, errors;
  if (FAILED(D3DCompile(kShader, sizeof(kShader) - 1, "pf_gpu", nullptr, nullptr, "main", "cs_5_0", D3DCOMPILE_OPTIMIZATION_LEVEL3, 0, &code.p, &errors.p)))
    return fail(L"The graphics driver rejected the test shader");
  Com<ID3D11ComputeShader> shader;
  if (FAILED(device->CreateComputeShader(code->GetBufferPointer(), code->GetBufferSize(), nullptr, &shader.p)))
    return fail(L"The graphics driver rejected the test shader");

  D3D11_BUFFER_DESC bd{};
  bd.ByteWidth = kBytes;
  bd.BindFlags = D3D11_BIND_UNORDERED_ACCESS;
  bd.MiscFlags = D3D11_RESOURCE_MISC_BUFFER_STRUCTURED;
  bd.StructureByteStride = 16;
  Com<ID3D11Buffer> buffer, constants, staging;
  Com<ID3D11UnorderedAccessView> uav;
  if (FAILED(device->CreateBuffer(&bd, nullptr, &buffer.p)) || FAILED(device->CreateUnorderedAccessView(buffer.p, nullptr, &uav.p)))
    return fail(L"The graphics processor ran out of memory");
  D3D11_BUFFER_DESC sd{};
  sd.ByteWidth = kBytes;
  sd.Usage = D3D11_USAGE_STAGING;
  sd.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
  float values[8];
  std::memcpy(values, kSeed, sizeof(kSeed));
  std::memcpy(values + 4, kC, sizeof(kC));
  D3D11_BUFFER_DESC cd{};
  cd.ByteWidth = sizeof(values);
  cd.BindFlags = D3D11_BIND_CONSTANT_BUFFER;
  D3D11_SUBRESOURCE_DATA init{values, 0, 0};
  D3D11_QUERY_DESC qd{D3D11_QUERY_EVENT, 0};
  Com<ID3D11Query> done;
  if (FAILED(device->CreateBuffer(&sd, nullptr, &staging.p)) || FAILED(device->CreateBuffer(&cd, &init, &constants.p)) || FAILED(device->CreateQuery(&qd, &done.p)))
    return fail(L"The graphics processor ran out of memory");

  ctx->CSSetShader(shader.p, nullptr, 0);
  ctx->CSSetConstantBuffers(0, 1, &constants.p);
  ctx->CSSetUnorderedAccessViews(0, 1, &uav.p, nullptr);

  bool lost = false;
  auto finish = [&] {
    ctx->End(done.p);
    ctx->Flush();
    BOOL ready = FALSE;
    HRESULT hr;
    while ((hr = ctx->GetData(done.p, &ready, sizeof(ready), 0)) == S_FALSE) SwitchToThread();
    if (FAILED(hr)) lost = true;
  };
  const std::vector<uint8_t> zeros(kBytes, 0);
  int last_batch = 0;
  auto batch = [&](int dispatches) {
    ctx->UpdateSubresource(buffer.p, 0, nullptr, zeros.data(), 0, 0);
    finish();
    const double t0 = pfbench::now_ms();
    for (int i = 0; i < dispatches; i++) ctx->Dispatch(kGroups, 1, 1);
    finish();
    last_batch = dispatches;
    return pfbench::now_ms() - t0;
  };

  // Warm up for 1.5 s, then keep the best batch of at least 100 ms, as on the phone.
  int n = 1;
  const double warm_until = pfbench::now_ms() + 1500;
  while (!lost && pfbench::now_ms() < warm_until) if (batch(n) < 100 && n < 4096) n *= 2;
  double best = 0;
  const double deadline = pfbench::now_ms() + budget_ms;
  while (!lost && pfbench::now_ms() < deadline) {
    const double ms = batch(n);
    if (ms < 100 && n < 4096) { n *= 2; continue; }
    const double g = static_cast<double>(n) * kGroups * kWorkgroup * kFlopsPerInvocation / (ms / 1000) / 1e9;
    if (g > best) best = g;
  }
  if (lost) return fail(L"The graphics driver restarted during the test");

  ctx->CopyResource(staging.p, buffer.p);
  D3D11_MAPPED_SUBRESOURCE map{};
  if (FAILED(ctx->Map(staging.p, 0, D3D11_MAP_READ, 0, &map))) return fail(L"The graphics results could not be read back");
  const float *got = static_cast<const float *>(map.pData);
  bool right = true;
  for (int i = 0; i < 64; i++) {
    const int id = static_cast<int>(static_cast<long long>(i) * (kWorkgroup * kGroups - 1) / 63);
    for (int k = 0; k < 4; k++)
      if (!(std::fabs(got[id * 4 + k] - expected(id, k) * last_batch) <= 2e-3f * last_batch)) right = false;
  }
  ctx->Unmap(staging.p, 0);
  if (best <= 0) return fail(L"The graphics test could not run long enough to time");
  if (!right) return fail(L"The graphics results were wrong, so they aren't counted");
  *gflops = best;
  return 1;
}
