package com.phonefuturist.labs.volume

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * PF Volume: a ray-marched Mandelbulb, drawn [passes] times per frame at a fixed internal resolution,
 * so every phone does the same work per pass. Throughput = frames per second × passes.
 */
class VolumeRenderer(
    /** Ray-march steps per pixel. 56 is the PF Volume benchmark; stress levels go higher. */
    private val steps: Int = BENCHMARK_STEPS,
    private val onFrame: (nanos: Long) -> Unit,
) : GLSurfaceView.Renderer {
    @Volatile var passes = 1
    /** Set to receive the next frame as a bitmap (read back on the GL thread). */
    @Volatile var capture: ((android.graphics.Bitmap) -> Unit)? = null
    private var program = 0
    private var uRes = 0
    private var uTime = 0
    private var width = 1
    private var height = 1
    private val start = System.nanoTime()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = link(VERTEX, FRAGMENT.replace("56", steps.toString()))
        uRes = GLES30.glGetUniformLocation(program, "uRes")
        uTime = GLES30.glGetUniformLocation(program, "uTime")
        val vao = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glBindVertexArray(vao[0])
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w; height = h
        GLES30.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glUseProgram(program)
        GLES30.glUniform2f(uRes, width.toFloat(), height.toFloat())
        GLES30.glUniform1f(uTime, (System.nanoTime() - start) / 1e9f)
        repeat(passes) { GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3) }
        capture?.let { cb ->
            capture = null
            runCatching {
                val buf = java.nio.ByteBuffer.allocateDirect(width * height * 4).order(java.nio.ByteOrder.nativeOrder())
                GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
                val bmp = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
                bmp.copyPixelsFromBuffer(buf)
                // GL rows run bottom-up.
                val flipped = android.graphics.Bitmap.createBitmap(bmp, 0, 0, width, height, android.graphics.Matrix().apply { preScale(1f, -1f) }, false)
                cb(flipped)
            }
        }
        onFrame(System.nanoTime())
    }

    private fun link(vs: String, fs: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
            val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { GLES30.glGetShaderInfoLog(s) }
            return s
        }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, compile(GLES30.GL_VERTEX_SHADER, vs))
        GLES30.glAttachShader(p, compile(GLES30.GL_FRAGMENT_SHADER, fs))
        GLES30.glLinkProgram(p)
        return p
    }

    companion object {
        /** Long side of the fixed internal resolution; the image is scaled up to the screen. */
        const val INTERNAL_LONG_SIDE = 720
        const val BENCHMARK_STEPS = 56

        private const val VERTEX = """#version 300 es
void main() {
    vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0);
    gl_Position = vec4(p, 0.0, 1.0);
}"""

        private const val FRAGMENT = """#version 300 es
precision highp float;
uniform vec2 uRes;
uniform float uTime;
out vec4 color;

float de(vec3 p, out float trap) {
    vec3 z = p; float dr = 1.0; float r = 0.0; trap = 1e9;
    for (int i = 0; i < 7; i++) {
        r = length(z);
        if (r > 2.0) break;
        float th = acos(clamp(z.z / r, -1.0, 1.0)) * 8.0;
        float ph = atan(z.y, z.x) * 8.0;
        dr = pow(r, 7.0) * 8.0 * dr + 1.0;
        z = pow(r, 8.0) * vec3(sin(th) * cos(ph), sin(ph) * sin(th), cos(th)) + p;
        trap = min(trap, r);
    }
    return 0.5 * log(r) * r / dr;
}

void main() {
    vec2 uv = (gl_FragCoord.xy * 2.0 - uRes) / min(uRes.x, uRes.y);
    float a = uTime * 0.25;
    vec3 ro = vec3(2.5 * sin(a), 0.7 * sin(a * 0.6), 2.5 * cos(a));
    vec3 f = normalize(-ro);
    vec3 r = normalize(cross(vec3(0.0, 1.0, 0.0), f));
    vec3 u = cross(f, r);
    vec3 rd = normalize(f * 1.7 + uv.x * r + uv.y * u);
    float t = 0.0; float trap = 0.0; float steps = 0.0; bool hit = false;
    for (int i = 0; i < 56; i++) {
        float d = de(ro + rd * t, trap);
        if (d < 0.0015 * t) { hit = true; break; }
        t += d; steps += 1.0;
        if (t > 6.0) break;
    }
    vec3 col = vec3(0.035, 0.05, 0.07) + vec3(0.03, 0.07, 0.14) * (1.0 - 0.5 * length(uv));
    if (hit) {
        vec3 deep = vec3(0.07, 0.36, 1.0);
        vec3 glow = vec3(0.30, 0.86, 1.0);
        col = mix(deep, glow, clamp(trap * 0.7, 0.0, 1.0));
        col *= 0.3 + 0.7 * (1.0 - steps / 56.0);
        col += vec3(0.9) * pow(clamp(1.0 - trap, 0.0, 1.0), 6.0);
    }
    color = vec4(col, 1.0);
}"""
    }
}
