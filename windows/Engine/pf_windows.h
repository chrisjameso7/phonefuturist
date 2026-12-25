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

// PF Volume, drawn into a WinUI SwapChainPanel. `panel` is the panel's IUnknown. open, place and close
// belong on the UI thread; frame and picture on one thread of their own.
PF_API void *pf_volume_open(void *panel, int allow_software, int width, int height, int steps, wchar_t *name, int name_capacity);
PF_API void pf_volume_place(void *volume, float scale, float x, float y);
// Draws the scene `passes` times and shows it, after the frame before has left the graphics processor. 0 when the driver was lost.
PF_API int pf_volume_frame(void *volume, float seconds, int passes);
// One frame as BGRA, width * height * 4 bytes.
PF_API int pf_volume_picture(void *volume, float seconds, uint8_t *bgra, int bytes);
PF_API void pf_volume_close(void *volume, void *panel);

struct PfGraphics { uint64_t dedicated, shared, driver; wchar_t name[128]; };
PF_API int pf_graphics(int index, PfGraphics *out);  // real chips only, fastest first; 0 past the last
struct PfDrive { uint64_t bytes; int bus, spins; wchar_t name[128]; };  // bus: 17 NVMe, 11 SATA, 7 USB; spins: 1 hard disk, 0 SSD, -1 unknown
PF_API int pf_drive(int index, PfDrive *out);
// Cache sizes in bytes for levels 1 to 3, each added up over the whole processor.
PF_API void pf_caches(uint64_t out[3]);

struct PfReading {
  double cpu_load, cpu_mhz, gpu_load, disk_bytes_per_s;  // negative when Windows won't say
  double disk_read, disk_write, gpu_memory, sensor_c;
  uint64_t memory_used, memory_total;
};
PF_API void *pf_monitor_open();
PF_API int pf_monitor_read(void *monitor, PfReading *out);
// Load in percent and speed in MHz for each logical processor, in order. Uses the last pf_monitor_read. Returns how many.
PF_API int pf_monitor_cores(void *monitor, double *loads, double *mhz, int capacity);
PF_API void pf_monitor_close(void *monitor);
