// JNI bridge for PF Bench Full (com.phonefuturist.labs.bench.NativeEngine).
#include <jni.h>
#include <android/bitmap.h>
#include "pf_full.h"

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

}  // extern "C"
