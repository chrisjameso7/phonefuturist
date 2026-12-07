package com.phonefuturist.labs.bench

/** The C++ PF Bench engine (android/engine). Every call blocks: run it off the main thread. */
object NativeEngine {
    init { System.loadLibrary("pfbench") }

    external fun pin(cpu: Int): Boolean
    /** Five workload times in ms, or null when a checksum was wrong. */
    external fun runSuite(): DoubleArray?
    /** Wall ms for every listed CPU running the suite at once; negative when a checksum was wrong. */
    external fun runMulti(cpus: IntArray): Double
    external fun memoryBandwidth(megabytes: Int, reps: Int): Double
    external fun memoryLatency(megabytes: Int, steps: Int): Double
    /** [write MB/s, read MB/s, random 4K read IOPS, 1.0 if direct I/O], or null on failure. */
    external fun storage(path: String, megabytes: Int): DoubleArray?
}
