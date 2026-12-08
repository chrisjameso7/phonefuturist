// PF Bench Full navigation: route planning on the Toronto road graph from OpenStreetMap,
// shipped in the data pack (see tools/fetch_map.py for the format). Integer-only, so every
// phone produces the same checksum for the same graph.
#pragma once
#include <cstddef>
#include <cstdint>

namespace pfmap {

// Plans kRoutes routes between fixed pairs of junctions with A* (travel time, with a
// straight-line heuristic), then walks each route back to count turns. Returns a checksum of
// the travel times and route lengths, or 0 when the graph is malformed.
uint32_t run(const uint8_t *graph, size_t len);

double run_single(const uint8_t *graph, size_t len, uint32_t expected);
double run_parallel(const uint8_t *graph, size_t len, uint32_t expected, int threads);

}  // namespace pfmap
