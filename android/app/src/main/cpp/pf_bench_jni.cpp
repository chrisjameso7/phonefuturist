// JNI bridge for com.phonefuturist.labs.bench.NativeEngine.
#include <jni.h>
#include <vector>
#include "pf_bench.h"

#define FN(name) Java_com_phonefuturist_labs_bench_NativeEngine_##name

extern "C" {

JNIEXPORT jboolean JNICALL FN(pin)(JNIEnv *, jobject, jint cpu) { return pfbench::pin_to_cpu(cpu); }

// Five workload times in ms, or null when a checksum was wrong.
JNIEXPORT jdoubleArray JNICALL FN(runSuite)(JNIEnv *env, jobject) {
  double ms[5];
  if (!pfbench::run_suite(ms)) return nullptr;
  jdoubleArray out = env->NewDoubleArray(5);
  env->SetDoubleArrayRegion(out, 0, 5, ms);
  return out;
}

JNIEXPORT jdouble JNICALL FN(runMulti)(JNIEnv *env, jobject, jintArray cpus) {
  jsize n = env->GetArrayLength(cpus);
  std::vector<int> ids(n);
  env->GetIntArrayRegion(cpus, 0, n, reinterpret_cast<jint *>(ids.data()));
  return pfbench::run_multi(n, ids.data());
}

// Per-thread rates in small suites per second, or null when a checksum was wrong.
JNIEXPORT jdoubleArray JNICALL FN(throughput)(JNIEnv *env, jobject, jintArray cpus, jdouble durationMs) {
  jsize n = env->GetArrayLength(cpus);
  std::vector<int> ids(n);
  env->GetIntArrayRegion(cpus, 0, n, reinterpret_cast<jint *>(ids.data()));
  std::vector<double> rates(n);
  if (!pfbench::run_throughput(n, ids.data(), durationMs, rates.data())) return nullptr;
  jdoubleArray out = env->NewDoubleArray(n);
  env->SetDoubleArrayRegion(out, 0, n, rates.data());
  return out;
}

JNIEXPORT jdouble JNICALL FN(memoryBandwidth)(JNIEnv *, jobject, jint mb, jint reps) {
  return pfbench::memory_bandwidth_gbps((uint32_t)mb, reps);
}

JNIEXPORT jdouble JNICALL FN(memoryLatency)(JNIEnv *, jobject, jint mb, jint steps) {
  return pfbench::memory_latency_ns((uint32_t)mb, (uint32_t)steps);
}

// [write MB/s, read MB/s, random 4K read IOPS, 1 if direct I/O], or null on failure.
JNIEXPORT jdoubleArray JNICALL FN(storage)(JNIEnv *env, jobject, jstring path, jint mb) {
  const char *p = env->GetStringUTFChars(path, nullptr);
  pfbench::StorageResult r{};
  bool ok = pfbench::storage_test(p, (uint32_t)mb, &r);
  env->ReleaseStringUTFChars(path, p);
  if (!ok) return nullptr;
  double v[4] = {r.seq_write_mbps, r.seq_read_mbps, r.rand_read_iops, r.direct_io ? 1.0 : 0.0};
  jdoubleArray out = env->NewDoubleArray(4);
  env->SetDoubleArrayRegion(out, 0, 4, v);
  return out;
}

}  // extern "C"
