// Checks PF Bench Full checksums and timings on the build machine (run in CI with GCC and Clang).
#include <cstdio>
#include <vector>
#include "pf_bench.h"
#include "pf_full.h"

int main(int argc, char **argv) {
  bool print = argc > 1;  // any argument: print checksums instead of checking them
  int bad = 0;
  for (const auto &t : pffull::kTests) {
    double t0 = pfbench::now_ms();
    uint32_t c = t.fn(t.size);
    double ms = pfbench::now_ms() - t0;
    std::printf("%-8s checksum %u  expected %u  %.0f ms\n", t.id, c, t.checksum, ms);
    if (!print && c != t.checksum) bad++;
  }
  // Photo edit on a synthetic 4000x3000 image.
  int w = 4000, h = 3000;
  std::vector<uint8_t> img((size_t)w * h * 4), out((size_t)(w / 2) * (h / 2) * 4);
  uint32_t s = 99;
  for (auto &b : img) { s ^= s << 13; s ^= s >> 17; s ^= s << 5; b = (uint8_t)(s >> 7); }
  double t0 = pfbench::now_ms();
  uint32_t c = pffull::photo_edit(img.data(), w, h, w * 4, out.data(), (w / 2) * 4);
  std::printf("photo    checksum %u  expected %u  %.0f ms\n", c, 895621924u, pfbench::now_ms() - t0);
  const uint32_t kPhotoChecksum = 895621924u;
  if (!print && c != kPhotoChecksum) bad++;
  if (bad) { std::printf("FAILED: %d checksum(s) wrong\n", bad); return 1; }
  std::printf("PF Bench Full selftest OK\n");
  return 0;
}
