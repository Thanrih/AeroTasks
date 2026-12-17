package app.casinha.feature.house.gl

import android.opengl.GLES30
import android.util.Log

object Shaders {
    fun program(vs: String, fs: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src)
            GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) Log.e("CasinhaGL", "shader: " + GLES30.glGetShaderInfoLog(s))
            return s
        }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, compile(GLES30.GL_VERTEX_SHADER, vs))
        GLES30.glAttachShader(p, compile(GLES30.GL_FRAGMENT_SHADER, fs))
        GLES30.glLinkProgram(p)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) Log.e("CasinhaGL", "link: " + GLES30.glGetProgramInfoLog(p))
        return p
    }

    const val SCENE_VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNor;
uniform mat4 uVP;
uniform mat4 uM;
uniform mat4 uN;
out vec3 vWorld;
out vec3 vNor;
out vec3 vLocal;
void main() {
    vec4 w = uM * vec4(aPos, 1.0);
    vWorld = w.xyz;
    vNor = mat3(uN) * aNor;
    vLocal = aPos;
    gl_Position = uVP * w;
}"""

    /**
     * uMat = (especular, brilho, aro/fresnel, emissivo). uMode: 0 plástico, 1 água,
     * 2 sombra suave (disco), 3 piso com rejunte, 4 sem luz,
     * 5 gel com transmissão/refração, 6 rosto adiado para depois da captura do cenário,
     * 7 água caindo (faixas que descem com o tempo, sem luz).
     */
    const val SCENE_FS = """#version 300 es
precision highp float;
in vec3 vWorld;
in vec3 vNor;
in vec3 vLocal;
uniform vec4 uColor;
uniform vec3 uColor2;
uniform vec2 uGrad;
uniform vec4 uMat;
uniform int uMode;
uniform vec3 uCam;
uniform vec3 uSun;
uniform float uTime;
uniform sampler2D uScene;
uniform mat4 uView;
uniform vec4 uScreen; // low-res width/height, projection X/Y scale
uniform float uThickness;
uniform int uTexKind;
out vec4 frag;
// ---- texturas procedurais (sem imagens): cada material escolhe uma em uTexKind ----
float hash12(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float vnoise(vec2 p) {
    vec2 i = floor(p); vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash12(i), b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0)), d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}
