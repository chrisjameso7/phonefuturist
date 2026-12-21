package com.phonefuturist.labs.volume

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * PF Volume 2: one scene that keeps changing. A ray-marched object morphs through five shapes every
 * 30 seconds, lit by a sun with soft shadows and 14 orbiting particles that are lights themselves,
 * with ambient occlusion and a traced reflection bounce on every pixel. Drawn [passes] times per
 * frame at a fixed internal resolution, so every phone does the same work per pass and sees the
 * same part of the animation. Throughput = frames per second × passes.
 */
class VolumeRenderer(
    /** Ray-march steps per pixel. 96 is the PF Volume benchmark; stress levels go higher. */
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
        program = link(VERTEX, FRAGMENT.replace("#define STEPS 56", "#define STEPS $steps"))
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
        const val BENCHMARK_STEPS = 96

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

#define STEPS 56
#define SHADOW_STEPS 32
#define REFLECT_STEPS 40
#define PARTICLES 14

const float PERIOD = 6.0;

mat2 rot(float a) { float c = cos(a), s = sin(a); return mat2(c, -s, s, c); }

float sdRoundBox(vec3 p, vec3 b, float r) { vec3 q = abs(p) - b; return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0) - r; }
float sdTorus(vec3 p, vec2 t) { vec2 q = vec2(length(p.xz) - t.x, p.y); return length(q) - t.y; }
float sdOcta(vec3 p, float s) { p = abs(p); return (p.x + p.y + p.z - s) * 0.57735027; }
float smin(float a, float b, float k) { float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0); return mix(b, a, h) - k * h * (1.0 - h); }

// Five shapes the object morphs through.
float shape(int k, vec3 p, float t) {
    if (k == 0) { // blob of three spheres
        float a = length(p - vec3(0.45 * sin(t), 0.2, 0.0)) - 0.55;
        float b = length(p + vec3(0.4 * cos(t * 1.3), 0.15, 0.3)) - 0.5;
        float c = length(p - vec3(0.0, -0.35, 0.45 * sin(t * 0.7))) - 0.45;
        return smin(smin(a, b, 0.35), c, 0.35);
    }
    if (k == 1) { // twisted rounded box
        vec3 q = p; q.xz *= rot(q.y * 1.6 + t * 0.5);
        return sdRoundBox(q, vec3(0.45, 0.75, 0.45), 0.12);
    }
    if (k == 2) { // torus with a ripple
        vec3 q = p; q.yz *= rot(1.1);
        return sdTorus(q, vec2(0.75, 0.26)) + 0.04 * sin(10.0 * q.x + t * 3.0) * sin(10.0 * q.z);
    }
    if (k == 3) { // octahedron carved by a gyroid
        float o = sdOcta(p, 1.05) - 0.05;
        vec3 g = p * 6.0;
        float gy = abs(dot(sin(g), cos(g.yzx))) / 6.0 - 0.03;
        return max(o, gy);
    }
    // k == 4: sphere with a breathing gyroid shell
    float s = length(p) - 0.85;
    vec3 g = p * (5.0 + sin(t));
    float gy = abs(dot(sin(g), cos(g.zxy))) / 5.0 - 0.025;
    return max(abs(s) - 0.08, gy);
}

vec2 map(vec3 p) {
    float t = uTime;
    float cycle = t / PERIOD;
    int k = int(mod(floor(cycle), 5.0));
    float f = smoothstep(0.55, 1.0, fract(cycle));
    vec3 q = p - vec3(0.0, 0.1 + 0.08 * sin(t * 1.4), 0.0);
    q.xz *= rot(t * 0.4);
    q.xy *= rot(0.25 * sin(t * 0.3));
    float d = mix(shape(k, q, t), shape(int(mod(float(k + 1), 5.0)), q, t), f);
    float floorD = p.y + 1.1;
    return d < floorD ? vec2(d * 0.8, 1.0) : vec2(floorD, 2.0);
}

vec3 normalAt(vec3 p) {
    vec2 e = vec2(0.0015, 0.0);
    return normalize(vec3(map(p + e.xyy).x - map(p - e.xyy).x, map(p + e.yxy).x - map(p - e.yxy).x, map(p + e.yyx).x - map(p - e.yyx).x));
}

vec2 march(vec3 ro, vec3 rd, float maxT) {
    float t = 0.02;
    for (int i = 0; i < STEPS; i++) {
        vec2 h = map(ro + rd * t);
        if (h.x < 0.001 * t) return vec2(t, h.y);
        t += h.x;
        if (t > maxT) break;
    }
    return vec2(-1.0);
}

vec2 marchShort(vec3 ro, vec3 rd, float maxT) {
    float t = 0.03;
    for (int i = 0; i < REFLECT_STEPS; i++) {
        vec2 h = map(ro + rd * t);
        if (h.x < 0.002 * t) return vec2(t, h.y);
        t += h.x;
        if (t > maxT) break;
    }
    return vec2(-1.0);
}

// Soft shadow: how much of the light is blocked along the way.
float shadow(vec3 ro, vec3 rd) {
    float res = 1.0, t = 0.04;
    for (int i = 0; i < SHADOW_STEPS; i++) {
        float h = map(ro + rd * t).x;
        res = min(res, 10.0 * h / t);
        t += clamp(h, 0.02, 0.25);
        if (res < 0.002 || t > 5.0) break;
    }
    return clamp(res, 0.0, 1.0);
}

