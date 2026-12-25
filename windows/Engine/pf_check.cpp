// CI check for the Windows-only parts: processor list, storage, graphics and live readings.
#include <windows.h>
#include <cstdio>
#include <vector>
#include "pf_windows.h"

int main() {
  int bad = 0;
  std::vector<int> cpus(1024), classes(1024), cores(1024);
  const int count = pf_topology(cpus.data(), classes.data(), cores.data(), 1024);
  std::printf("processors: %d on %d cores\n", count, count ? cores[count - 1] + 1 : 0);
  SYSTEM_INFO info;
  GetSystemInfo(&info);
  if (count < static_cast<int>(info.dwNumberOfProcessors)) { std::puts("WRONG: processors missing"); bad++; }
  if (!pf_pin(cpus[count - 1])) { std::puts("WRONG: could not pin"); bad++; }

  double storage[4] = {};
  if (!pf_storage("pf_check.tmp", 64, storage)) { std::puts("WRONG: storage failed"); bad++; }
  std::printf("storage: write %.0f MB/s, read %.0f MB/s, %.0f reads/s, cache bypassed %d\n", storage[0], storage[1], storage[2], static_cast<int>(storage[3]));
  if (GetFileAttributesA("pf_check.tmp") != INVALID_FILE_ATTRIBUTES) { std::puts("WRONG: temporary file left behind"); bad++; }

  double gflops = 0;
  wchar_t name[128] = L"", reason[256] = L"";
  if (!pf_gpu(1, 1500, &gflops, name, 128, reason, 256)) { std::printf("WRONG: graphics: %ls\n", reason); bad++; }
  std::printf("graphics: %ls, %.1f GFLOPS\n", name, gflops);

  std::printf("memory: %.1f GB/s, %.1f ns\n", pf_memory_bandwidth(64, 4), pf_memory_latency(64, 1000000));

  void *monitor = pf_monitor_open();
  Sleep(1000);
  PfReading r{};
  if (!monitor || !pf_monitor_read(monitor, &r) || r.memory_total == 0) { std::puts("WRONG: monitor failed"); bad++; }
  std::printf("now: load %.1f%%, %.0f MHz, graphics %.1f%%, disk %.0f B/s, memory %.1f of %.1f GB\n", r.cpu_load, r.cpu_mhz, r.gpu_load, r.disk_bytes_per_s, r.memory_used / 1073741824.0, r.memory_total / 1073741824.0);
  std::vector<double> loads(1024), mhz(1024);
  const int listed = pf_monitor_cores(monitor, loads.data(), mhz.data(), 1024);
  std::printf("cores: %d, first at %.0f%% and %.0f MHz, sensor %.0f\n", listed, loads[0], mhz[0], r.sensor_c);
  if (listed != count) { std::puts("WRONG: a core has no readings"); bad++; }
  pf_monitor_close(monitor);
  PfDrive drive{};
  if (!pf_drive(0, &drive)) { std::puts("WRONG: no first drive"); bad++; }
  uint64_t caches[3];
  pf_caches(caches);
  std::printf("drive: %ls, %.0f GB, bus %d, spins %d; caches %.0f KB, %.1f MB, %.0f MB\n", drive.name, drive.bytes / 1e9, drive.bus, drive.spins, caches[0] / 1024.0, caches[1] / 1048576.0, caches[2] / 1048576.0);
  return bad;
}
