package com.phonefuturist.labs.bench

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLES31
import android.os.SystemClock

/**
 * GPU test: an OpenGL ES 3.1 compute shader of chained FP32 multiply-adds whose output is checked
 * against the CPU. Each dispatch adds its result into the buffer, with a barrier in between, so
 * every dispatch depends on the one before and a driver can't drop repeats: the readback must
 * equal the number of dispatches times the expected value. Batches double until one takes long enough to time, then the best
 * sustained GFLOPS is reported. A Vulkan version replaces this as the main GPU test later.
 */
object GpuBench {
    sealed interface Result {
        data class Ok(val gflops: Double, val renderer: String, val api: String) : Result
        data class Failed(val reason: String) : Result
    }

    private const val WORKGROUP = 256
    private const val GROUPS = 4096
    private const val ITERATIONS = 128
    private const val FLOPS_PER_INVOCATION = ITERATIONS * 32.0

    // Four independent chains of x = c - x*x: one FMA each per step, so 4 × vec4 × 2 = 32 FLOPs per
    // iteration. The map is nonlinear (no shortcut formula exists) and c comes from a uniform, so the
    // driver can't fold the loop away. With c below 0.75 the values settle, so the CPU can check them.
    private val SHADER = """
        #version 310 es
        precision highp float;
        layout(local_size_x = $WORKGROUP) in;
        layout(std430, binding = 0) buffer Out { vec4 data[]; };
        uniform vec4 seed;
        uniform vec4 c;
        void main() {
            float f = float(gl_GlobalInvocationID.x) * 1e-7;
            vec4 a = seed + vec4(f, f * 2.0, f * 3.0, f * 4.0);
            vec4 b = a * 0.75; vec4 e = a * 0.5; vec4 d = a * 0.25;
            for (int i = 0; i < $ITERATIONS; i++) {
                a = c - a * a; b = c - b * b; e = c - e * e; d = c - d * d;
            }
            data[gl_GlobalInvocationID.x] += a + b + e + d;
        }
    """.trimIndent()

    private val SEED = floatArrayOf(0.5f, 0.25f, 0.125f, 0.0625f)
    private val C = floatArrayOf(0.3f, 0.4f, 0.5f, 0.6f)

    /** The same computation on the CPU for one invocation, to check the GPU really did the work. */
    private fun expected(id: Int): FloatArray {
        val f = id * 1e-7f
        return FloatArray(4) { k ->
            var a = SEED[k] + f * (k + 1); var b = a * 0.75f; var e = a * 0.5f; var d = a * 0.25f
            repeat(ITERATIONS) { a = C[k] - a * a; b = C[k] - b * b; e = C[k] - e * e; d = C[k] - d * d }
            a + b + e + d
        }
    }

