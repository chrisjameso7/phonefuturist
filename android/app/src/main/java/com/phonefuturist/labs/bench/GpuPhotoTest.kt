package com.phonefuturist.labs.bench

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * GPU photo test, part of real work: the edit a photo app runs on the GPU. Each 12 MP photo is
 * uploaded, then three times over: tone curve and saturation, a 25-tap separable blur and an
 * unsharp mask, all in OpenGL ES 3.0 fragment shaders at full resolution. Three textures are
 * reused (about 144 MB of GPU memory). The result is read back at quarter size and checked
 * for a sane brightness so a driver that skips work can't post a fast time.
 *
 * Use from one background thread: create, run photos, then close.
 */
class GpuPhotoTest : AutoCloseable {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var tone = 0; private var blur = 0; private var sharpen = 0
    private val tex = IntArray(3); private val fbo = IntArray(3)
    private var small = 0; private var smallFbo = 0
    private var w = 0; private var h = 0
    val renderer: String

    init {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        check(EGL14.eglInitialize(display, v, 0, v, 1)) { "EGL init failed" }
        val attrs = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT */, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE)
        val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        check(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, n, 0) && n[0] > 0) { "No OpenGL ES 3 config" }
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "No OpenGL ES 3 context" }
        surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent failed" }
        renderer = GLES30.glGetString(GLES30.GL_RENDERER) ?: "GPU"
        tone = program(TONE); blur = program(BLUR); sharpen = program(SHARPEN)
        GLES30.glGenTextures(3, tex, 0); GLES30.glGenFramebuffers(3, fbo, 0)
        val vao = IntArray(1); GLES30.glGenVertexArrays(1, vao, 0); GLES30.glBindVertexArray(vao[0])
    }

    /** Largest side this GPU can hold as a texture. */
    fun maxTexture(): Int { val m = IntArray(1); GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, m, 0); return m[0] }

    private fun allocate(width: Int, height: Int) {
        if (width == w && height == h) return
        w = width; h = height
        for (i in 0..2) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[i])
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, w, h)
            for (p in intArrayOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_LINEAR)
            for (p in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[i])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[i], 0)
            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) { "Framebuffer incomplete" }
        }
        val t = IntArray(1); val f = IntArray(1)
        GLES30.glGenTextures(1, t, 0); GLES30.glGenFramebuffers(1, f, 0)
        small = t[0]; smallFbo = f[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, small)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, w / 4, h / 4)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, smallFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, small, 0)
    }

    private fun pass(program: Int, target: Int, vararg inputs: Int, setup: (Int) -> Unit = {}) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[target])
        GLES30.glViewport(0, 0, w, h)
        GLES30.glUseProgram(program)
        inputs.forEachIndexed { unit, t ->
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[t])
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "u$unit"), unit)
        }
        GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "uPx"), 1f / w, 1f / h)
        setup(program)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    /** Edits one photo. Returns ms, or -1 when the result looks wrong (blank or saturated). */
    fun run(photo: Bitmap): Double {
        val t0 = System.nanoTime()
        allocate(photo.width, photo.height)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, photo)
        // tex0 = photo. Each round: tone 0->1, blur 1->2 (x), 2->0 (y), sharpen (1, 0) -> 2, then 2 is the next input.
        var src = 0
        repeat(3) {
            val a = (src + 1) % 3; val b = (src + 2) % 3
            pass(tone, a, src)
            pass(blur, b, a) { GLES30.glUniform2f(GLES30.glGetUniformLocation(it, "uDir"), 1f, 0f) }
            pass(blur, src, b) { GLES30.glUniform2f(GLES30.glGetUniformLocation(it, "uDir"), 0f, 1f) }
            pass(sharpen, b, a, src)
            src = b
        }
        // Read back at quarter size.
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fbo[src])
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, smallFbo)
        GLES30.glBlitFramebuffer(0, 0, w, h, 0, 0, w / 4, h / 4, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_LINEAR)
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, smallFbo)
        val sw = w / 4; val sh = h / 4
        val buf = ByteBuffer.allocateDirect(sw * sh * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, sw, sh, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        val ms = (System.nanoTime() - t0) / 1e6
        if (GLES30.glGetError() != GLES30.GL_NO_ERROR) return -1.0
        var sum = 0L; var spread = 0L
        var i = 0
        while (i < buf.capacity()) {
            val l = (buf.get(i).toInt() and 0xFF) + (buf.get(i + 1).toInt() and 0xFF) + (buf.get(i + 2).toInt() and 0xFF)
            sum += l; spread += kotlin.math.abs(l - 383)
            i += 4 * 16
        }
        val n = buf.capacity() / (4 * 16)
        val mean = sum / (3.0 * n)
        return if (mean in 4.0..251.0 && spread / n > 8) ms else -1.0
    }

    override fun close() {
        runCatching {
            GLES30.glDeleteTextures(3, tex, 0); GLES30.glDeleteFramebuffers(3, fbo, 0)
            if (small != 0) { GLES30.glDeleteTextures(1, intArrayOf(small), 0); GLES30.glDeleteFramebuffers(1, intArrayOf(smallFbo), 0) }
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)
        }
    }

    private fun program(fragment: String): Int {
        fun shader(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
            val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "Shader: " + GLES30.glGetShaderInfoLog(s) }
            return s
        }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, shader(GLES30.GL_VERTEX_SHADER, VERTEX))
        GLES30.glAttachShader(p, shader(GLES30.GL_FRAGMENT_SHADER, fragment))
        GLES30.glLinkProgram(p)
        val ok = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Link: " + GLES30.glGetProgramInfoLog(p) }
        return p
    }

    private companion object {
        // Full-screen triangle with no vertex buffer.
        const val VERTEX = """#version 300 es
out vec2 vUv;
void main() {
  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
  vUv = p;
  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}"""
        const val TONE = """#version 300 es
precision highp float;
in vec2 vUv; out vec4 o;
uniform sampler2D u0; uniform vec2 uPx;
void main() {
  vec3 c = texture(u0, vUv).rgb;
  c = c * c * (3.0 - 2.0 * c);                      // S-curve
  c = pow(c, vec3(0.92));                            // lift shadows a little
  float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
  c = clamp(mix(vec3(l), c, 1.18), 0.0, 1.0);        // saturation
  o = vec4(c, 1.0);
}"""
        const val BLUR = """#version 300 es
precision highp float;
in vec2 vUv; out vec4 o;
uniform sampler2D u0; uniform vec2 uPx; uniform vec2 uDir;
void main() {
  vec3 acc = vec3(0.0); float wsum = 0.0;
  for (int i = -12; i <= 12; i++) {
    float w = exp(-float(i * i) / 72.0);
    acc += texture(u0, vUv + uDir * uPx * float(i)).rgb * w;
    wsum += w;
  }
  o = vec4(acc / wsum, 1.0);
}"""
        const val SHARPEN = """#version 300 es
precision highp float;
in vec2 vUv; out vec4 o;
uniform sampler2D u0; uniform sampler2D u1; uniform vec2 uPx;
void main() {
  vec3 sharp = texture(u0, vUv).rgb;
  vec3 soft = texture(u1, vUv).rgb;
  o = vec4(clamp(sharp + (sharp - soft) * 0.6, 0.0, 1.0), 1.0);
}"""
    }
}
