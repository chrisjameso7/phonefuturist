#include "pf_wiki.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstring>
#include <string>
#include <thread>
#include <vector>

namespace pfwiki {
namespace {

constexpr int kQueries = 3000;

inline uint32_t fnv(uint32_t h, uint32_t v) {
  for (int i = 0; i < 4; i++) { h ^= (v >> (i * 8)) & 0xFF; h *= 16777619u; }
  return h;
}

inline bool is_word(unsigned char c) { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c >= 0x80; }
inline unsigned char lower(unsigned char c) { return (c >= 'A' && c <= 'Z') ? c + 32 : c; }

// Open-addressing table from word to term id. Words are stored lower-cased in one arena.
struct Vocab {
  std::vector<uint32_t> slots;  // term id + 1, 0 = empty
  std::vector<uint32_t> hashes;
  std::vector<uint32_t> start, length;
  std::string arena;
  explicit Vocab(size_t cap) : slots(cap, 0) {}
  uint32_t find_or_add(const unsigned char *w, uint32_t n) {
    uint32_t h = 2166136261u;
    for (uint32_t i = 0; i < n; i++) { h ^= lower(w[i]); h *= 16777619u; }
    size_t mask = slots.size() - 1, i = h & mask;
    while (true) {
      uint32_t s = slots[i];
      if (s == 0) break;
      uint32_t id = s - 1;
      if (hashes[id] == h && length[id] == n) {
        const char *a = arena.data() + start[id];
        bool same = true;
        for (uint32_t k = 0; k < n && same; k++) same = (unsigned char)a[k] == lower(w[k]);
        if (same) return id;
      }
      i = (i + 1) & mask;
    }
    if (hashes.size() * 2 >= slots.size()) { grow(); return find_or_add(w, n); }
    uint32_t id = (uint32_t)hashes.size();
    hashes.push_back(h); start.push_back((uint32_t)arena.size()); length.push_back(n);
    for (uint32_t k = 0; k < n; k++) arena.push_back((char)lower(w[k]));
    slots[i] = id + 1;
    return id;
  }
  void grow() {
    std::vector<uint32_t> bigger(slots.size() * 2, 0);
    size_t mask = bigger.size() - 1;
    for (uint32_t id = 0; id < hashes.size(); id++) {
      size_t i = hashes[id] & mask;
      while (bigger[i]) i = (i + 1) & mask;
      bigger[i] = id + 1;
    }
    slots.swap(bigger);
  }
};

struct Posting { uint32_t doc, tf, first; };

}  // namespace

uint32_t run(const char *data, size_t len) {
  const unsigned char *p = (const unsigned char *)data;
  Vocab vocab(1 << 16);
  std::vector<std::vector<Posting>> postings;
  std::vector<uint32_t> docStart, docLen;  // byte ranges
  std::vector<uint32_t> docTokens;
  uint32_t h = 2166136261u;

  // 1. Tokenise and index, one article at a time.
  size_t i = 0;
  uint32_t doc = 0;
  std::vector<uint32_t> seenInDoc;  // term -> doc+1 of the last doc that touched it
  while (i < len) {
    size_t end = i;
    while (end < len && p[end] != 0x1E) end++;
    docStart.push_back((uint32_t)i); docLen.push_back((uint32_t)(end - i));
    uint32_t tokens = 0;
    size_t j = i;
    while (j < end) {
      while (j < end && !is_word(p[j])) j++;
      size_t w = j;
      while (j < end && is_word(p[j])) j++;
      if (j > w && j - w <= 40) {
        uint32_t id = vocab.find_or_add(p + w, (uint32_t)(j - w));
        if (id >= postings.size()) { postings.resize(id + 1); seenInDoc.resize(id + 1, 0); }
        if (seenInDoc[id] != doc + 1) { seenInDoc[id] = doc + 1; postings[id].push_back({doc, 1, (uint32_t)(w - i)}); }
        else postings[id].back().tf++;
        tokens++;
      }
    }
    docTokens.push_back(tokens);
    h = fnv(h, tokens);
    doc++;
    i = end + 1;
  }
  const uint32_t docs = doc, terms = (uint32_t)postings.size();
  h = fnv(h, docs); h = fnv(h, terms);
  if (docs == 0 || terms == 0) return h;

  // 2. Queries: 2-3 terms from the mid-frequency vocabulary, chosen by a fixed generator.
  std::vector<uint32_t> mid;
  for (uint32_t t = 0; t < terms; t++) {
    uint32_t df = (uint32_t)postings[t].size();
    if (df >= 3 && df * 4 <= docs * 3 && vocab.length[t] >= 4) mid.push_back(t);
  }
  if (mid.empty()) return h;
  uint32_t rng = 12345;
  auto next = [&] { rng = rng * 1103515245u + 12345u; return rng >> 8; };
  std::vector<uint64_t> score(docs);
  std::vector<uint32_t> touched;
  for (int q = 0; q < kQueries; q++) {
    int nterms = 2 + (int)(next() % 2);
    uint32_t qt[3];
    for (int k = 0; k < nterms; k++) qt[k] = mid[next() % mid.size()];
    touched.clear();
    for (int k = 0; k < nterms; k++) {
      const auto &pl = postings[qt[k]];
      // idf in fixed point: docs * 4096 / df, tf normalised by article length.
      uint64_t idf = (uint64_t)docs * 4096 / pl.size();
      for (const Posting &ps : pl) {
        if (score[ps.doc] == 0) touched.push_back(ps.doc);
        score[ps.doc] += idf * ps.tf * 1000 / (docTokens[ps.doc] + 100) + 1;
      }
    }
    // Top 10, ties by lower doc id.
    size_t k10 = std::min<size_t>(10, touched.size());
    std::partial_sort(touched.begin(), touched.begin() + k10, touched.end(), [&](uint32_t a, uint32_t b) {
      return score[a] != score[b] ? score[a] > score[b] : a < b;
    });
    for (size_t r = 0; r < k10; r++) { h = fnv(h, touched[r]); h = fnv(h, (uint32_t)(score[touched[r]] & 0xFFFFFFFFu)); }
    // Snippet: 160 bytes around the first match of the first term in the best article,
    // folded into the checksum the way a results page would copy it out.
    if (k10 > 0) {
      uint32_t best = touched[0];
      const auto &pl = postings[qt[0]];
      auto it = std::lower_bound(pl.begin(), pl.end(), best, [](const Posting &a, uint32_t d) { return a.doc < d; });
      uint32_t off = (it != pl.end() && it->doc == best) ? it->first : 0;
      uint32_t from = off > 80 ? off - 80 : 0;
      uint32_t to = std::min(docLen[best], from + 160);
      const unsigned char *s = p + docStart[best];
      for (uint32_t b = from; b < to; b++) h = (h ^ lower(s[b])) * 16777619u;
    }
    for (uint32_t d : touched) score[d] = 0;
  }
  return h;
}

static double now_ms() {
  return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

double run_single(const char *data, size_t len, uint32_t expected) {
  double t0 = now_ms();
  uint32_t c = run(data, len);
  double ms = now_ms() - t0;
  return (expected != 0 && c != expected) ? -1.0 : ms;
}

double run_parallel(const char *data, size_t len, uint32_t expected, int threads) {
  if (threads < 1) threads = 1;
  std::atomic<bool> bad{false};
  std::vector<std::thread> pool;
  double t0 = now_ms();
  for (int t = 0; t < threads; t++)
    pool.emplace_back([&] { if (expected != 0 && run(data, len) != expected) bad = true; else if (expected == 0) run(data, len); });
  for (auto &th : pool) th.join();
  double ms = now_ms() - t0;
  return bad ? -1.0 : ms;
}

}  // namespace pfwiki
