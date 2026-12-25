// Live readings from Windows' own performance counters, the same source Task Manager uses.
#include <windows.h>
#include <pdh.h>
#include <pdhmsg.h>
#include <algorithm>
#include <map>
#include <string>
#include <vector>
#include "pf_windows.h"

namespace {

struct Monitor {
  PDH_HQUERY query = nullptr;
  PDH_HCOUNTER load = nullptr, performance = nullptr, frequency = nullptr, disk = nullptr, gpu = nullptr;
};

PDH_HCOUNTER add(PDH_HQUERY q, const wchar_t *path) {
  PDH_HCOUNTER c = nullptr;
  return PdhAddEnglishCounterW(q, path, 0, &c) == ERROR_SUCCESS ? c : nullptr;
}

double value(PDH_HCOUNTER c) {
  PDH_FMT_COUNTERVALUE v{};
  if (!c || PdhGetFormattedCounterValue(c, PDH_FMT_DOUBLE | PDH_FMT_NOCAP100, nullptr, &v) != ERROR_SUCCESS || v.CStatus > 1) return -1;
  return v.doubleValue;
}

// Each engine type (3D, compute, video) summed over every app; the busiest type is the headline.
double gpu_load(PDH_HCOUNTER c) {
  if (!c) return -1;
  DWORD bytes = 0, count = 0;
  if (PdhGetFormattedCounterArrayW(c, PDH_FMT_DOUBLE, &bytes, &count, nullptr) != static_cast<PDH_STATUS>(PDH_MORE_DATA)) return -1;
  std::vector<uint8_t> raw(bytes);
  auto *items = reinterpret_cast<PDH_FMT_COUNTERVALUE_ITEM_W *>(raw.data());
  if (PdhGetFormattedCounterArrayW(c, PDH_FMT_DOUBLE, &bytes, &count, items) != ERROR_SUCCESS) return -1;
  std::map<std::wstring, double> engines;
  for (DWORD i = 0; i < count; i++) {
    if (items[i].FmtValue.CStatus > 1) continue;
    const std::wstring instance = items[i].szName;
    const size_t at = instance.find(L"engtype_");
    if (at != std::wstring::npos) engines[instance.substr(at)] += items[i].FmtValue.doubleValue;
  }
  double top = 0;
  for (const auto &e : engines) top = std::max(top, e.second);
  return std::min(top, 100.0);
}

}  // namespace

PF_API void *pf_monitor_open() {
  auto *m = new Monitor();
  if (PdhOpenQueryW(nullptr, 0, &m->query) != ERROR_SUCCESS) { delete m; return nullptr; }
  m->load = add(m->query, L"\\Processor Information(_Total)\\% Processor Utility");
  if (!m->load) m->load = add(m->query, L"\\Processor Information(_Total)\\% Processor Time");
  m->performance = add(m->query, L"\\Processor Information(_Total)\\% Processor Performance");
  m->frequency = add(m->query, L"\\Processor Information(_Total)\\Processor Frequency");
  m->disk = add(m->query, L"\\PhysicalDisk(_Total)\\Disk Bytes/sec");
  m->gpu = add(m->query, L"\\GPU Engine(*)\\Utilization Percentage");
  PdhCollectQueryData(m->query);  // rates need two samples; this is the first
  return m;
}

PF_API int pf_monitor_read(void *monitor, PfReading *out) {
  auto *m = static_cast<Monitor *>(monitor);
  if (!m || PdhCollectQueryData(m->query) != ERROR_SUCCESS) return 0;
  const double load = value(m->load), performance = value(m->performance), frequency = value(m->frequency);
  out->cpu_load = load < 0 ? -1 : std::min(load, 100.0);
  out->cpu_mhz = performance > 0 && frequency > 0 ? frequency * performance / 100.0 : -1;
  out->gpu_load = gpu_load(m->gpu);
  out->disk_bytes_per_s = value(m->disk);
  MEMORYSTATUSEX memory{};
  memory.dwLength = sizeof(memory);
  GlobalMemoryStatusEx(&memory);
  out->memory_total = memory.ullTotalPhys;
  out->memory_used = memory.ullTotalPhys - memory.ullAvailPhys;
  return 1;
}

PF_API void pf_monitor_close(void *monitor) {
  auto *m = static_cast<Monitor *>(monitor);
  if (!m) return;
  PdhCloseQuery(m->query);
  delete m;
}
