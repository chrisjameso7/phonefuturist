// PF Volume on Direct3D 11. The scene itself is volume.hlsl; this sets it up and shows it in the app's window.
#include <windows.h>
#include <cstring>
#include "pf_graphics.h"
#include "pf_windows.h"
#include "volume_cover.h"
#include "volume_scene.h"

namespace {

// WinUI 3's way to put Direct3D in a SwapChainPanel. Declared here because its header ships with the app SDK, not Windows.
struct __declspec(uuid("63aad0b8-7c24-40ff-85a8-640d944cc325")) PanelNative : IUnknown {
  virtual HRESULT __stdcall SetSwapChain(IDXGISwapChain *chain) = 0;
};

struct Frame { float width, height, seconds; int steps; };

struct Volume {
  Com<ID3D11Device> device;
  Com<ID3D11DeviceContext> ctx;
  Com<IDXGISwapChain1> chain;
  Com<ID3D11VertexShader> cover;
  Com<ID3D11PixelShader> scene;
  Com<ID3D11Buffer> constants;
  Com<ID3D11RasterizerState> raster;
  Com<ID3D11Query> done[2];
  bool waiting[2] = {};
  int turn = 0, width = 0, height = 0, steps = 0;
};

bool set_panel(void *panel, IDXGISwapChain *chain) {
  Com<PanelNative> native;
  return panel && SUCCEEDED(static_cast<IUnknown *>(panel)->QueryInterface(__uuidof(PanelNative), native.out())) && SUCCEEDED(native->SetSwapChain(chain));
}

bool draw(Volume *v, ID3D11Texture2D *target, float seconds, int passes) {
  Com<ID3D11RenderTargetView> view;
  if (FAILED(v->device->CreateRenderTargetView(target, nullptr, &view.p))) return false;
  D3D11_MAPPED_SUBRESOURCE map{};
  if (FAILED(v->ctx->Map(v->constants.p, 0, D3D11_MAP_WRITE_DISCARD, 0, &map))) return false;
  *static_cast<Frame *>(map.pData) = {static_cast<float>(v->width), static_cast<float>(v->height), seconds, v->steps};
  v->ctx->Unmap(v->constants.p, 0);
  const D3D11_VIEWPORT port{0, 0, static_cast<float>(v->width), static_cast<float>(v->height), 0, 1};
  v->ctx->RSSetViewports(1, &port);
  v->ctx->RSSetState(v->raster.p);
  v->ctx->OMSetRenderTargets(1, &view.p, nullptr);
  v->ctx->IASetPrimitiveTopology(D3D11_PRIMITIVE_TOPOLOGY_TRIANGLELIST);
  v->ctx->VSSetShader(v->cover.p, nullptr, 0);
  v->ctx->PSSetShader(v->scene.p, nullptr, 0);
  v->ctx->PSSetConstantBuffers(0, 1, &v->constants.p);
  for (int i = 0; i < passes; i++) v->ctx->Draw(3, 0);
  return true;
}

}  // namespace

PF_API void *pf_volume_open(void *panel, int allow_software, int width, int height, int steps, wchar_t *name, int name_capacity) {
  Com<IDXGIAdapter1> adapter;
  DXGI_ADAPTER_DESC1 desc{};
  if (!pick_adapter(allow_software != 0, adapter, desc)) return nullptr;
  copy(name, name_capacity, desc.Description);
  auto *v = new Volume();
  v->width = width;
  v->height = height;
  v->steps = steps;
  auto fail = [&]() -> void * { delete v; return nullptr; };

  const D3D_FEATURE_LEVEL wanted[] = {D3D_FEATURE_LEVEL_11_0};
  if (FAILED(D3D11CreateDevice(adapter.p, D3D_DRIVER_TYPE_UNKNOWN, nullptr, D3D11_CREATE_DEVICE_BGRA_SUPPORT, wanted, 1, D3D11_SDK_VERSION, &v->device.p, nullptr, &v->ctx.p))) return fail();
  if (FAILED(v->device->CreateVertexShader(volume_cover, sizeof(volume_cover), nullptr, &v->cover.p)) || FAILED(v->device->CreatePixelShader(volume_scene, sizeof(volume_scene), nullptr, &v->scene.p))) return fail();
  D3D11_BUFFER_DESC cd{};
  cd.ByteWidth = sizeof(Frame);
  cd.Usage = D3D11_USAGE_DYNAMIC;
  cd.BindFlags = D3D11_BIND_CONSTANT_BUFFER;
  cd.CPUAccessFlags = D3D11_CPU_ACCESS_WRITE;
  D3D11_RASTERIZER_DESC rd{};
  rd.FillMode = D3D11_FILL_SOLID;
  rd.CullMode = D3D11_CULL_NONE;
  const D3D11_QUERY_DESC qd{D3D11_QUERY_EVENT, 0};
  if (FAILED(v->device->CreateBuffer(&cd, nullptr, &v->constants.p)) || FAILED(v->device->CreateRasterizerState(&rd, &v->raster.p)) || FAILED(v->device->CreateQuery(&qd, &v->done[0].p)) || FAILED(v->device->CreateQuery(&qd, &v->done[1].p))) return fail();

  Com<IDXGIFactory2> factory;
  if (FAILED(adapter->GetParent(__uuidof(IDXGIFactory2), factory.out()))) return fail();
  DXGI_SWAP_CHAIN_DESC1 sd{};
  sd.Width = static_cast<UINT>(width);
  sd.Height = static_cast<UINT>(height);
  sd.Format = DXGI_FORMAT_B8G8R8A8_UNORM;
  sd.SampleDesc.Count = 1;
  sd.BufferUsage = DXGI_USAGE_RENDER_TARGET_OUTPUT;
  sd.BufferCount = 3;
  sd.Scaling = DXGI_SCALING_STRETCH;
  sd.SwapEffect = DXGI_SWAP_EFFECT_FLIP_DISCARD;
  sd.AlphaMode = DXGI_ALPHA_MODE_IGNORE;
  if (FAILED(factory->CreateSwapChainForComposition(v->device.p, &sd, nullptr, &v->chain.p)) || !set_panel(panel, v->chain.p)) return fail();
  return v;
}

