/*
 * PF Bench Lite CPU and memory workloads, compiled to WebAssembly.
 * Freestanding C: no libc. Each run_* export does a fixed amount of work and
 * returns a checksum so the engine cannot skip it and results can be verified.
 * Build: scripts/build-pf-bench-wasm.sh
 */
typedef unsigned int u32;
typedef unsigned long long u64;
typedef unsigned char u8;

extern u8 __heap_base;
static u8 *heap_top = 0;

static void heap_reset(void) { heap_top = &__heap_base; }

static void *alloc(u32 bytes) {
  if (!heap_top) heap_reset();
  u8 *p = (u8 *)(((u32)heap_top + 15u) & ~15u);
  u32 end = (u32)p + bytes;
  u32 have = (u32)__builtin_wasm_memory_size(0) * 65536u;
  if (end > have) {
    u32 pages = (end - have + 65535u) / 65536u;
    if (__builtin_wasm_memory_grow(0, pages) == (__SIZE_TYPE__)-1) return 0;
  }
  heap_top = (u8 *)end;
  return p;
}

static u32 xs_state;
static u32 xs(void) { u32 x = xs_state; x ^= x << 13; x ^= x >> 17; x ^= x << 5; return xs_state = x; }

/* 1. Integer: hash mixing, like checksums and hash tables. */
__attribute__((export_name("run_integer"))) u32 run_integer(u32 rounds) {
  u32 a = 0x9e3779b9u, b = 0x85ebca6bu, h = 0;
  for (u32 i = 0; i < rounds; i++) {
    a = (a ^ (a >> 16)) * 0x7feb352du;
    b = b + a * 0x846ca68bu;
    h ^= (a >> 7) ^ (b << 3);
  }
  return h;
}

/* 2. Floating point: dense matrix multiply, like image and ML kernels. */
__attribute__((export_name("run_float"))) u32 run_float(u32 n) {
  heap_reset();
  double *a = alloc(n * n * 8), *b = alloc(n * n * 8), *c = alloc(n * n * 8);
  if (!a || !b || !c) return 0;
  xs_state = 42;
  for (u32 i = 0; i < n * n; i++) { a[i] = (double)(xs() % 1000) / 997.0; b[i] = (double)(xs() % 1000) / 991.0; c[i] = 0; }
  for (u32 i = 0; i < n; i++)
    for (u32 k = 0; k < n; k++) {
      double aik = a[i * n + k];
      for (u32 j = 0; j < n; j++) c[i * n + j] += aik * b[k * n + j];
    }
  double sum = 0;
  for (u32 i = 0; i < n * n; i += 97) sum += c[i];
  return (u32)(u64)(sum * 1000.0);
}

/* 3. Sorting: quicksort on random integers, like databases and file lists. */
static void qsort_u32(u32 *v, int lo, int hi) {
  while (hi - lo > 16) {
    u32 x = v[lo], y = v[(lo + hi) >> 1], z = v[hi];
    u32 pivot = x < y ? (y < z ? y : (x < z ? z : x)) : (x < z ? x : (y < z ? z : y));
    int i = lo, j = hi;
    while (i <= j) {
      while (v[i] < pivot) i++;
      while (v[j] > pivot) j--;
      if (i <= j) { u32 t = v[i]; v[i] = v[j]; v[j] = t; i++; j--; }
    }
    if (j - lo < hi - i) { qsort_u32(v, lo, j); lo = i; } else { qsort_u32(v, i, hi); hi = j; }
  }
  for (int i = lo + 1; i <= hi; i++) { u32 t = v[i]; int j = i - 1; while (j >= lo && v[j] > t) { v[j + 1] = v[j]; j--; } v[j + 1] = t; }
}
__attribute__((export_name("run_sort"))) u32 run_sort(u32 count) {
  heap_reset();
  u32 *v = alloc(count * 4);
  if (!v) return 0;
  xs_state = 7;
  for (u32 i = 0; i < count; i++) v[i] = xs();
  qsort_u32(v, 0, (int)count - 1);
  u32 check = 0;
  for (u32 i = 1; i < count; i++) if (v[i - 1] > v[i]) return 0;
  for (u32 i = 0; i < count; i += 1009) check += v[i] >> 8;
  return check;
}

/* 4. Compression: LZ77 with a hash table, like zip and image formats. */
__attribute__((export_name("run_compress"))) u32 run_compress(u32 size) {
  heap_reset();
  u8 *src = alloc(size);
  u32 *table = alloc(65536 * 4);
  if (!src || !table) return 0;
  static const char words[] = "phone chip core cache battery display pixel camera sensor modem leak launch silicon thermal ";
  xs_state = 99;
  for (u32 i = 0; i < size;) {
    u32 start = xs() % (sizeof(words) - 12);
    for (u32 k = 0; k < 8 + (xs() & 7) && i < size; k++) src[i++] = (u8)words[start + k];
  }
  for (u32 i = 0; i < 65536; i++) table[i] = 0xffffffffu;
  u32 out = 0, i = 0, matches = 0;
  while (i + 4 < size) {
    u32 seq = (u32)src[i] | (u32)src[i + 1] << 8 | (u32)src[i + 2] << 16 | (u32)src[i + 3] << 24;
    u32 h = (seq * 2654435761u) >> 16;
    u32 cand = table[h];
    table[h] = i;
    if (cand != 0xffffffffu && i - cand < 65536 && src[cand] == src[i] && src[cand + 1] == src[i + 1] && src[cand + 2] == src[i + 2] && src[cand + 3] == src[i + 3]) {
      u32 len = 4;
      while (i + len < size && len < 258 && src[cand + len] == src[i + len]) len++;
      out += 3; matches++; i += len;
    } else { out += 1; i++; }
  }
  return out * 31u + matches;
}

/* 5. Primes: sieve of Eratosthenes, memory-bound integer work. */
__attribute__((export_name("run_sieve"))) u32 run_sieve(u32 limit) {
  heap_reset();
  u8 *composite = alloc(limit + 1);
  if (!composite) return 0;
  __builtin_memset(composite, 0, limit + 1);
  u32 count = 0;
  for (u32 i = 2; i <= limit; i++) {
    if (composite[i]) continue;
    count++;
    for (u64 j = (u64)i * i; j <= limit; j += i) composite[j] = 1;
  }
  return count;
}

/* Memory bandwidth: allocate two buffers once, then time repeated copies from JS. */
static u8 *mem_src, *mem_dst;
static u32 mem_bytes;
__attribute__((export_name("mem_setup"))) u32 mem_setup(u32 megabytes) {
  heap_reset();
  mem_bytes = megabytes * 1024u * 1024u;
  mem_src = alloc(mem_bytes);
  mem_dst = alloc(mem_bytes);
  if (!mem_src || !mem_dst) return 0;
  for (u32 i = 0; i < mem_bytes; i += 64) mem_src[i] = (u8)i;
  __builtin_memcpy(mem_dst, mem_src, mem_bytes);
  return 1;
}
__attribute__((export_name("mem_copy"))) u32 mem_copy(void) {
  __builtin_memcpy(mem_dst, mem_src, mem_bytes);
  return mem_dst[mem_bytes - 64];
}