float occlusion(vec3 p, vec3 n) {
    float o = 0.0, w = 1.0;
    for (int i = 1; i <= 5; i++) {
        float h = 0.03 * float(i * i);
        o += w * (h - map(p + n * h).x);
        w *= 0.7;
    }
    return clamp(1.0 - 2.0 * o, 0.0, 1.0);
}

vec3 particle(int i) {
    float fi = float(i);
    float a = uTime * (0.5 + 0.07 * fi) + fi * 2.399;
    float r = 1.35 + 0.25 * sin(uTime * 0.8 + fi);
    return vec3(r * cos(a), 0.15 + 0.55 * sin(uTime * 0.9 + fi * 1.7), r * sin(a));
}

// Ray against all particles (analytic spheres): nearest hit distance or -1.
float hitParticles(vec3 ro, vec3 rd, out float glow) {
    float best = -1.0; glow = 0.0;
    for (int i = 0; i < PARTICLES; i++) {
        vec3 oc = ro - particle(i);
        float b = dot(oc, rd);
        float c = dot(oc, oc) - 0.0036;
        float h = b * b - c;
        float closest = max(c + 0.0036 - b * b, 0.0);
        if (b < 0.0) glow += 0.0009 / (closest + 0.0009);
        if (h > 0.0) { float t = -b - sqrt(h); if (t > 0.0 && (best < 0.0 || t < best)) best = t; }
    }
    return best;
}

const vec3 BLUE = vec3(0.07, 0.56, 1.0);
// The key light follows the camera round, a little to one side, so the lit face is always in view.
vec3 sunDir() { float a = uTime * 0.12 + 0.9; return normalize(vec3(0.75 * sin(a), 0.85, 0.75 * cos(a))); }

vec3 shade(vec3 p, vec3 rd, float mat) {
    vec3 n = normalAt(p);
    vec3 l = sunDir();
    float dif = max(dot(n, l), 0.0) * shadow(p + n * 0.01, l);
    float ao = occlusion(p, n);
    vec3 base = mat < 1.5 ? vec3(0.82, 0.86, 0.9) : vec3(0.06, 0.065, 0.07);
    if (mat > 1.5) { vec2 g = abs(fract(p.xz * 1.5) - 0.5); base += 0.025 * step(0.48, max(g.x, g.y)); }
    float sky = 0.5 + 0.5 * n.y;
    vec3 col = base * (0.22 * ao * sky + 1.05 * dif);
    col += (mat < 1.5 ? 0.35 : 0.0) * BLUE * pow(1.0 - max(dot(-rd, n), 0.0), 3.0) * ao;  // blue rim
    // Every particle is a small blue light.
    for (int i = 0; i < PARTICLES; i++) {
        vec3 d = particle(i) - p;
        float dd = dot(d, d);
        col += base * BLUE * max(dot(n, d * inversesqrt(dd)), 0.0) * 0.06 / (dd + 0.05);
    }
    float spec = pow(max(dot(reflect(rd, n), l), 0.0), 48.0) * dif;
    return col + spec * (mat < 1.5 ? 0.8 : 0.3);
}

void main() {
    vec2 uv = (gl_FragCoord.xy * 2.0 - uRes) / min(uRes.x, uRes.y);
    float a = uTime * 0.12;
    vec3 ro = vec3(3.3 * sin(a), 0.65, 3.3 * cos(a));
    vec3 f = normalize(vec3(0.0, -0.1, 0.0) - ro);
    vec3 r = normalize(cross(vec3(0.0, 1.0, 0.0), f));
    vec3 u = cross(f, r);
    vec3 rd = normalize(f * 1.8 + uv.x * r + uv.y * u);

    vec3 col = vec3(0.012, 0.014, 0.018);
    vec2 h = march(ro, rd, 12.0);
    float glow;
    float pt = hitParticles(ro, rd, glow);
    if (h.x > 0.0) {
        vec3 p = ro + rd * h.x;
        vec3 n = normalAt(p);
        col = shade(p, rd, h.y);
        // One reflection bounce, traced through the scene and the particles.
        vec3 rr = reflect(rd, n);
        float fres = h.y < 1.5 ? 0.15 + 0.85 * pow(1.0 - max(dot(-rd, n), 0.0), 4.0) : 0.35;
        vec2 h2 = marchShort(p + n * 0.01, rr, 8.0);
        vec3 refl = vec3(0.012, 0.014, 0.018);
        if (h2.x > 0.0) refl = shade(p + n * 0.01 + rr * h2.x, rr, h2.y);
        float g2; float p2 = hitParticles(p + n * 0.01, rr, g2);
        if (p2 > 0.0 && (h2.x < 0.0 || p2 < h2.x)) refl = BLUE * 2.0;
        col = mix(col, refl, fres);
        col *= exp(-0.04 * h.x * h.x * 0.1);
    }
    if (pt > 0.0 && (h.x < 0.0 || pt < h.x)) col = vec3(0.75, 0.9, 1.0);
    col += BLUE * glow * 0.12;
    col = col / (1.0 + col);           // tone map
    col = pow(col, vec3(0.4545));      // gamma
    color = vec4(col, 1.0);
}"""
    }
}