float fbm(vec2 p) {
    float v = 0.0; float a = 0.5;
    for (int i = 0; i < 3; i++) { v += a * vnoise(p); p = p * 2.03 + 17.0; a *= 0.5; }
    return v;
}
// Linhas finas somem quando ficam menores que um pixel da tela pequena (sem cintilar).
float lineFade(float coord) { return 1.0 - smoothstep(0.25, 0.7, fwidth(coord)); }
vec2 planar(vec3 n, vec3 p) {
    vec3 a = abs(n);
    return a.y > max(a.x, a.z) ? p.xz : (a.x > a.z ? p.zy : p.xy);
}
vec3 texturize(vec3 base, vec3 n) {
    if (uTexKind == 0) return base;
    if (uTexKind == 1) {                       // madeira: tábuas com veios e emendas
        vec2 p = planar(n, vWorld);
        float row = p.y * 4.0;
        float plank = floor(row);
        float grain = sin((p.x + hash12(vec2(plank, 2.0)) * 9.0) * 2.6 + fbm(p * vec2(1.2, 9.0)) * 5.0);
        base *= 0.9 + 0.07 * grain + 0.1 * (hash12(vec2(plank, 5.0)) - 0.5);
        float seam = smoothstep(0.08, 0.0, fract(row)) * lineFade(row);
        float cut = smoothstep(0.04, 0.0, fract(p.x * 0.5 + hash12(vec2(plank, 9.0)))) * lineFade(p.x * 0.5);
        return base * (1.0 - 0.28 * max(seam, cut));
    }
    if (uTexKind == 2) {                       // areia: grão, ondinhas do vento e brilhos
        vec2 p = vWorld.xz;
        float n1 = fbm(p * 3.5);
        float rip = sin(p.x * 1.9 + p.y * 1.1 + fbm(p * 0.6) * 5.0);
        base *= 0.93 + 0.1 * n1 + 0.035 * rip * lineFade(p.x * 0.3);
        if (hash12(floor(p * 9.0)) > 0.992) base += 0.12;
        return base;
    }
    if (uTexKind == 3) {                       // pedra: manchas e veios escuros
        vec2 p = vLocal.xz * 2.5 + vLocal.y * 1.7;
        float m = fbm(p);
        float crack = smoothstep(0.03, 0.0, abs(fbm(p * 1.7 + 3.0) - 0.5)) * lineFade(p.x * 1.7);
        return base * (0.78 + 0.38 * m) * (1.0 - 0.3 * crack);
    }
    if (uTexKind == 4) {                       // tecido: trama miúda e leve mesclado
        vec2 p = planar(n, vWorld) * 26.0;
        float weave = (sin(p.x) * sin(p.y)) * lineFade(p.x);
        return base * (0.95 + 0.05 * weave + 0.06 * (fbm(planar(n, vWorld) * 4.0) - 0.5));
    }
    if (uTexKind == 5) {                       // azulejo: peças de 25 cm com rejunte
        vec2 p = planar(n, vWorld) * 4.0;
        vec2 q = abs(fract(p) - 0.5);
        float grout = smoothstep(0.43, 0.48, max(q.x, q.y)) * lineFade(p.x);
        float tone = hash12(floor(p)) * 0.06;
        return mix(base * (0.97 + tone), base * 0.72, grout);
    }
    if (uTexKind == 6) {                       // tronco de coqueiro: anéis e fibras
        float ring = fract(vLocal.y * 5.0);
        float rings = smoothstep(0.0, 0.18, ring) * smoothstep(1.0, 0.75, ring);
        float fiber = sin(atan(vLocal.z, vLocal.x) * 14.0) * 0.5 + 0.5;
        return base * (0.78 + 0.22 * rings) * (0.95 + 0.05 * fiber);
    }
    if (uTexKind == 7) {                       // folha: nervura central e listras
        float rib = smoothstep(0.0, 0.18, abs(vLocal.x));
        float veins = sin(vLocal.y * 22.0 + abs(vLocal.x) * 10.0) * lineFade(vLocal.y * 3.5);
        return base * (0.8 + 0.2 * rib) * (0.95 + 0.05 * veins);
    }
    if (uTexKind == 8) {                       // mármore: veios cinza suaves
        vec2 p = planar(n, vWorld);
        float v = sin(p.x * 2.2 + p.y * 1.3 + fbm(p * 1.8) * 6.0);
        return base * (0.95 + 0.05 * v) - vec3(0.06) * smoothstep(0.92, 1.0, v);
    }
    if (uTexKind == 9) {                       // reboco / gesso: granulado bem sutil
        return base * (0.96 + 0.06 * fbm(planar(n, vWorld) * 5.0));
    }
    return base;
}

