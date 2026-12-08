// JNI bridge for PF Bench Full (com.phonefuturist.labs.bench.NativeEngine).
#include <jni.h>
#include <android/bitmap.h>
#include "pf_full.h"
#include "pf_wiki.h"
#include "pf_map.h"

#define FN(name) Java_com_phonefuturist_labs_bench_NativeEngine_##name

extern "C" {

JNIEXPORT jdouble JNICALL FN(fullSingle)(JNIEnv *, jobject, jint test) { return pffull::run_single(test); }

JNIEXPORT jdouble JNICALL FN(fullParallel)(JNIEnv *, jobject, jint test, jint threads) {
  return pffull::run_parallel(test, threads);
}

// Edits `src` (RGBA_8888, changed in place) into `dst` (half size). Returns the checksum, or 0 on failure.
JNIEXPORT jint JNICALL FN(photoEdit)(JNIEnv *env, jobject, jobject src, jobject dst) {
  AndroidBitmapInfo si, di;
  if (AndroidBitmap_getInfo(env, src, &si) || AndroidBitmap_getInfo(env, dst, &di)) return 0;
  if (si.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || di.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return 0;
  if (di.width < si.width / 2 || di.height < si.height / 2) return 0;
  void *sp = nullptr, *dp = nullptr;
  if (AndroidBitmap_lockPixels(env, src, &sp)) return 0;
  if (AndroidBitmap_lockPixels(env, dst, &dp)) { AndroidBitmap_unlockPixels(env, src); return 0; }
  uint32_t c = pffull::photo_edit((uint8_t *)sp, (int)si.width, (int)si.height, (int)si.stride,
                                  (uint8_t *)dp, (int)di.stride);
  AndroidBitmap_unlockPixels(env, dst);
  AndroidBitmap_unlockPixels(env, src);
  return (jint)c;
}

// Wikipedia search test on a direct ByteBuffer holding the corpus. ms, negative on a wrong checksum.
JNIEXPORT jdouble JNICALL FN(wikiSingle)(JNIEnv *env, jobject, jobject buf, jint len, jint expected) {
  auto *p = (const char *)env->GetDirectBufferAddress(buf);
  if (!p || len <= 0) return -2.0;
  return pfwiki::run_single(p, (size_t)len, (uint32_t)expected);
}

JNIEXPORT jdouble JNICALL FN(wikiParallel)(JNIEnv *env, jobject, jobject buf, jint len, jint expected, jint threads) {
  auto *p = (const char *)env->GetDirectBufferAddress(buf);
  if (!p || len <= 0) return -2.0;
  return pfwiki::run_parallel(p, (size_t)len, (uint32_t)expected, threads);
}

// Navigation test on a direct ByteBuffer holding the road graph. ms; negative on a wrong checksum.
JNIEXPORT jdouble JNICALL FN(mapSingle)(JNIEnv *env, jobject, jobject buf, jint len, jint expected) {
  auto *p = (const uint8_t *)env->GetDirectBufferAddress(buf);
  if (!p || len <= 0) return -2.0;
  return pfmap::run_single(p, (size_t)len, (uint32_t)expected);
}

JNIEXPORT jdouble JNICALL FN(mapParallel)(JNIEnv *env, jobject, jobject buf, jint len, jint expected, jint threads) {
  auto *p = (const uint8_t *)env->GetDirectBufferAddress(buf);
  if (!p || len <= 0) return -2.0;
  return pfmap::run_parallel(p, (size_t)len, (uint32_t)expected, threads);
}

}  // extern "C"
