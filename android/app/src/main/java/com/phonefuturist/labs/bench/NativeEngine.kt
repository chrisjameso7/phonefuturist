package com.phonefuturist.labs.bench

/** The C++ PF Bench engine (android/engine). Every call blocks: run it off the main thread. */
object NativeEngine {
    init { System.loadLibrary("pfbench") }

    external fun pin(cpu: Int): Boolean
    /** Five workload times in ms, or null when a checksum was wrong. */
    external fun runSuite(): DoubleArray?
    /** Wall ms for every listed CPU running the suite at once; negative when a checksum was wrong. */
    external fun runMulti(cpus: IntArray): Double
    /** Each listed CPU repeats the small suite for [durationMs]; per-thread suites per second, or null on a wrong checksum. */
    external fun throughput(cpus: IntArray, durationMs: Double): DoubleArray?
    external fun memoryBandwidth(megabytes: Int, reps: Int): Double
    external fun memoryLatency(megabytes: Int, steps: Int): Double
    /** [write MB/s, read MB/s, random 4K read IOPS, 1.0 if direct I/O], or null on failure. */
    external fun storage(path: String, megabytes: Int): DoubleArray?

    // PF Bench Full. Tests: 0 = physics, 1 = text and data.
    /** One run on this thread in ms; negative when the checksum was wrong. */
    external fun fullSingle(test: Int): Double
    /** [threads] copies at once; wall ms, negative when any checksum was wrong. */
    external fun fullParallel(test: Int, threads: Int): Double
    /** Edits [src] (ARGB_8888, changed in place) into [dst] (half size). Checksum, or 0 on failure. */
    external fun photoEdit(src: android.graphics.Bitmap, dst: android.graphics.Bitmap): Int
    /** Wikipedia search test over [buf] (direct, [len] bytes). ms; negative when the checksum isn't [expected]. */
    external fun wikiSingle(buf: java.nio.ByteBuffer, len: Int, expected: Int): Double
    /** [threads] runs at once over the same text. Wall ms; negative when any checksum is wrong. */
    external fun wikiParallel(buf: java.nio.ByteBuffer, len: Int, expected: Int, threads: Int): Double
    /** Navigation test over the road graph in [buf] (direct). ms; negative when the checksum isn't [expected]. */
    external fun mapSingle(buf: java.nio.ByteBuffer, len: Int, expected: Int): Double
    external fun mapParallel(buf: java.nio.ByteBuffer, len: Int, expected: Int, threads: Int): Double
}