// Animated cellular highlights, like the looping caustic textures of early 3D pools.
float waterCaustics(vec2 p, float time) {
    vec2 cell = floor(p);
    vec2 local = fract(p);
    float nearest = 8.0;
    float second = 8.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 offset = vec2(float(x), float(y));
            vec2 id = cell + offset;
            vec2 seed = fract(sin(vec2(dot(id, vec2(127.1, 311.7)),
                                       dot(id, vec2(269.5, 183.3)))) * 43758.5453);
            vec2 point = 0.5 + 0.28 * sin(time * 0.65 + seed * 6.28318);
            float d = length(offset + point - local);
            if (d < nearest) { second = nearest; nearest = d; }
            else { second = min(second, d); }
        }
    }
    return 1.0 - smoothstep(0.025, 0.12, second - nearest);
}
void main() {
    vec3 n = normalize(vNor);
    vec3 v = normalize(uCam - vWorld);
    if (!gl_FrontFacing) n = -n;
    float g = uGrad.x == uGrad.y ? 1.0 : smoothstep(uGrad.x, uGrad.y, vLocal.y);
    vec3 base = texturize(mix(uColor2, uColor.rgb, g), n);
    float alpha = uColor.a;

    if (uMode == 5) {
        float ndv = clamp(dot(n, v), 0.0, 1.0);
        float fresnel = 0.035 + 0.965 * pow(1.0 - ndv, 5.0);
        // Approximate the curved volume rather than tracing rays or rendering back faces.
        float path = uThickness * (0.35 + 0.65 * ndv);
        vec3 bent = refract(-v, n, 1.0 / 1.36);
        vec2 bend = (mat3(uView) * (bent + v)).xy;
        vec2 uv = gl_FragCoord.xy / uScreen.xy;
        vec2 offset = bend * path * uScreen.zw * 0.45 / max(length(uCam - vWorld), 1.0);
        // Keep the lens inside a few render pixels instead of jumping across furniture silhouettes.
        vec2 maxOffset = 2.5 / uScreen.xy;
        offset = clamp(offset, -maxOffset, maxOffset);
        vec2 inset = 0.5 / uScreen.xy;
        vec3 behind = texture(uScene, clamp(uv + offset, inset, 1.0 - inset)).rgb;
        // Preserve background detail, but prevent colored furniture from recoloring the slime.
        float sceneLuma = dot(behind, vec3(0.2126, 0.7152, 0.0722));
        float softLuma = 0.52 + (sceneLuma - 0.52) * 0.45;
        vec3 neutralScene = vec3(softLuma) + (behind - sceneLuma) * 0.08;
        vec3 tint = exp(-(1.0 - base) * (0.5 + path * 1.2) * alpha * 1.25);
        vec3 transmitted = neutralScene * tint;
        vec3 reflectedRay = reflect(-v, n);
        vec3 environment = mix(vec3(0.62, 0.83, 0.88), vec3(0.88, 0.98, 1.0),
                               smoothstep(-0.3, 0.65, reflectedRay.y));
        float softbox = pow(max(dot(reflectedRay, normalize(vec3(-0.6, 0.9, 0.5))), 0.0), 8.0);
        vec3 l = normalize(uSun);
        float highlight = pow(max(dot(n, normalize(l + v)), 0.0), uMat.y) * uMat.x;
        float internalLight = pow(max(dot(-n, l) * 0.5 + 0.5, 0.0), 3.0);
        vec3 volume = mix(base, vec3(1.0), 0.07) * (0.96 + internalLight * 0.08);
        vec3 gel = mix(volume, transmitted, 0.24);
        gel = mix(gel, environment, fresnel * 0.4);
        gel += vec3(0.88, 0.97, 1.0) * (highlight * 0.55 + softbox * 0.08);
        gel += uColor2 * (1.0 - ndv) * 0.025;
        // Transmission is already composited from the scene: do not blend raw background in twice.
        frag = vec4(gel, 1.0);
        return;
    }

    if (uMode == 1) {
        vec2 p = vWorld.xz;
        float a = p.x * 2.1 + p.y * 1.3 + uTime * 0.8;
        float b = p.y * 2.8 - p.x * 0.9 - uTime * 0.6;
        vec2 warp = vec2(sin(b), cos(a)) * 0.16;
        float caustic = waterCaustics(p * 2.3 + warp + vec2(uTime * 0.055, -uTime * 0.04), uTime);
        float wave = sin(a) * 0.5 + sin(b) * 0.25;
        // Turquoise depths, mint shallows, milky blue sky reflected on the surface.
        base = mix(uColor.rgb * vec3(0.65, 0.88, 1.0), uColor.rgb, 0.55 + wave * 0.2);
        base = mix(base, vec3(0.40, 0.92, 0.86), 0.12 + wave * 0.05);
        base = mix(base, uColor2, caustic * 0.48);
        n = normalize(vec3(-0.11 * cos(a) + 0.045 * cos(b), 1.0,
                           -0.065 * cos(a) - 0.14 * cos(b)));
        float fresnel = pow(1.0 - max(dot(n, v), 0.0), 3.0);
        float reflection = smoothstep(0.68, 0.96, sin(p.x * 0.65 + p.y * 0.9 + wave * 0.5));
        base = mix(base, vec3(0.80, 0.96, 1.0), fresnel * 0.42 + reflection * 0.12);
        base = mix(base, vec3(0.75, 0.95, 1.0), clamp(length(p - uCam.xz) / 90.0, 0.0, 0.6));
    } else if (uMode == 2) {
        float d = length(vLocal.xz);
        frag = vec4(uColor.rgb, uColor.a * smoothstep(1.0, 0.15, d));
        return;
    } else if (uMode == 3) {
        vec2 q = abs(fract(vWorld.xz) - 0.5);
        float line = smoothstep(0.455, 0.49, max(q.x, q.y));
        float checker = mod(floor(vWorld.x) + floor(vWorld.z), 2.0);
        base = mix(base, base * 0.95, checker);
        base = mix(base, uColor2, line);
    } else if (uMode == 4 || uMode == 6) {
        frag = vec4(base, alpha);
        return;
    } else if (uMode == 7) {
        float s = fract(vWorld.y * 1.7 + uTime * 1.9 + sin(vWorld.x * 11.0 + vWorld.z * 7.0) * 0.35);
        float streak = smoothstep(0.0, 0.2, s) * smoothstep(1.0, 0.55, s);
        vec3 c = mix(base, vec3(1.0), streak * 0.65);
        frag = vec4(c, alpha * (0.7 + 0.3 * streak));
        return;
    }

    vec3 l = normalize(uSun);
    vec3 sky = vec3(0.80, 0.92, 1.0);
    vec3 ground = vec3(0.98, 0.90, 0.80);
    vec3 hemi = mix(ground, sky, n.y * 0.5 + 0.5);
    float diff = max(dot(n, l), 0.0);
    // luz "embrulhada": sombra macia de argila em vez de corte duro
    float wrap = max((dot(n, l) + 0.45) / 1.45, 0.0);
    vec3 col = base * (hemi * 0.55 + vec3(1.0, 0.97, 0.9) * (0.25 * wrap + 0.4 * diff));
    vec3 h = normalize(l + v);
    float spec = pow(max(dot(n, h), 0.0), uMat.y) * uMat.x;
    float rim = pow(1.0 - max(dot(n, v), 0.0), 3.0) * uMat.z;
    col += spec + rim * vec3(0.9, 0.98, 1.0) + base * uMat.w;
    alpha = clamp(alpha + rim * 0.6 + spec * 0.5, 0.0, 1.0);
    frag = vec4(col, alpha);
}"""

    /** Triângulo de tela cheia sem buffer (gl_VertexID). */
    const val FULL_VS = """#version 300 es
