// Direct3D odds and ends shared by the graphics test and PF Volume.
#pragma once
#include <d3d11.h>
#include <dxgi1_6.h>

template <class T> struct Com {
  T *p = nullptr;
  Com() = default;
  Com(const Com &) = delete;
  Com &operator=(const Com &) = delete;
  ~Com() { if (p) p->Release(); }
  T *operator->() const { return p; }
  void **out() { return reinterpret_cast<void **>(&p); }
};

inline void copy(wchar_t *to, int capacity, const wchar_t *from) {
  if (to && capacity > 0) lstrcpynW(to, from, capacity);
}

// The fastest real graphics chip, or Windows' software renderer when that's allowed (CI machines).
inline bool pick_adapter(bool allow_software, Com<IDXGIAdapter1> &out, DXGI_ADAPTER_DESC1 &desc) {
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
