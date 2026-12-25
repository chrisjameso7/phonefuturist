// PF Volume, ported line by line from the phone app's VolumeRenderer.kt so both draw the same scene.
// One ray-marched object morphs through five shapes, with soft shadows, ambient occlusion, a traced
// reflection and 14 glowing particles. Compiled when the engine is built.
cbuffer Frame : register(b0) { float2 uRes; float uTime; int steps; };

float4 cover(uint id : SV_VertexID) : SV_Position { return float4(id == 1 ? 3.0 : -1.0, id == 2 ? 3.0 : -1.0, 0.0, 1.0); }

float modulo(float x, float y) { return x - y * floor(x / y); }

static const float PERIOD = 6.0;

// GLSL's `v *= rot(a)` with its column-major matrix, written out.
float2 rot(float2 v, float a) { float c = cos(a), s = sin(a); return float2(c * v.x - s * v.y, s * v.x + c * v.y); }

float sdRoundBox(float3 p, float3 b, float r) { float3 q = abs(p) - b; return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0) - r; }
float sdTorus(float3 p, float2 t) { float2 q = float2(length(p.xz) - t.x, p.y); return length(q) - t.y; }
float sdOcta(float3 p, float s) { p = abs(p); return (p.x + p.y + p.z - s) * 0.57735027; }
float smin(float a, float b, float k) { float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0); return lerp(b, a, h) - k * h * (1.0 - h); }

// Five shapes the object morphs through.
float shape(int k, float3 p, float t) {
    if (k == 0) { // blob of three spheres
        float a = length(p - float3(0.45 * sin(t), 0.2, 0.0)) - 0.55;
        float b = length(p + float3(0.4 * cos(t * 1.3), 0.15, 0.3)) - 0.5;
        float c = length(p - float3(0.0, -0.35, 0.45 * sin(t * 0.7))) - 0.45;
        return smin(smin(a, b, 0.35), c, 0.35);
    }
    if (k == 1) { // twisted rounded box
        float3 q = p; q.xz = rot(q.xz, q.y * 1.6 + t * 0.5);
        return sdRoundBox(q, float3(0.45, 0.75, 0.45), 0.12);
    }
    if (k == 2) { // torus with a ripple
        float3 q = p; q.yz = rot(q.yz, 1.1);
        return sdTorus(q, float2(0.75, 0.26)) + 0.04 * sin(10.0 * q.x + t * 3.0) * sin(10.0 * q.z);
    }
    if (k == 3) { // octahedron carved by a gyroid
        float o = sdOcta(p, 1.05) - 0.05;
        float3 g = p * 6.0;
        float gy = abs(dot(sin(g), cos(g.yzx))) / 6.0 - 0.03;
        return max(o, gy);
    }
    // k == 4: sphere with a breathing gyroid shell
    float s = length(p) - 0.85;
    float3 g = p * (5.0 + sin(t));
    float gy = abs(dot(sin(g), cos(g.zxy))) / 5.0 - 0.025;
    return max(abs(s) - 0.08, gy);
}

float2 map(float3 p) {
    float t = uTime;
    float cycle = t / PERIOD;
    int k = int(modulo(floor(cycle), 5.0));
    float f = smoothstep(0.55, 1.0, frac(cycle));
    float3 q = p - float3(0.0, 0.1 + 0.08 * sin(t * 1.4), 0.0);
    q.xz = rot(q.xz, t * 0.4);
    q.xy = rot(q.xy, 0.25 * sin(t * 0.3));
    float d = lerp(shape(k, q, t), shape(int(modulo(float(k + 1), 5.0)), q, t), f);
    float floorD = p.y + 1.1;
    return d < floorD ? float2(d * 0.8, 1.0) : float2(floorD, 2.0);
}

float3 normalAt(float3 p) {
    float2 e = float2(0.0015, 0.0);
    return normalize(float3(map(p + e.xyy).x - map(p - e.xyy).x, map(p + e.yxy).x - map(p - e.yxy).x, map(p + e.yyx).x - map(p - e.yyx).x));
}

float2 march(float3 ro, float3 rd, float maxT) {
    float t = 0.02;
    [loop] for (int i = 0; i < steps; i++) {
        float2 h = map(ro + rd * t);
        if (h.x < 0.001 * t) return float2(t, h.y);
        t += h.x;
        if (t > maxT) break;
    }
    return float2(-1.0, -1.0);
}

float2 marchShort(float3 ro, float3 rd, float maxT) {
    float t = 0.03;
    [loop] for (int i = 0; i < 40; i++) {
        float2 h = map(ro + rd * t);
        if (h.x < 0.002 * t) return float2(t, h.y);
        t += h.x;
        if (t > maxT) break;
    }
    return float2(-1.0, -1.0);
}

// Soft shadow: how much of the light is blocked along the way.
float shadow(float3 ro, float3 rd) {
    float res = 1.0, t = 0.04;
    [loop] for (int i = 0; i < 32; i++) {
        float h = map(ro + rd * t).x;
        res = min(res, 10.0 * h / t);
        t += clamp(h, 0.02, 0.25);
        if (res < 0.002 || t > 5.0) break;
    }
    return clamp(res, 0.0, 1.0);
}

