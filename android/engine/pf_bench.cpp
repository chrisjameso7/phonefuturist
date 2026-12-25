#ifndef _GNU_SOURCE
#define _GNU_SOURCE 1
#endif
#include "pf_bench.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <thread>
#include <vector>

#if defined(__linux__)
#include <fcntl.h>
#include <sched.h>
#include <unistd.h>
#elif defined(_WIN32)
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <malloc.h>
#endif

namespace pfbench {
namespace {

struct Xs {
  uint32_t s;
  uint32_t next() { uint32_t x = s; x ^= x << 13; x ^= x >> 17; x ^= x << 5; return s = x; }
};

void qsort_u32(uint32_t *v, int lo, int hi) {
  while (hi - lo > 16) {
    uint32_t x = v[lo], y = v[(lo + hi) >> 1], z = v[hi];
    uint32_t pivot = x < y ? (y < z ? y : (x < z ? z : x)) : (x < z ? x : (y < z ? z : y));
    int i = lo, j = hi;
    while (i <= j) {
      while (v[i] < pivot) i++;
      while (v[j] > pivot) j--;
      if (i <= j) { uint32_t t = v[i]; v[i] = v[j]; v[j] = t; i++; j--; }
    }
    if (j - lo < hi - i) { qsort_u32(v, lo, j); lo = i; } else { qsort_u32(v, i, hi); hi = j; }
  }
  for (int i = lo + 1; i <= hi; i++) { uint32_t t = v[i]; int j = i - 1; while (j >= lo && v[j] > t) { v[j + 1] = v[j]; j--; } v[j + 1] = t; }
}

// Keeps the compiler from proving a result unused.
std::atomic<uint32_t> g_sink{0};

}  // namespace

double now_ms() {
  using namespace std::chrono;
  return duration<double, std::milli>(steady_clock::now().time_since_epoch()).count();
}

uint32_t run_integer(uint32_t rounds) {
  uint32_t a = 0x9e3779b9u, b = 0x85ebca6bu, h = 0;
  for (uint32_t i = 0; i < rounds; i++) {
    a = (a ^ (a >> 16)) * 0x7feb352du;
    b = b + a * 0x846ca68bu;
    h ^= (a >> 7) ^ (b << 3);
  }
  return h;
}

uint32_t run_float(uint32_t n) {
  std::vector<double> a(n * n), b(n * n), c(n * n, 0.0);
  Xs r{42};
  for (uint32_t i = 0; i < n * n; i++) { a[i] = (double)(r.next() % 1000) / 997.0; b[i] = (double)(r.next() % 1000) / 991.0; }
  for (uint32_t i = 0; i < n; i++)
    for (uint32_t k = 0; k < n; k++) {
      double aik = a[i * n + k];
      for (uint32_t j = 0; j < n; j++) c[i * n + j] += aik * b[k * n + j];
    }
  double sum = 0;
  for (uint32_t i = 0; i < n * n; i += 97) sum += c[i];
  return (uint32_t)(uint64_t)(sum * 1000.0);
}

uint32_t run_sort(uint32_t count) {
  std::vector<uint32_t> v(count);
  Xs r{7};
  for (uint32_t i = 0; i < count; i++) v[i] = r.next();
  qsort_u32(v.data(), 0, (int)count - 1);
  for (uint32_t i = 1; i < count; i++) if (v[i - 1] > v[i]) return 0;
  uint32_t check = 0;
  for (uint32_t i = 0; i < count; i += 1009) check += v[i] >> 8;
  return check;
}

uint32_t run_compress(uint32_t size) {
  std::vector<uint8_t> src(size);
  std::vector<uint32_t> table(65536, 0xffffffffu);
  // The web edition can read up to two bytes past the end of this string, where WebAssembly
  // memory is zero. Pad with zeros so native builds read the same bytes and match its checksum.
  static const uint32_t kWordsSize = 93;  // sizeof the string including its NUL
  static const char words[kWordsSize + 8] = "phone chip core cache battery display pixel camera sensor modem leak launch silicon thermal ";
  Xs r{99};
  for (uint32_t i = 0; i < size;) {
    uint32_t start = r.next() % (kWordsSize - 12);
    for (uint32_t k = 0; k < 8 + (r.next() & 7) && i < size; k++) src[i++] = (uint8_t)words[start + k];
  }
  uint32_t out = 0, i = 0, matches = 0;
  while (i + 4 < size) {
    uint32_t seq = (uint32_t)src[i] | (uint32_t)src[i + 1] << 8 | (uint32_t)src[i + 2] << 16 | (uint32_t)src[i + 3] << 24;
    uint32_t h = (seq * 2654435761u) >> 16;
    uint32_t cand = table[h];
    table[h] = i;
    if (cand != 0xffffffffu && i - cand < 65536 && src[cand] == src[i] && src[cand + 1] == src[i + 1] && src[cand + 2] == src[i + 2] && src[cand + 3] == src[i + 3]) {
      uint32_t len = 4;
      while (i + len < size && len < 258 && src[cand + len] == src[i + len]) len++;
      out += 3; matches++; i += len;
    } else { out += 1; i++; }
  }
  return out * 31u + matches;
}

uint32_t run_sieve(uint32_t limit) {
  std::vector<uint8_t> composite(limit + 1, 0);
  uint32_t count = 0;
  for (uint32_t i = 2; i <= limit; i++) {
    if (composite[i]) continue;
    count++;
    for (uint64_t j = (uint64_t)i * i; j <= limit; j += i) composite[j] = 1;
  }
  return count;
}

const Workload kWorkloads[5] = {
    {"integer", run_integer, 40000000u, 2713122172u},
    {"float", run_float, 512u, 350019022u},
    {"sort", run_sort, 1000000u, 4032107516u},
    {"compress", run_compress, 16000000u, 183008838u},
    {"sieve", run_sieve, 12000000u, 788060u},
};

bool run_suite(double out_ms[5]) {
  bool ok = true;
  for (int i = 0; i < 5; i++) {
    const Workload &w = kWorkloads[i];
    double t0 = now_ms();
    uint32_t c = w.fn(w.size);
    out_ms[i] = now_ms() - t0;
    g_sink.fetch_xor(c, std::memory_order_relaxed);
    if (c != w.checksum) ok = false;
  }
  return ok;
}

const Workload kSmallWorkloads[5] = {
    {"integer", run_integer, 10000000u, 1591288280u},
    {"float", run_float, 192u, 18498166u},
    {"sort", run_sort, 200000u, 1670814014u},
    {"compress", run_compress, 1000000u, 11473205u},
    {"sieve", run_sieve, 2000000u, 148933u},
};

bool run_small_suite() {
  bool ok = true;
  for (const auto &w : kSmallWorkloads) {
    uint32_t c = w.fn(w.size);
    g_sink.fetch_xor(c, std::memory_order_relaxed);
    if (c != w.checksum) ok = false;
  }
  return ok;
}

bool run_throughput(int threads, const int *cpus, double duration_ms, double *out_rates) {
  std::atomic<bool> ok{true};
  std::atomic<int> ready{0};
  std::atomic<bool> go{false};
  std::vector<std::thread> pool;
  std::vector<double> rates(threads, 0.0);
  for (int t = 0; t < threads; t++) {
    pool.emplace_back([&, t] {
      if (cpus) pin_to_cpu(cpus[t]);
      ready.fetch_add(1);
      while (!go.load(std::memory_order_acquire)) std::this_thread::yield();
      double start = now_ms(), last = start;
      int done = 0;
      // Finish whole suites only; the rate uses the time the last full suite ended.
      while (last - start < duration_ms) {
        if (!run_small_suite()) { ok = false; break; }
        done++;
        last = now_ms();
      }
      rates[t] = done > 0 ? done / ((last - start) / 1000.0) : 0.0;
    });
  }
  while (ready.load() < threads) std::this_thread::yield();
  go.store(true, std::memory_order_release);
  for (auto &th : pool) th.join();
  for (int t = 0; t < threads; t++) out_rates[t] = rates[t];
  return ok;
}

bool pin_to_cpu(int cpu) {
#if defined(__linux__)
  cpu_set_t set;
  CPU_ZERO(&set);
  CPU_SET(cpu, &set);
  return sched_setaffinity(0, sizeof(set), &set) == 0;
#elif defined(_WIN32)
  // Windows numbers processors inside groups of up to 64; `cpu` is group * 64 + number.
  GROUP_AFFINITY want{};
  want.Group = (WORD)(cpu / 64);
  want.Mask = (KAFFINITY)1 << (cpu % 64);
  return SetThreadGroupAffinity(GetCurrentThread(), &want, nullptr) != 0;
#else
  (void)cpu;
  return false;
#endif
}

double run_multi(int threads, const int *cpus) {
  std::atomic<bool> ok{true};
  std::atomic<int> ready{0};
  std::atomic<bool> go{false};
  std::vector<std::thread> pool;
  for (int t = 0; t < threads; t++) {
    pool.emplace_back([&, t] {
      if (cpus) pin_to_cpu(cpus[t]);
      ready.fetch_add(1);
      while (!go.load(std::memory_order_acquire)) std::this_thread::yield();
      double ms[5];
      if (!run_suite(ms)) ok = false;
    });
  }
  while (ready.load() < threads) std::this_thread::yield();
  double t0 = now_ms();
  go.store(true, std::memory_order_release);
  for (auto &th : pool) th.join();
  double wall = now_ms() - t0;
  return ok ? wall : -1.0;
}

double memory_bandwidth_gbps(uint32_t megabytes, int reps) {
  size_t bytes = (size_t)megabytes * 1024 * 1024;
  std::unique_ptr<uint8_t[]> src(new uint8_t[bytes]), dst(new uint8_t[bytes]);
  for (size_t i = 0; i < bytes; i += 64) src[i] = (uint8_t)i;
  std::memcpy(dst.get(), src.get(), bytes);
  double best = 1e30;
  for (int r = 0; r < reps; r++) {
    double t0 = now_ms();
    std::memcpy(dst.get(), src.get(), bytes);
    best = std::min(best, now_ms() - t0);
    g_sink.fetch_xor(dst[bytes - 64 - r], std::memory_order_relaxed);
  }
  return (double)bytes * 2.0 / (std::max(best, 0.001) / 1000.0) / 1e9;
}

double memory_latency_ns(uint32_t megabytes, uint32_t steps) {
  // One pointer per 64-byte line, linked in a random single cycle (Sattolo), so prefetchers can't help.
  size_t lines = (size_t)megabytes * 1024 * 1024 / 64;
  std::vector<uint32_t> order(lines);
  for (size_t i = 0; i < lines; i++) order[i] = (uint32_t)i;
  Xs r{12345};
  for (size_t i = lines - 1; i > 0; i--) std::swap(order[i], order[r.next() % i]);
  std::unique_ptr<uint64_t[]> mem(new uint64_t[lines * 8]);
  for (size_t i = 0; i < lines; i++) mem[(size_t)order[i] * 8] = (uint64_t)order[(i + 1) % lines] * 8;
  uint64_t p = 0;
  for (uint32_t i = 0; i < steps / 4; i++) p = mem[p];  // warm up
  double t0 = now_ms();
  for (uint32_t i = 0; i < steps; i++) p = mem[p];
  double ms = now_ms() - t0;
  g_sink.fetch_xor((uint32_t)p, std::memory_order_relaxed);
  return ms * 1e6 / steps;
}

bool storage_test(const char *path, uint32_t megabytes, StorageResult *out) {
#if defined(__linux__)
  const size_t block = 1 << 20;  // 1 MiB
  void *raw = nullptr;
  if (posix_memalign(&raw, 4096, block) != 0) return false;
  std::unique_ptr<uint8_t, decltype(&free)> buf((uint8_t *)raw, &free);
  Xs r{2026};
  for (size_t i = 0; i < block; i += 4) { uint32_t v = r.next(); std::memcpy(buf.get() + i, &v, 4); }

  // O_DIRECT bypasses the page cache so the read speed is the flash, not RAM. Some file systems refuse it.
  bool direct = true;
  int fd = open(path, O_CREAT | O_TRUNC | O_RDWR | O_DIRECT, 0600);
  if (fd < 0) { direct = false; fd = open(path, O_CREAT | O_TRUNC | O_RDWR, 0600); }
  if (fd < 0) return false;

  double t0 = now_ms();
  for (uint32_t i = 0; i < megabytes; i++) {
    buf.get()[0] = (uint8_t)i;
    if (write(fd, buf.get(), block) != (ssize_t)block) { close(fd); unlink(path); return false; }
  }
  fsync(fd);
  double write_ms = now_ms() - t0;

  lseek(fd, 0, SEEK_SET);
  t0 = now_ms();
  for (uint32_t i = 0; i < megabytes; i++)
    if (read(fd, buf.get(), block) != (ssize_t)block) { close(fd); unlink(path); return false; }
  double read_ms = now_ms() - t0;

  const size_t small = 4096;
  const uint64_t blocks4k = (uint64_t)megabytes * block / small;
  const int ops = 4000;
  t0 = now_ms();
  for (int i = 0; i < ops; i++) {
    off_t off = (off_t)((((uint64_t)r.next() << 20) ^ r.next()) % blocks4k) * small;
    if (pread(fd, buf.get(), small, off) != (ssize_t)small) { close(fd); unlink(path); return false; }
  }
  double rand_ms = now_ms() - t0;
  close(fd);
  unlink(path);

  out->seq_write_mbps = megabytes / (write_ms / 1000.0);
  out->seq_read_mbps = megabytes / (read_ms / 1000.0);
  out->rand_read_iops = ops / (rand_ms / 1000.0);
  out->direct_io = direct;
  return true;
#elif defined(_WIN32)
  // The same three steps as above. FILE_FLAG_NO_BUFFERING is Windows' way past the file cache.
  const DWORD block = 1 << 20, small = 4096;
  std::unique_ptr<uint8_t, decltype(&_aligned_free)> buf((uint8_t *)_aligned_malloc(block, 4096), &_aligned_free);
  if (!buf) return false;
  Xs r{2026};
  for (size_t i = 0; i < block; i += 4) { uint32_t v = r.next(); std::memcpy(buf.get() + i, &v, 4); }

  int len = MultiByteToWideChar(CP_UTF8, 0, path, -1, nullptr, 0);
  if (len <= 0) return false;
  std::vector<wchar_t> wide(len);
  MultiByteToWideChar(CP_UTF8, 0, path, -1, wide.data(), len);
  bool direct = true;
  const DWORD flags = FILE_ATTRIBUTE_TEMPORARY | FILE_FLAG_DELETE_ON_CLOSE;
  HANDLE f = CreateFileW(wide.data(), GENERIC_READ | GENERIC_WRITE, 0, nullptr, CREATE_ALWAYS, flags | FILE_FLAG_NO_BUFFERING, nullptr);
  if (f == INVALID_HANDLE_VALUE) { direct = false; f = CreateFileW(wide.data(), GENERIC_READ | GENERIC_WRITE, 0, nullptr, CREATE_ALWAYS, flags, nullptr); }
  if (f == INVALID_HANDLE_VALUE) return false;

  DWORD moved = 0;
  double t0 = now_ms();
  for (uint32_t i = 0; i < megabytes; i++) {
    buf.get()[0] = (uint8_t)i;
    if (!WriteFile(f, buf.get(), block, &moved, nullptr) || moved != block) { CloseHandle(f); return false; }
  }
  FlushFileBuffers(f);
  double write_ms = now_ms() - t0;

  LARGE_INTEGER at{};
  SetFilePointerEx(f, at, nullptr, FILE_BEGIN);
  t0 = now_ms();
  for (uint32_t i = 0; i < megabytes; i++)
    if (!ReadFile(f, buf.get(), block, &moved, nullptr) || moved != block) { CloseHandle(f); return false; }
  double read_ms = now_ms() - t0;

  const uint64_t blocks4k = (uint64_t)megabytes * block / small;
  const int ops = 4000;
  t0 = now_ms();
  for (int i = 0; i < ops; i++) {
    at.QuadPart = (LONGLONG)((((uint64_t)r.next() << 20) ^ r.next()) % blocks4k) * small;
    if (!SetFilePointerEx(f, at, nullptr, FILE_BEGIN) || !ReadFile(f, buf.get(), small, &moved, nullptr) || moved != small) { CloseHandle(f); return false; }
  }
  double rand_ms = now_ms() - t0;
  CloseHandle(f);  // also deletes the file

  out->seq_write_mbps = megabytes / (write_ms / 1000.0);
  out->seq_read_mbps = megabytes / (read_ms / 1000.0);
  out->rand_read_iops = ops / (rand_ms / 1000.0);
  out->direct_io = direct;
  return true;
#else
  (void)path; (void)megabytes; (void)out;
  return false;
#endif
}

}  // namespace pfbench
