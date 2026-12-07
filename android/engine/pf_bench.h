// PF Bench native engine: portable C++ with no Android or Apple APIs, shared by the
// Android app (NDK) and the future iOS app. Workloads match the web edition's
// (wasm/pf-bench.c) and return the same checksums, so a run can be verified.
#pragma once
#include <cstdint>

namespace pfbench {

uint32_t run_integer(uint32_t rounds);
uint32_t run_float(uint32_t n);
uint32_t run_sort(uint32_t count);
uint32_t run_compress(uint32_t size);
uint32_t run_sieve(uint32_t limit);

struct Workload { const char *id; uint32_t (*fn)(uint32_t); uint32_t size; uint32_t checksum; };
extern const Workload kWorkloads[5];

double now_ms();

// Runs every workload once on the calling thread. Writes per-workload ms; returns false on a wrong checksum.
bool run_suite(double out_ms[5]);

// `threads` threads each run the whole suite at the same time (pinned one per CPU in `cpus` when given).
// Returns wall-clock ms, or a negative value if any checksum was wrong.
double run_multi(int threads, const int *cpus);

// Multi-core throughput. Each listed CPU runs a smaller copy of the suite (working sets around
// 1 MB, so the test measures the cores rather than shared memory) over and over for `duration_ms`.
// Writes each thread's rate in suites per second to `out_rates`; returns false on a wrong checksum.
// Comparing the total with one fast core's rate gives how well the chip scales across cores.
extern const Workload kSmallWorkloads[5];
bool run_small_suite();
bool run_throughput(int threads, const int *cpus, double duration_ms, double *out_rates);

// Pins the calling thread to one CPU. Returns false where the OS refuses.
bool pin_to_cpu(int cpu);

// Best memcpy bandwidth over `reps` copies of `megabytes`, in GB/s (read + write).
double memory_bandwidth_gbps(uint32_t megabytes, int reps);

// Average ns per dependent load walking a random cycle through `megabytes`.
double memory_latency_ns(uint32_t megabytes, uint32_t steps);

struct StorageResult { double seq_write_mbps, seq_read_mbps, rand_read_iops; bool direct_io; };
// Writes, syncs and reads back a file of `megabytes` at `path`, then deletes it.
bool storage_test(const char *path, uint32_t megabytes, StorageResult *out);

}  // namespace pfbench
