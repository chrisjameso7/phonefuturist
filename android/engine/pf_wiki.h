// PF Bench Full: search-engine style work on real Wikipedia text shipped in the data pack.
// Integer-only, so every phone produces the same checksum for the same text.
#pragma once
#include <cstddef>
#include <cstdint>

namespace pfwiki {

// Articles in `data` are separated by the byte 0x1E. The run tokenises every article
// (lower-cased ASCII, UTF-8 bytes kept as letters), builds an inverted index with term
// frequencies, then answers 3000 generated queries with TF-IDF top-10 ranking and pulls a
// snippet around the best match. Returns a checksum of the vocabulary, postings and results.
uint32_t run(const char *data, size_t len);

// One run on this thread: ms, or negative when the checksum isn't `expected` (0 skips the check).
double run_single(const char *data, size_t len, uint32_t expected);
// `threads` runs at once on the same text. Wall ms, negative when any checksum is wrong.
double run_parallel(const char *data, size_t len, uint32_t expected, int threads);

}  // namespace pfwiki
