// CI check: every workload returns the web edition's checksum. Build with more than one compiler,
// because a difference between them means the code relies on something undefined.
#include <cstdio>
#include "pf_bench.h"

int main() {
  int bad = 0;
  for (const auto &w : pfbench::kWorkloads) {
    uint32_t c = w.fn(w.size);
    std::printf("%-9s %10u %s\n", w.id, c, c == w.checksum ? "ok" : "WRONG");
    if (c != w.checksum) bad++;
  }
  for (const auto &w : pfbench::kSmallWorkloads) {
    uint32_t c = w.fn(w.size);
    std::printf("small %-9s %10u %s\n", w.id, c, c == w.checksum ? "ok" : "WRONG");
    if (c != w.checksum) bad++;
  }
  double rates[4];
  if (!pfbench::run_throughput(4, nullptr, 500, rates)) bad++;
  std::printf("throughput 4 threads: %.2f %.2f %.2f %.2f suites/s\n", rates[0], rates[1], rates[2], rates[3]);
  return bad;
}