PF_API void pf_volume_place(void *volume, float scale, float x, float y) {
  auto *v = static_cast<Volume *>(volume);
  Com<IDXGISwapChain2> chain;
  if (!v || FAILED(v->chain->QueryInterface(__uuidof(IDXGISwapChain2), chain.out()))) return;
  DXGI_MATRIX_3X2_F m{};
  m._11 = m._22 = scale;
  m._31 = x;
  m._32 = y;
  chain->SetMatrixTransform(&m);
}

PF_API int pf_volume_frame(void *volume, float seconds, int passes) {
  auto *v = static_cast<Volume *>(volume);
  // Wait for the frame before last, so frames can't pile up and flatter the count.
  if (v->waiting[v->turn]) {
    BOOL ready = FALSE;
    HRESULT hr;
    while ((hr = v->ctx->GetData(v->done[v->turn].p, &ready, sizeof(ready), 0)) == S_FALSE) SwitchToThread();
    if (FAILED(hr)) return 0;
  }
  Com<ID3D11Texture2D> back;
  if (FAILED(v->chain->GetBuffer(0, __uuidof(ID3D11Texture2D), back.out())) || !draw(v, back.p, seconds, passes)) return 0;
  v->ctx->End(v->done[v->turn].p);
  v->waiting[v->turn] = true;
  v->turn ^= 1;
  return SUCCEEDED(v->chain->Present(0, 0)) ? 1 : 0;
}

PF_API int pf_volume_picture(void *volume, float seconds, uint8_t *bgra, int bytes) {
  auto *v = static_cast<Volume *>(volume);
  if (bytes < v->width * v->height * 4) return 0;
  D3D11_TEXTURE2D_DESC td{};
  td.Width = static_cast<UINT>(v->width);
  td.Height = static_cast<UINT>(v->height);
  td.MipLevels = td.ArraySize = td.SampleDesc.Count = 1;
  td.Format = DXGI_FORMAT_B8G8R8A8_UNORM;
  td.BindFlags = D3D11_BIND_RENDER_TARGET;
  Com<ID3D11Texture2D> picture, staging;
  if (FAILED(v->device->CreateTexture2D(&td, nullptr, &picture.p))) return 0;
  td.Usage = D3D11_USAGE_STAGING;
  td.BindFlags = 0;
  td.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
  if (FAILED(v->device->CreateTexture2D(&td, nullptr, &staging.p)) || !draw(v, picture.p, seconds, 1)) return 0;
  v->ctx->CopyResource(staging.p, picture.p);
  D3D11_MAPPED_SUBRESOURCE map{};
  if (FAILED(v->ctx->Map(staging.p, 0, D3D11_MAP_READ, 0, &map))) return 0;
  for (int y = 0; y < v->height; y++) std::memcpy(bgra + static_cast<size_t>(y) * v->width * 4, static_cast<uint8_t *>(map.pData) + static_cast<size_t>(y) * map.RowPitch, static_cast<size_t>(v->width) * 4);
  v->ctx->Unmap(staging.p, 0);
  return 1;
}

PF_API void pf_volume_close(void *volume, void *panel) {
  set_panel(panel, nullptr);
  delete static_cast<Volume *>(volume);
}