float occlusion(float3 p, float3 n) {
    float o = 0.0, w = 1.0;
    [loop] for (int i = 1; i <= 5; i++) {
        float h = 0.03 * float(i * i);
        o += w * (h - map(p + n * h).x);
        w *= 0.7;
    }
    return clamp(1.0 - 2.0 * o, 0.0, 1.0);
}

float3 particle(int i) {
    float fi = float(i);
    float a = uTime * (0.5 + 0.07 * fi) + fi * 2.399;
    float r = 1.35 + 0.25 * sin(uTime * 0.8 + fi);
    return float3(r * cos(a), 0.15 + 0.55 * sin(uTime * 0.9 + fi * 1.7), r * sin(a));
}

// Ray against all particles (analytic spheres): nearest hit distance or -1.
float hitParticles(float3 ro, float3 rd, out float glow) {
    float best = -1.0; glow = 0.0;
    [loop] for (int i = 0; i < 14; i++) {
        float3 oc = ro - particle(i);
        float b = dot(oc, rd);
        float c = dot(oc, oc) - 0.0036;
        float h = b * b - c;
        float closest = max(c + 0.0036 - b * b, 0.0);
        if (b < 0.0) glow += 0.0009 / (closest + 0.0009);
        if (h > 0.0) { float t = -b - sqrt(h); if (t > 0.0 && (best < 0.0 || t < best)) best = t; }
    }
    return best;
}

static const float3 BLUE = float3(0.07, 0.56, 1.0);
// The key light follows the camera round, a little to one side, so the lit face is always in view.
float3 sunDir() { float a = uTime * 0.12 + 0.9; return normalize(float3(0.75 * sin(a), 0.85, 0.75 * cos(a))); }

float3 shade(float3 p, float3 rd, float mat) {
    float3 n = normalAt(p);
    float3 l = sunDir();
    float dif = max(dot(n, l), 0.0) * shadow(p + n * 0.01, l);
    float ao = occlusion(p, n);
    float3 base = mat < 1.5 ? float3(0.82, 0.86, 0.9) : float3(0.06, 0.065, 0.07);
    if (mat > 1.5) { float2 g = abs(frac(p.xz * 1.5) - 0.5); base += 0.025 * step(0.48, max(g.x, g.y)); }
    float sky = 0.5 + 0.5 * n.y;
    float3 col = base * (0.22 * ao * sky + 1.05 * dif);
    col += (mat < 1.5 ? 0.35 : 0.0) * BLUE * pow(1.0 - max(dot(-rd, n), 0.0), 3.0) * ao;  // blue rim
    // Every particle is a small blue light.
    [loop] for (int i = 0; i < 14; i++) {
        float3 d = particle(i) - p;
        float dd = dot(d, d);
        col += base * BLUE * max(dot(n, d * rsqrt(dd)), 0.0) * 0.06 / (dd + 0.05);
    }
    float spec = pow(max(dot(reflect(rd, n), l), 0.0), 48.0) * dif;
    return col + spec * (mat < 1.5 ? 0.8 : 0.3);
}

float4 scene(float4 at : SV_Position) : SV_Target {
    // Direct3D counts rows from the top, OpenGL from the bottom.
    float2 uv = (float2(at.x, uRes.y - at.y) * 2.0 - uRes) / min(uRes.x, uRes.y);
    float a = uTime * 0.12;
    float3 ro = float3(2.8 * sin(a), 0.55, 2.8 * cos(a));
    float3 f = normalize(float3(0.0, -0.1, 0.0) - ro);
    float3 r = normalize(cross(float3(0.0, 1.0, 0.0), f));
    float3 u = cross(f, r);
    float3 rd = normalize(f * 1.8 + uv.x * r + uv.y * u);

    float3 col = float3(0.012, 0.014, 0.018);
    float2 h = march(ro, rd, 12.0);
    float glow;
    float pt = hitParticles(ro, rd, glow);
    if (h.x > 0.0) {
        float3 p = ro + rd * h.x;
        float3 n = normalAt(p);
        col = shade(p, rd, h.y);
        // One reflection bounce, traced through the scene and the particles.
        float3 rr = reflect(rd, n);
        float fres = h.y < 1.5 ? 0.15 + 0.85 * pow(1.0 - max(dot(-rd, n), 0.0), 4.0) : 0.35;
        float2 h2 = marchShort(p + n * 0.01, rr, 8.0);
        float3 refl = float3(0.012, 0.014, 0.018);
        if (h2.x > 0.0) refl = shade(p + n * 0.01 + rr * h2.x, rr, h2.y);
        float g2; float p2 = hitParticles(p + n * 0.01, rr, g2);
        if (p2 > 0.0 && (h2.x < 0.0 || p2 < h2.x)) refl = BLUE * 2.0;
        col = lerp(col, refl, fres);
        col *= exp(-0.04 * h.x * h.x * 0.1);
    }
    if (pt > 0.0 && (h.x < 0.0 || pt < h.x)) col = float3(0.75, 0.9, 1.0);
    col += BLUE * glow * 0.12;
    col = col / (1.0 + col);           // tone map
    col = pow(abs(col), 0.4545);      // gamma
    return float4(col, 1.0);
}
