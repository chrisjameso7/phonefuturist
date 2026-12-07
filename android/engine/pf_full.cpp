// PF Bench Full workloads. Plain C++17, no platform APIs, deterministic floating point
// (build with -ffp-contract=off and no fast-math) so checksums match on every chip and compiler.
#include "pf_full.h"
#include "pf_bench.h"

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstring>
#include <string>
#include <thread>
#include <vector>

namespace pffull {
namespace {

struct Rng {
  uint32_t s;
  explicit Rng(uint32_t seed) : s(seed) {}
  uint32_t next() { s ^= s << 13; s ^= s >> 17; s ^= s << 5; return s; }
  float unit() { return (next() >> 8) * (1.0f / 16777216.0f); }
};

inline uint32_t fnv(uint32_t h, uint32_t v) {
  for (int i = 0; i < 4; i++) { h ^= (v >> (i * 8)) & 0xff; h *= 16777619u; }
  return h;
}

}  // namespace

// ---------------------------------------------------------------- physics

uint32_t run_physics(uint32_t steps) {
  const int N = 3000;
  const float W = 80.0f, H = 80.0f, R = 0.5f, D = 2 * R, dt = 1.0f / 120.0f;
  const int GX = 80, GY = 80;  // cell = 1.0 = diameter
  std::vector<float> px(N), py(N), vx(N), vy(N);
  Rng r(1234567u);
  for (int i = 0; i < N; i++) {
    px[i] = 1.0f + (i % 60) * 1.3f + r.unit() * 0.2f;
    py[i] = 1.0f + (i / 60) * 1.3f + r.unit() * 0.2f;
    vx[i] = (r.unit() - 0.5f) * 8.0f;
    vy[i] = (r.unit() - 0.5f) * 8.0f;
  }
  std::vector<int> cellCount(GX * GY + 1), cellStart(GX * GY + 1), order(N), cellOf(N);
  for (uint32_t s = 0; s < steps; s++) {
    for (int i = 0; i < N; i++) {
      vy[i] -= 9.8f * dt;
      px[i] += vx[i] * dt;
      py[i] += vy[i] * dt;
      if (px[i] < R) { px[i] = R; vx[i] = -vx[i] * 0.8f; }
      if (px[i] > W - R) { px[i] = W - R; vx[i] = -vx[i] * 0.8f; }
      if (py[i] < R) { py[i] = R; vy[i] = -vy[i] * 0.8f; }
      if (py[i] > H - R) { py[i] = H - R; vy[i] = -vy[i] * 0.8f; }
    }
    // Broad phase: counting sort into grid cells.
    std::fill(cellCount.begin(), cellCount.end(), 0);
    for (int i = 0; i < N; i++) {
      int cx = std::min(GX - 1, (int)px[i]), cy = std::min(GY - 1, (int)py[i]);
      cellOf[i] = cy * GX + cx;
      cellCount[cellOf[i]]++;
    }
    int acc = 0;
    for (int c = 0; c < GX * GY; c++) { cellStart[c] = acc; acc += cellCount[c]; }
    cellStart[GX * GY] = acc;
    std::vector<int> &fill = cellCount;
    for (int c = 0; c < GX * GY; c++) fill[c] = cellStart[c];
    for (int i = 0; i < N; i++) order[fill[cellOf[i]]++] = i;
    // Narrow phase and response.
    for (int i = 0; i < N; i++) {
      int cx = cellOf[i] % GX, cy = cellOf[i] / GX;
      for (int oy = -1; oy <= 1; oy++) {
        int ny = cy + oy;
        if (ny < 0 || ny >= GY) continue;
        for (int ox = -1; ox <= 1; ox++) {
          int nx = cx + ox;
          if (nx < 0 || nx >= GX) continue;
          int c = ny * GX + nx;
          for (int k = cellStart[c]; k < cellStart[c + 1]; k++) {
            int j = order[k];
            if (j <= i) continue;
            float dx = px[j] - px[i], dy = py[j] - py[i];
            float d2 = dx * dx + dy * dy;
            if (d2 >= D * D || d2 < 1e-12f) continue;
            float d = std::sqrt(d2);
            float nxn = dx / d, nyn = dy / d;
            float push = (D - d) * 0.5f;
            px[i] -= nxn * push; py[i] -= nyn * push;
            px[j] += nxn * push; py[j] += nyn * push;
            float rel = (vx[j] - vx[i]) * nxn + (vy[j] - vy[i]) * nyn;
            if (rel < 0) {
              float imp = -0.9f * rel;  // (1 + e) / 2 with e = 0.8, equal masses
              vx[i] -= imp * nxn; vy[i] -= imp * nyn;
              vx[j] += imp * nxn; vy[j] += imp * nyn;
            }
          }
        }
      }
    }
  }
  uint32_t h = 2166136261u;
  for (int i = 0; i < N; i++) {
    h = fnv(h, (uint32_t)(int32_t)(px[i] * 1000.0f));
    h = fnv(h, (uint32_t)(int32_t)(py[i] * 1000.0f));
  }
  return h;
}

// ---------------------------------------------------------------- text and data

namespace {

const char *const kWords[] = {
  "the", "of", "and", "to", "in", "phone", "chip", "battery", "camera", "display", "is", "that", "for",
  "with", "new", "on", "as", "it", "this", "by", "are", "be", "from", "at", "performance", "design",
  "sensor", "screen", "price", "launch", "update", "software", "android", "memory", "storage", "thermal",
  "core", "speed", "light", "image", "video", "power", "charging", "network", "signal", "glass", "frame",
  "model", "series", "market", "users", "review", "test", "score", "build", "quality", "silicon", "process",
  "foldable", "hinge", "lens", "zoom", "night", "color", "toronto", "lagos", "engineer", "factory",
};
constexpr int kWordCount = sizeof(kWords) / sizeof(kWords[0]);

std::string make_corpus(uint32_t bytes) {
  std::string s;
  s.reserve(bytes + 256);
  Rng r(424242u);
  bool start = true;
  int inSentence = 0;
  while (s.size() < bytes) {
    // Zipf-like: small indexes far more often.
    uint32_t a = r.next() % kWordCount, b = r.next() % kWordCount;
    const char *w = kWords[(a * b) / kWordCount];
    if (start) {
      s.push_back((char)(w[0] - 32 * (w[0] >= 'a' && w[0] <= 'z')));
      s.append(w + 1);
      start = false;
    } else {
      s.append(w);
    }
    inSentence++;
    uint32_t p = r.next() % 100;
    if (inSentence > 4 && p < 12) { s.append(". "); start = true; inSentence = 0; }
    else if (p < 17) s.append(", ");
    else s.push_back(' ');
  }
  s.append(".");
  return s;
}

uint32_t horspool_count(const std::string &text, const std::string &pat) {
  int m = (int)pat.size(), n = (int)text.size();
  int shift[256];
  for (int &v : shift) v = m;
  for (int i = 0; i < m - 1; i++) shift[(uint8_t)pat[i]] = m - 1 - i;
  uint32_t count = 0;
  int i = 0;
  while (i <= n - m) {
    int j = m - 1;
    while (j >= 0 && text[i + j] == pat[j]) j--;
    if (j < 0) count++;
    i += shift[(uint8_t)text[i + m - 1]];
  }
  return count;
}

}  // namespace

uint32_t run_text(uint32_t bytes) {
  std::string text = make_corpus(bytes);
  uint32_t h = 2166136261u;

  // 1. Word frequencies in an open-addressing hash table.
  const uint32_t TABLE = 1 << 12;
  std::vector<std::string> keys(TABLE);
  std::vector<uint32_t> counts(TABLE, 0);
  std::string word;
  uint32_t totalWords = 0;
  for (size_t i = 0; i <= text.size(); i++) {
    char c = i < text.size() ? text[i] : ' ';
    if (c >= 'A' && c <= 'Z') c += 32;
    if (c >= 'a' && c <= 'z') { word.push_back(c); continue; }
    if (word.empty()) continue;
    uint32_t k = 2166136261u;
    for (char ch : word) { k ^= (uint8_t)ch; k *= 16777619u; }
    uint32_t slot = k & (TABLE - 1);
    while (!keys[slot].empty() && keys[slot] != word) slot = (slot + 1) & (TABLE - 1);
    if (keys[slot].empty()) keys[slot] = word;
    counts[slot]++;
    totalWords++;
    word.clear();
  }
  std::vector<std::pair<uint32_t, std::string>> top;
  for (uint32_t s = 0; s < TABLE; s++) if (counts[s]) top.emplace_back(counts[s], keys[s]);
  std::partial_sort(top.begin(), top.begin() + std::min<size_t>(10, top.size()), top.end(),
                    [](const auto &a, const auto &b) { return a.first != b.first ? a.first > b.first : a.second < b.second; });
  h = fnv(h, totalWords);
  for (size_t i = 0; i < std::min<size_t>(10, top.size()); i++) {
    h = fnv(h, top[i].first);
    for (char ch : top[i].second) h = fnv(h, (uint8_t)ch);
  }

  // 2. Phrase search.
  const char *phrases[] = {"camera and", "the phone", "battery life", "night video", "silicon process",
                           "Toronto", "chip, ", "review of the"};
  for (const char *p : phrases) h = fnv(h, horspool_count(text, p));

  // 3. Every sentence to JSON, then parse it back.
  std::string json;
  json.reserve(text.size() * 2);
  json.push_back('[');
  uint32_t id = 0;
  size_t start = 0;
  while (start < text.size()) {
    size_t end = text.find('.', start);
    if (end == std::string::npos) end = text.size();
    uint32_t words = 1;
    for (size_t i = start; i < end; i++) words += text[i] == ' ';
    if (id) json.push_back(',');
    json += "{\"id\":" + std::to_string(id) + ",\"len\":" + std::to_string(end - start) +
            ",\"words\":" + std::to_string(words) + ",\"text\":\"";
    json.append(text, start, end - start);
    json += "\"}";
    id++;
    start = end + 2;
  }
  json.push_back(']');

  uint64_t sumId = 0, sumLen = 0, sumWords = 0;
  uint32_t textHash = 2166136261u, records = 0;
  size_t i = 0;
  auto readNumber = [&](size_t &p) { uint64_t v = 0; while (json[p] >= '0' && json[p] <= '9') v = v * 10 + (json[p++] - '0'); return v; };
  while (i < json.size()) {
    if (json[i] != '"') { i++; continue; }
    size_t keyStart = ++i;
    while (json[i] != '"') i++;
    std::string key(json, keyStart, i - keyStart);
    i += 2;  // closing quote and colon
    if (key == "text") {
      i++;
      while (json[i] != '"') { textHash ^= (uint8_t)json[i++]; textHash *= 16777619u; }
      i++;
      records++;
    } else {
      uint64_t v = readNumber(i);
      if (key == "id") sumId += v; else if (key == "len") sumLen += v; else if (key == "words") sumWords += v;
    }
  }
  h = fnv(h, records);
  h = fnv(h, (uint32_t)sumId);
  h = fnv(h, (uint32_t)sumLen);
  h = fnv(h, (uint32_t)sumWords);
  h = fnv(h, textHash);
  return h;
}

// Checksums are filled in from the selftest (GCC and Clang must agree).
const Test kTests[2] = {
  {"physics", run_physics, 900, 3864979481u},
  {"text", run_text, 12000000, 3798641288u},
};

double run_single(int test) {
  const Test &t = kTests[test];
  double t0 = pfbench::now_ms();
  uint32_t c = t.fn(t.size);
  double ms = pfbench::now_ms() - t0;
  return c == t.checksum ? ms : -1.0;
}

double run_parallel(int test, int threads) {
  const Test &t = kTests[test];
  std::atomic<bool> ok{true};
  std::vector<std::thread> pool;
  double t0 = pfbench::now_ms();
  for (int k = 0; k < threads; k++)
    pool.emplace_back([&] { if (t.fn(t.size) != t.checksum) ok = false; });
  for (auto &th : pool) th.join();
  double ms = pfbench::now_ms() - t0;
  return ok ? ms : -1.0;
}

// ---------------------------------------------------------------- photo edit

namespace {

void box_rows(uint8_t *px, int w, int h, int stride, int rad, std::vector<uint32_t> &tmp) {
  tmp.resize((size_t)w * 4);
  for (int y = 0; y < h; y++) {
    uint8_t *row = px + (size_t)y * stride;
    for (int x = 0; x < w * 4; x++) tmp[x] = row[x];
    for (int ch = 0; ch < 3; ch++) {
      uint32_t sum = 0;
      for (int x = -rad; x <= rad; x++) sum += tmp[std::clamp(x, 0, w - 1) * 4 + ch];
      for (int x = 0; x < w; x++) {
        row[x * 4 + ch] = (uint8_t)(sum / (2 * rad + 1));
        sum += tmp[std::min(x + rad + 1, w - 1) * 4 + ch];
        sum -= tmp[std::max(x - rad, 0) * 4 + ch];
      }
    }
  }
}

void box_cols(uint8_t *px, int w, int h, int stride, int rad, std::vector<uint32_t> &tmp) {
  // Processes 16 columns at a time so each row read is a cache line, like a real filter would.
  const int B = 16;
  tmp.resize((size_t)h * B * 4);
  for (int x0 = 0; x0 < w; x0 += B) {
    int bw = std::min(B, w - x0);
    for (int y = 0; y < h; y++) {
      const uint8_t *p = px + (size_t)y * stride + x0 * 4;
      for (int k = 0; k < bw * 4; k++) tmp[(size_t)y * B * 4 + k] = p[k];
    }
    for (int k = 0; k < bw * 4; k++) {
      if ((k & 3) == 3) continue;  // alpha untouched
      uint32_t sum = 0;
      for (int y = -rad; y <= rad; y++) sum += tmp[(size_t)std::clamp(y, 0, h - 1) * B * 4 + k];
      for (int y = 0; y < h; y++) {
        px[(size_t)y * stride + x0 * 4 + k] = (uint8_t)(sum / (2 * rad + 1));
        sum += tmp[(size_t)std::min(y + rad + 1, h - 1) * B * 4 + k];
        sum -= tmp[(size_t)std::max(y - rad, 0) * B * 4 + k];
      }
    }
  }
}

}  // namespace

uint32_t photo_edit(uint8_t *px, int w, int h, int stride, uint8_t *out, int out_stride) {
  // Tone curve (gentle S) and +20% saturation, integer only.
  uint8_t lut[256];
  for (int i = 0; i < 256; i++) {
    int x = i - 128;
    int v = 128 + x + (x * (128 - (x < 0 ? -x : x))) / 256;
    lut[i] = (uint8_t)std::clamp(v, 0, 255);
  }
  for (int y = 0; y < h; y++) {
    uint8_t *row = px + (size_t)y * stride;
    for (int x = 0; x < w; x++) {
      uint8_t *p = row + x * 4;
      int r = lut[p[0]], g = lut[p[1]], b = lut[p[2]];
      int l = (r * 77 + g * 150 + b * 29) >> 8;
      p[0] = (uint8_t)std::clamp(l + ((r - l) * 307 >> 8), 0, 255);
      p[1] = (uint8_t)std::clamp(l + ((g - l) * 307 >> 8), 0, 255);
      p[2] = (uint8_t)std::clamp(l + ((b - l) * 307 >> 8), 0, 255);
    }
  }
  // Soft blur: three box passes approximate a Gaussian.
  std::vector<uint32_t> tmp;
  for (int pass = 0; pass < 3; pass++) {
    box_rows(px, w, h, stride, 2, tmp);
    box_cols(px, w, h, stride, 2, tmp);
  }
  // 2x downscale.
  int ow = w / 2, oh = h / 2;
  uint32_t hsh = 2166136261u;
  for (int y = 0; y < oh; y++) {
    const uint8_t *a = px + (size_t)(2 * y) * stride, *b = a + stride;
    uint8_t *o = out + (size_t)y * out_stride;
    for (int x = 0; x < ow; x++) {
      for (int ch = 0; ch < 4; ch++)
        o[x * 4 + ch] = (uint8_t)((a[x * 8 + ch] + a[x * 8 + 4 + ch] + b[x * 8 + ch] + b[x * 8 + 4 + ch] + 2) >> 2);
    }
    hsh = fnv(hsh, o[(y * 7 % ow) * 4] | (o[(y * 7 % ow) * 4 + 1] << 8) | (o[(y * 7 % ow) * 4 + 2] << 16));
  }
  return hsh;
}

}  // namespace pffull