out vec2 vUv;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}"""

    const val SKY_FS = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform float uTime;
out vec4 frag;
void main() {
    vec3 top = vec3(0.33, 0.73, 1.0);
    vec3 low = vec3(0.86, 0.96, 1.0);
    vec3 c = mix(low, top, pow(clamp(vUv.y, 0.0, 1.0), 0.9));
    float sun = smoothstep(0.55, 0.0, length((vUv - vec2(0.86, 0.92)) * vec2(1.6, 1.0)));
    c = mix(c, vec3(1.0), sun * 0.85);
    // nuvens de bolha bem simples
    float cl = sin(vUv.x * 9.0 + uTime * 0.05) * 0.5 + 0.5;
    c = mix(c, vec3(1.0), smoothstep(0.82, 0.98, cl) * smoothstep(0.55, 0.75, vUv.y) * 0.35);
    frag = vec4(c, 1.0);
}"""

    /** Filtro pixel art: amostra a cena pequena sem suavizar e quantiza com pontilhado Bayer. */
    const val PIXEL_FS = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTex;
uniform vec2 uLow;
out vec4 frag;
float bayer(vec2 p) {
    int x = int(mod(p.x, 4.0));
    int y = int(mod(p.y, 4.0));
    int i = x + y * 4;
    int m[16] = int[16](0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5);
    return float(m[i]) / 16.0 - 0.5;
}
void main() {
    vec2 px = floor(vUv * uLow);
    vec3 c = texture(uTex, (px + 0.5) / uLow).rgb;
    float levels = 48.0;
    c = floor(c * levels + 0.5 + bayer(px) * 0.20) / levels;
    frag = vec4(clamp(c, 0.0, 1.0), 1.0);
}"""
}
