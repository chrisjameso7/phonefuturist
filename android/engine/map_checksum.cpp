// Prints the PF Bench Full navigation checksum and timing for a graph file (used by CI).
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <vector>
#include "pf_map.h"

int main(int argc, char **argv) {
  if (argc < 2) { std::fprintf(stderr, "usage: map_checksum <toronto.graph>\n"); return 2; }
  std::ifstream f(argv[1], std::ios::binary);
  std::vector<char> raw((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
  std::vector<uint32_t> aligned((raw.size() + 3) / 4);
  std::memcpy(aligned.data(), raw.data(), raw.size());
  const uint8_t *p = (const uint8_t *)aligned.data();
  uint32_t a = pfmap::run(p, raw.size()), b = pfmap::run(p, raw.size());
  if (a == 0 || a != b) { std::fprintf(stderr, "bad graph or not deterministic\n"); return 1; }
  std::printf("%u %.1f\n", a, pfmap::run_single(p, raw.size(), a));
  return 0;
}
