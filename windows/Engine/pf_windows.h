// What the Windows app calls. Every function blocks: call them off the UI thread.
#pragma once
#include <cstdint>

#ifdef _WIN32
#define PF_API extern "C" __declspec(dllexport)
#else
#define PF_API extern "C"
#endif

// Asks Windows to run this process at full speed even when its window isn't in front.
PF_API void pf_prepare();

// Lists logical processors. For each: its id (group * 64 + number), Windows' efficiency class
// (higher is faster) and the physical core it belongs to. Returns how many were written.
PF_API int pf_topology(int *cpus, int *classes, int *cores, int capacity);

PF_API int pf_pin(int cpu);
PF_API int pf_run_suite(double ms[5]);
PF_API int pf_throughput(const int *cpus, int count, double duration_ms, double *rates);
PF_API double pf_memory_bandwidth(int megabytes, int reps);
PF_API double pf_memory_latency(int megabytes, int steps);
// out: write MB/s, read MB/s, random 4K reads a second, 1 when the file cache was bypassed.
PF_API int pf_storage(const char *utf8_path, int megabytes, double out[4]);

// Real-world work. test: 0 physics, 1 text and data, 2 Wikipedia search, 3 navigation. The last two read `data`.
// ms on this thread, or for `threads` copies at once. Negative when the checksum was wrong.
PF_API double pf_real(int test, const uint8_t *data, int length, uint32_t checksum, int threads);

// 1 and the best GFLOPS, or 0 and a reason. `name` gets the graphics chip's name.
PF_API int pf_gpu(int allow_software, double budget_ms, double *gflops, wchar_t *name, int name_capacity, wchar_t *reason, int reason_capacity);

struct PfReading {
  double cpu_load, cpu_mhz, gpu_load, disk_bytes_per_s;  // negative when Windows won't say
  uint64_t memory_used, memory_total;
};
PF_API void *pf_monitor_open();
PF_API int pf_monitor_read(void *monitor, PfReading *out);
PF_API void pf_monitor_close(void *monitor);
