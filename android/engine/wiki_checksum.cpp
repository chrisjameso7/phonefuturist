// Prints the PF Bench Full Wikipedia checksum and timing for a corpus file. Used by CI to
// stamp the expected checksum into the data pack, and to time the reference machine.
#include <cstdio>
#include <fstream>
#include <iterator>
#include <string>
#include "pf_wiki.h"

int main(int argc, char **argv) {
  if (argc < 2) { std::fprintf(stderr, "usage: wiki_checksum <corpus.txt>\n"); return 2; }
  std::ifstream f(argv[1], std::ios::binary);
  std::string s((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
  uint32_t a = pfwiki::run(s.data(), s.size()), b = pfwiki::run(s.data(), s.size());
  if (a != b) { std::fprintf(stderr, "not deterministic\n"); return 1; }
  double ms = pfwiki::run_single(s.data(), s.size(), a);
  std::printf("%u %.1f\n", a, ms);
  return 0;
}
