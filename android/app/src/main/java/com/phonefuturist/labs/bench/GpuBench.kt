package com.phonefuturist.labs.bench

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLES31
import android.os.SystemClock

/**
 * GPU test: an OpenGL ES 3.1 compute shader of chained FP32 multiply-adds, the same work as the
 * web edition's WebGPU shader. Batches double until one takes long enough to time, then the best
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

    private val SHADER = """
        #version 310 es
        layout(local_size_x = $WORKGROUP) in;
        layout(std430, binding = 0) buffer Out { vec4 data[]; };
        uniform vec4 seed;
        void main() {
            float f = float(gl_GlobalInvocationID.x) * 1e-7;
            vec4 a = seed + vec4(f, f * 2.0, f * 3.0, f * 4.0);
            vec4 b = a * 0.5; vec4 c = a * 0.25; vec4 d = a * 0.125;
            vec4 m = vec4(0.9999, 0.9998, 0.9997, 0.9996);
            vec4 k = vec4(0.0001, 0.0002, 0.0003, 0.0004);
            for (int i = 0; i < $ITERATIONS; i++) {
                a = a * m + k; b = b * m + k; c = c * m + k; d = d * m + k;
            }
            data[gl_GlobalInvocationID.x] = a + b + c + d;
        }
    """.trimIndent()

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
        GLES31.glUniform4f(GLES31.glGetUniformLocation(program, "seed"), 0.5f, 0.25f, 0.125f, 0.0625f)

        val buffer = IntArray(1).also { GLES31.glGenBuffers(1, it, 0) }[0]
        GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, buffer)
        GLES31.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, WORKGROUP * GROUPS * 16, null, GLES31.GL_DYNAMIC_COPY)
        GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, buffer)

        fun batch(dispatches: Int): Double {
            val t0 = SystemClock.elapsedRealtimeNanos()
            repeat(dispatches) { GLES31.glDispatchCompute(GROUPS, 1, 1) }
            GLES31.glFinish()
            return (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
        }

        batch(2) // warm up and compile
        var n = 1
        var best = 0.0
        val deadline = SystemClock.elapsedRealtime() + budgetMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val ms = batch(n)
            if (ms < 40 && n < 4096) { n *= 2; continue }
            val gflops = n * GROUPS * WORKGROUP * FLOPS_PER_INVOCATION / (ms / 1000) / 1e9
            if (gflops > best) best = gflops
        }
        GLES31.glDeleteBuffers(1, intArrayOf(buffer), 0)
        GLES31.glDeleteProgram(program)
        GLES31.glDeleteShader(shader)
        if (GLES31.glGetError() == GLES31.GL_OUT_OF_MEMORY) return Result.Failed("The GPU ran out of memory")
        return if (best > 0) Result.Ok(best, renderer, "OpenGL ES $major.$minor") else Result.Failed("The GPU test could not run long enough to time")
    }
}
