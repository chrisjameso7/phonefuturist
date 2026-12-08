#include "pf_map.h"

#include <atomic>
#include <chrono>
#include <cmath>
#include <cstring>
#include <queue>
#include <thread>
#include <vector>

namespace pfmap {
namespace {

constexpr int kRoutes = 40;  // sized from the CI timing on the real graph

struct Graph {
  uint32_t n = 0, e = 0;
  const int32_t *lat = nullptr, *lon = nullptr;
  const uint32_t *off = nullptr, *to = nullptr, *ds = nullptr;
};

bool parse(const uint8_t *p, size_t len, Graph &g) {
  if (len < 16 || std::memcmp(p, "PFMAP001", 8) != 0) return false;
  std::memcpy(&g.n, p + 8, 4);
  std::memcpy(&g.e, p + 12, 4);
  size_t need = 16 + (size_t)g.n * 8 + ((size_t)g.n + 1) * 4 + (size_t)g.e * 8;
  if (g.n < 2 || len < need) return false;
  // The asset is 4-byte aligned in memory (direct buffer), so the arrays can be read in place.
  const uint8_t *q = p + 16;
  g.lat = (const int32_t *)q; q += (size_t)g.n * 4;
  g.lon = (const int32_t *)q; q += (size_t)g.n * 4;
  g.off = (const uint32_t *)q; q += ((size_t)g.n + 1) * 4;
  g.to = (const uint32_t *)q; q += (size_t)g.e * 4;
  g.ds = (const uint32_t *)q;
  return g.off[g.n] == g.e;
}

inline uint32_t fnv(uint32_t h, uint32_t v) {
  for (int i = 0; i < 4; i++) { h ^= (v >> (i * 8)) & 0xFF; h *= 16777619u; }
  return h;
}

}  // namespace

uint32_t run(const uint8_t *data, size_t len) {
  Graph g;
  if (!parse(data, len, g)) return 0;
  const uint32_t n = g.n;
  // Straight-line heuristic in deciseconds at 130 km/h, from an equirectangular projection at
  // the graph's middle latitude, scaled down 2% so it never overestimates.
  double midLat = (g.lat[0] + g.lat[n - 1]) / 2.0 / 1e6;
  const double kx = 0.111319 * std::cos(midLat * 3.14159265358979323846 / 180.0), ky = 0.111132;  // metres per microdegree
  auto h = [&](uint32_t a, uint32_t b) -> uint32_t {
    double dx = (double)(g.lon[a] - g.lon[b]) * kx, dy = (double)(g.lat[a] - g.lat[b]) * ky;
    double m = std::sqrt(dx * dx + dy * dy) * 0.98;
    return (uint32_t)(m / (130.0 / 3.6) * 10.0);
  };

  std::vector<uint32_t> dist(n, UINT32_MAX), parent(n, UINT32_MAX), stamp(n, 0);
  using Item = std::pair<uint64_t, uint32_t>;  // (f << 32 | g-tiebreak, node) packed for a total order
  uint32_t check = 2166136261u, rng = 2024;
  auto next = [&] { rng = rng * 1103515245u + 12345u; return rng >> 4; };

  for (int r = 1; r <= kRoutes; r++) {
    uint32_t s = next() % n, t = next() % n;
    if (s == t) t = (t + 1) % n;
    std::priority_queue<Item, std::vector<Item>, std::greater<Item>> open;
    auto touch = [&](uint32_t v) { if (stamp[v] != (uint32_t)r) { stamp[v] = r; dist[v] = UINT32_MAX; parent[v] = UINT32_MAX; } };
    touch(s);
    dist[s] = 0;
    open.push({((uint64_t)h(s, t) << 32) | s, s});
    uint32_t settled = 0;
    while (!open.empty()) {
      auto [key, v] = open.top();
      open.pop();
      uint32_t f = (uint32_t)(key >> 32);
      if (f > dist[v] + h(v, t)) continue;  // stale entry
      settled++;
      if (v == t) break;
      for (uint32_t k = g.off[v]; k < g.off[v + 1]; k++) {
        uint32_t u = g.to[k];
        touch(u);
        uint32_t nd = dist[v] + g.ds[k];
        if (nd < dist[u]) {
          dist[u] = nd;
          parent[u] = v;
          open.push({((uint64_t)(nd + h(u, t)) << 32) | u, u});
        }
      }
    }
    // Walk the route back like turn-by-turn directions: count legs and sharp turns.
    uint32_t legs = 0, turns = 0;
    if (stamp[t] == (uint32_t)r && dist[t] != UINT32_MAX) {
      uint32_t c = t, b = parent[t];
      while (b != UINT32_MAX && parent[b] != UINT32_MAX) {
        uint32_t a = parent[b];
        int64_t x1 = (int64_t)g.lon[b] - g.lon[a], y1 = (int64_t)g.lat[b] - g.lat[a];
        int64_t x2 = (int64_t)g.lon[c] - g.lon[b], y2 = (int64_t)g.lat[c] - g.lat[b];
        int64_t dot = x1 * x2 + y1 * y2, cross = x1 * y2 - y1 * x2;
        if (dot < (cross < 0 ? -cross : cross)) turns++;  // more than 45 degrees
        legs++;
        c = b; b = a;
      }
    }
    check = fnv(check, dist[t] == UINT32_MAX || stamp[t] != (uint32_t)r ? 0xFFFFFFFFu : dist[t]);
    check = fnv(check, legs);
    check = fnv(check, turns);
    check = fnv(check, settled);
  }
  return check ? check : 1;
}

static double now_ms() {
  return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

double run_single(const uint8_t *data, size_t len, uint32_t expected) {
  double t0 = now_ms();
  uint32_t c = run(data, len);
  double ms = now_ms() - t0;
  if (c == 0) return -2.0;
  return (expected != 0 && c != expected) ? -1.0 : ms;
}

double run_parallel(const uint8_t *data, size_t len, uint32_t expected, int threads) {
  if (threads < 1) threads = 1;
  std::atomic<bool> bad{false};
  std::vector<std::thread> pool;
  double t0 = now_ms();
  for (int t = 0; t < threads; t++)
    pool.emplace_back([&] { uint32_t c = run(data, len); if (c == 0 || (expected != 0 && c != expected)) bad = true; });
  for (auto &th : pool) th.join();
  double ms = now_ms() - t0;
  return bad ? -1.0 : ms;
}

}  // namespace pfmap
