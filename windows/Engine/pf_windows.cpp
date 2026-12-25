#include <windows.h>
#include <vector>
#include "pf_bench.h"
#include "pf_full.h"
#include "pf_map.h"
#include "pf_wiki.h"
#include "pf_windows.h"

PF_API void pf_prepare() {
  PROCESS_POWER_THROTTLING_STATE state{};
  state.Version = PROCESS_POWER_THROTTLING_CURRENT_VERSION;
  state.ControlMask = PROCESS_POWER_THROTTLING_EXECUTION_SPEED;
  state.StateMask = 0;
  SetProcessInformation(GetCurrentProcess(), ProcessPowerThrottling, &state, sizeof(state));
}

PF_API int pf_topology(int *cpus, int *classes, int *cores, int capacity) {
  DWORD bytes = 0;
  GetLogicalProcessorInformationEx(RelationProcessorCore, nullptr, &bytes);
  std::vector<uint8_t> raw(bytes);
  if (bytes == 0 || !GetLogicalProcessorInformationEx(RelationProcessorCore, reinterpret_cast<PSYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX>(raw.data()), &bytes)) return 0;
  int count = 0, core = 0;
  for (DWORD at = 0; at < bytes;) {
    auto *info = reinterpret_cast<PSYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX>(raw.data() + at);
    const auto &p = info->Processor;
    for (WORD g = 0; g < p.GroupCount; g++)
      for (int bit = 0; bit < 64; bit++)
        if ((static_cast<unsigned long long>(p.GroupMask[g].Mask) >> bit & 1) && count < capacity) {
          cpus[count] = p.GroupMask[g].Group * 64 + bit;
          classes[count] = p.EfficiencyClass;
          cores[count] = core;
          count++;
        }
    core++;
    at += info->Size;
  }
  return count;
}

PF_API int pf_pin(int cpu) { return pfbench::pin_to_cpu(cpu); }
PF_API int pf_run_suite(double ms[5]) { return pfbench::run_suite(ms); }
PF_API int pf_throughput(const int *cpus, int count, double duration_ms, double *rates) { return pfbench::run_throughput(count, cpus, duration_ms, rates); }
PF_API double pf_memory_bandwidth(int megabytes, int reps) { return pfbench::memory_bandwidth_gbps(static_cast<uint32_t>(megabytes), reps); }
PF_API double pf_memory_latency(int megabytes, int steps) { return pfbench::memory_latency_ns(static_cast<uint32_t>(megabytes), static_cast<uint32_t>(steps)); }

PF_API int pf_storage(const char *utf8_path, int megabytes, double out[4]) {
  pfbench::StorageResult r{};
  if (!pfbench::storage_test(utf8_path, static_cast<uint32_t>(megabytes), &r)) return 0;
  out[0] = r.seq_write_mbps;
  out[1] = r.seq_read_mbps;
  out[2] = r.rand_read_iops;
  out[3] = r.direct_io ? 1.0 : 0.0;
  return 1;
}

PF_API double pf_real(int test, const uint8_t *data, int length, uint32_t checksum, int threads) {
  const auto size = static_cast<size_t>(length);
  const auto *text = reinterpret_cast<const char *>(data);
  switch (test) {
    case 0: case 1: return threads == 1 ? pffull::run_single(test) : pffull::run_parallel(test, threads);
    case 2: return threads == 1 ? pfwiki::run_single(text, size, checksum) : pfwiki::run_parallel(text, size, checksum, threads);
    case 3: return threads == 1 ? pfmap::run_single(data, size, checksum) : pfmap::run_parallel(data, size, checksum, threads);
    default: return -1;
  }
}
