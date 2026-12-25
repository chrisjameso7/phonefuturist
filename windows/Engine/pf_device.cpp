// What's inside the PC: graphics chips, drives and processor caches.
#include <windows.h>
#include <winioctl.h>
#include <algorithm>
#include <string>
#include <vector>
#include "pf_graphics.h"
#include "pf_windows.h"

PF_API int pf_graphics(int index, PfGraphics *out) {
  Com<IDXGIFactory1> factory;
  if (FAILED(CreateDXGIFactory1(__uuidof(IDXGIFactory1), factory.out()))) return 0;
  Com<IDXGIFactory6> factory6;
  factory->QueryInterface(__uuidof(IDXGIFactory6), factory6.out());
  int seen = 0;
  for (UINT i = 0;; i++) {
    Com<IDXGIAdapter1> a;
    HRESULT hr = factory6.p ? factory6->EnumAdapterByGpuPreference(i, DXGI_GPU_PREFERENCE_HIGH_PERFORMANCE, __uuidof(IDXGIAdapter1), a.out()) : factory->EnumAdapters1(i, &a.p);
    if (FAILED(hr)) return 0;
    DXGI_ADAPTER_DESC1 d{};
    a->GetDesc1(&d);
    if ((d.Flags & DXGI_ADAPTER_FLAG_SOFTWARE) || seen++ != index) continue;
    *out = {};
    out->dedicated = d.DedicatedVideoMemory;
    out->shared = d.SharedSystemMemory;
    lstrcpynW(out->name, d.Description, 128);
    LARGE_INTEGER version{};
    if (SUCCEEDED(a->CheckInterfaceSupport(__uuidof(IDXGIDevice), &version))) out->driver = static_cast<uint64_t>(version.QuadPart);
    return 1;
  }
}

PF_API int pf_drive(int index, PfDrive *out) {
  const std::wstring path = L"\\\\.\\PhysicalDrive" + std::to_wstring(index);
  // No access rights are asked for, so this works without administrator permission.
  HANDLE h = CreateFileW(path.c_str(), 0, FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr, OPEN_EXISTING, 0, nullptr);
  if (h == INVALID_HANDLE_VALUE) return 0;
  *out = {};
  out->spins = -1;
  DWORD got = 0;
  STORAGE_PROPERTY_QUERY q{};
  q.PropertyId = StorageDeviceProperty;
  std::vector<uint8_t> raw(4096);
  if (DeviceIoControl(h, IOCTL_STORAGE_QUERY_PROPERTY, &q, sizeof(q), raw.data(), static_cast<DWORD>(raw.size()), &got, nullptr)) {
    const auto *d = reinterpret_cast<STORAGE_DEVICE_DESCRIPTOR *>(raw.data());
    out->bus = d->BusType;
    if (d->ProductIdOffset && d->ProductIdOffset < got) {
      std::string name(reinterpret_cast<char *>(raw.data()) + d->ProductIdOffset);
      while (!name.empty() && name.back() == ' ') name.pop_back();
      MultiByteToWideChar(CP_ACP, 0, name.c_str(), -1, out->name, 128);
    }
  }
  q.PropertyId = StorageDeviceSeekPenaltyProperty;
  DEVICE_SEEK_PENALTY_DESCRIPTOR seek{};
  if (DeviceIoControl(h, IOCTL_STORAGE_QUERY_PROPERTY, &q, sizeof(q), &seek, sizeof(seek), &got, nullptr)) out->spins = seek.IncursSeekPenalty ? 1 : 0;
  DISK_GEOMETRY_EX geometry{};
  if (DeviceIoControl(h, IOCTL_DISK_GET_DRIVE_GEOMETRY_EX, nullptr, 0, &geometry, sizeof(geometry), &got, nullptr)) out->bytes = static_cast<uint64_t>(geometry.DiskSize.QuadPart);
  CloseHandle(h);
  return 1;
}

PF_API void pf_caches(uint64_t out[3]) {
  out[0] = out[1] = out[2] = 0;
  DWORD bytes = 0;
  GetLogicalProcessorInformationEx(RelationCache, nullptr, &bytes);
  std::vector<uint8_t> raw(bytes);
  if (bytes == 0 || !GetLogicalProcessorInformationEx(RelationCache, reinterpret_cast<PSYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX>(raw.data()), &bytes)) return;
  for (DWORD at = 0; at < bytes;) {
    const auto *info = reinterpret_cast<PSYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX>(raw.data() + at);
    if (info->Cache.Level >= 1 && info->Cache.Level <= 3) out[info->Cache.Level - 1] += info->Cache.CacheSize;
    at += info->Size;
  }
}
