#!/usr/bin/env bash
# Rebuilds src/lib/labs/pf-bench.wasm from wasm/pf-bench.c (needs clang and wasm-ld, LLVM 16+).
set -euo pipefail
cd "$(dirname "$0")/.."
clang --target=wasm32 -O3 -nostdlib -ffreestanding -mbulk-memory -fno-builtin-memset \
  -Wl,--no-entry -Wl,--export-dynamic -Wl,--max-memory=536870912 -Wl,--strip-all \
  -o src/lib/labs/pf-bench.wasm wasm/pf-bench.c
ls -l src/lib/labs/pf-bench.wasm