    /** Blocking; creates and destroys its own EGL context on the calling thread. */
    fun run(budgetMs: Long = 2500): Result {
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (dpy == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(dpy, IntArray(1), 0, IntArray(1), 0)) return Result.Failed("No graphics display")
        try {
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            val attrs = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT */, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
            if (!EGL14.eglChooseConfig(dpy, attrs, 0, configs, 0, 1, count, 0) || count[0] == 0) return Result.Failed("OpenGL ES 3 is not available")
            val ctx = EGL14.eglCreateContext(dpy, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            val surf = EGL14.eglCreatePbufferSurface(dpy, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            if (ctx == EGL14.EGL_NO_CONTEXT || surf == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) return Result.Failed("Could not start the GPU")
            try {
                return measure(budgetMs)
            } finally {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(dpy, surf)
                EGL14.eglDestroyContext(dpy, ctx)
            }
        } finally {
            EGL14.eglTerminate(dpy)
        }
    }

    private fun measure(budgetMs: Long): Result {
        val renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown GPU"
        val major = IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_MAJOR_VERSION, it, 0) }[0]
        val minor = IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_MINOR_VERSION, it, 0) }[0]
        if (major < 3 || (major == 3 && minor < 1)) return Result.Failed("Needs OpenGL ES 3.1 compute shaders")

        val shader = GLES31.glCreateShader(GLES31.GL_COMPUTE_SHADER)
        GLES31.glShaderSource(shader, SHADER)
        GLES31.glCompileShader(shader)
        val ok = IntArray(1).also { GLES31.glGetShaderiv(shader, GLES31.GL_COMPILE_STATUS, it, 0) }[0]
        if (ok == 0) return Result.Failed("GPU driver rejected the test shader")
        val program = GLES31.glCreateProgram()
        GLES31.glAttachShader(program, shader)
        GLES31.glLinkProgram(program)
        GLES31.glUseProgram(program)
        GLES31.glUniform4f(GLES31.glGetUniformLocation(program, "seed"), SEED[0], SEED[1], SEED[2], SEED[3])
        GLES31.glUniform4f(GLES31.glGetUniformLocation(program, "c"), C[0], C[1], C[2], C[3])

        val buffer = IntArray(1).also { GLES31.glGenBuffers(1, it, 0) }[0]
        GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, buffer)
        GLES31.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, WORKGROUP * GROUPS * 16, null, GLES31.GL_DYNAMIC_COPY)
        GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, buffer)

        val zeros = java.nio.ByteBuffer.allocateDirect(WORKGROUP * GROUPS * 16).order(java.nio.ByteOrder.nativeOrder())
        var lastBatch = 0
        fun batch(dispatches: Int): Double {
            // Clear outside the timing, so the readback holds exactly this batch.
            GLES31.glBufferSubData(GLES31.GL_SHADER_STORAGE_BUFFER, 0, WORKGROUP * GROUPS * 16, zeros)
            GLES31.glFinish()
            val t0 = SystemClock.elapsedRealtimeNanos()
            repeat(dispatches) {
                GLES31.glDispatchCompute(GROUPS, 1, 1)
                GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
            }
            GLES31.glFinish()
            lastBatch = dispatches
            return (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
        }

        // Warm up for 1.5 s so the GPU's clock governor has ramped up; GPUs differ a lot in how fast
        // they ramp, and timing a cold GPU made some (Adreno especially) read far too low.
        var n = 1
        val warmUntil = SystemClock.elapsedRealtime() + 1_500
        while (SystemClock.elapsedRealtime() < warmUntil) { if (batch(n) < 100 && n < 4096) n *= 2 }
        var best = 0.0
        val deadline = SystemClock.elapsedRealtime() + budgetMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val ms = batch(n)
            // Batches of at least 100 ms, so timer and submission overhead don't count.
            if (ms < 100 && n < 4096) { n *= 2; continue }
            val gflops = n * GROUPS * WORKGROUP * FLOPS_PER_INVOCATION / (ms / 1000) / 1e9
            if (gflops > best) best = gflops
        }
        // Read back a spread of results and compare with the CPU. A driver that skipped work fails here.
        GLES31.glMemoryBarrier(GLES31.GL_BUFFER_UPDATE_BARRIER_BIT)
        val verified = runCatching {
            val bytes = WORKGROUP * GROUPS * 16
            val mapped = GLES31.glMapBufferRange(GLES31.GL_SHADER_STORAGE_BUFFER, 0, bytes, GLES31.GL_MAP_READ_BIT) as java.nio.ByteBuffer
            val floats = mapped.order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
            val ok = (0 until 64).all { i ->
                val id = (i.toLong() * (WORKGROUP * GROUPS - 1) / 63).toInt()
                val want = expected(id)
                (0 until 4).all { k -> kotlin.math.abs(floats.get(id * 4 + k) - want[k] * lastBatch) <= 2e-3f * lastBatch }
            }
            GLES31.glUnmapBuffer(GLES31.GL_SHADER_STORAGE_BUFFER)
            ok
        }.getOrDefault(false)
        GLES31.glDeleteBuffers(1, intArrayOf(buffer), 0)
        GLES31.glDeleteProgram(program)
        GLES31.glDeleteShader(shader)
        if (GLES31.glGetError() == GLES31.GL_OUT_OF_MEMORY) return Result.Failed("The GPU ran out of memory")
        if (best <= 0) return Result.Failed("The GPU test could not run long enough to time")
        if (!verified) return Result.Failed("The GPU's results were wrong, so its score isn't counted")
        return Result.Ok(best, renderer, "OpenGL ES $major.$minor")
    }
}
