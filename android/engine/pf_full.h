// PF Bench Full: heavier, real-world style workloads. Portable C++ like pf_bench.h.
// Physics and text are self-contained and return fixed checksums (checked in CI on GCC and Clang).
// The photo edit runs on real photos shipped in the app's data pack.
#pragma once
#include <cstdint>

namespace pffull {

// 2D rigid-body physics: discs in a box with gravity, a uniform-grid broad phase and
// collision response, like a game's physics step. Returns a checksum of final positions.
uint32_t run_physics(uint32_t steps);

// Text and data: builds an English-like corpus of `bytes`, then counts word frequencies in a
// hash table, searches it for phrases, writes every sentence out as JSON and parses it back.
uint32_t run_text(uint32_t bytes);

struct Test { const char *id; uint32_t (*fn)(uint32_t); uint32_t size; uint32_t checksum; };
extern const Test kTests[2];  // physics, text

// One run on the calling thread: ms, or a negative value when the checksum is wrong.
double run_single(int test);
// `threads` copies at once (one per core). Wall ms, or negative when any checksum is wrong.
double run_parallel(int test, int threads);

// Photo edit on an RGBA_8888 image in place, like an editor applying a look: tone curve and
// saturation, a soft blur (three box passes), then a 2x downscale into `out` (w/2 x h/2).
// Strides are in bytes. Returns a checksum of `out`.
uint32_t photo_edit(uint8_t *px, int w, int h, int stride, uint8_t *out, int out_stride);

}  // namespace pffull
