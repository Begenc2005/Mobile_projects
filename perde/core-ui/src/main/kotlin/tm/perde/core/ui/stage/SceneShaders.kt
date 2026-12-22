package tm.perde.core.ui.stage

import org.intellij.lang.annotations.Language
import tm.perde.core.ui.theme.ThemeId

/**
 * One little world per theme, painted by the graphics chip.
 *
 * Every scene knows the last eight notes (`hits`: position across the stage, seconds since the
 * strike, strength) and the loudness (`energy`), so the picture moves with the music and not just
 * behind it. All of them stay within a few dozen instructions per pixel and loop iteration.
 */
@Language("AGSL")
private const val COMMON = """
uniform float2 size;
uniform float time;
uniform float energy;
uniform float3 hits[8];
layout(color) uniform half4 dark;
layout(color) uniform half4 body;
layout(color) uniform half4 shine;
layout(color) uniform half4 low;
layout(color) uniform half4 mid;
layout(color) uniform half4 high;

float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1, 0)), f.x),
               mix(hash(i + float2(0, 1)), hash(i + float2(1, 1)), f.x), f.y);
}
float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = float2(p.x * 1.62 - p.y * 1.18, p.x * 1.18 + p.y * 1.62);
        a *= 0.5;
    }
    return v;
}
half3 tone(float x) { return x < 0.5 ? mix(low.rgb, mid.rgb, x * 2.0) : mix(mid.rgb, high.rgb, x * 2.0 - 1.0); }
half4 finish(half3 c, float2 p) { return half4(c + (hash(p) - 0.5) * 0.014, 1.0); }
"""

/** Velvet with a gold-fringed drape, sweeping spotlights and footlights. */
@Language("AGSL")
private const val HALL = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = clamp(size.x / size.y, 1.2, 4.5);
    float x = uv.x * wide;
    float push = 0.0;
    float flare = 0.0;
    for (int i = 0; i < 8; i++) {
        float d = (uv.x - hits[i].x) * wide;
        float a = hits[i].y;
        float f = hits[i].z * exp(-a * 1.9);
        push += f * sin(d * 16.0 - a * 11.0) * exp(-d * d * 2.6);
        flare += f * exp(-d * d * 7.0);
    }
    float hang = uv.y * uv.y;
    float sway = sin(uv.y * 2.4 + time * 0.35 + x) * (0.016 + 0.03 * energy) * (0.3 + hang)
               + push * 0.03 * (0.25 + hang);
    float u = x + sway;
    float broad = sin(u * 9.0 + sin(u * 2.7 + time * 0.09) * 1.5);
    float fine = sin(u * 23.0 + broad * 1.4);
    float fold = clamp(0.5 + 0.36 * broad + 0.16 * fine, 0.0, 1.0);
    fold = fold * fold * (3.0 - 2.0 * fold);
    float lamp = 0.0;
    for (int i = 0; i < 2; i++) {
        float side = float(i) * 2.0 - 1.0;
        float aim = 0.5 + side * (0.17 + 0.10 * sin(time * 0.31 + side * 1.7));
        float from = 0.5 + side * 0.62;
        float axis = mix(from, aim, uv.y * 1.08 + 0.06);
        float spread = 0.055 + 0.15 * uv.y;
        float d = (uv.x - axis) / spread;
        lamp += exp(-d * d) * (0.42 + 0.35 * uv.y);
    }
    float middle = exp(-pow((uv.x - 0.5) * 1.9, 2.0));
    float light = 0.20 * middle + lamp * (0.75 + 0.5 * energy);
    float foot = smoothstep(0.45, 1.0, uv.y);
    half3 c = mix(dark.rgb, body.rgb, fold * (0.16 + 0.95 * light));
    c += shine.rgb * pow(fold, 5.0) * light * (0.12 + 0.35 * energy);
    c += shine.rgb * foot * foot * (0.05 + 0.10 * middle + 0.18 * energy + 0.55 * flare);
    float lampRow = pow(0.5 + 0.5 * cos(uv.x * wide * 14.0), 24.0);
    c += high.rgb * lampRow * exp(-(1.0 - uv.y) * 34.0) * (0.35 + 0.5 * energy);
    // The drape above the stage, in swags with a gold hem.
    float arc = fract(x * 0.95 + 0.5) - 0.5;
    float hem = (0.155 - 0.30 * arc * arc) + 0.004 * sin(time * 0.6 + x * 3.0);
    float over = smoothstep(0.004, -0.004, uv.y - hem);
    float pleat = 0.5 + 0.5 * sin((uv.y * 1.6 + arc * arc * 2.6) * 70.0);
    half3 drape = mix(dark.rgb, body.rgb * 1.12, 0.25 + 0.55 * pleat) * (0.55 + 0.55 * middle);
    float gold = smoothstep(0.016, 0.004, abs(uv.y - hem + 0.012));
    drape = mix(drape, high.rgb * (0.62 + 0.35 * sin(x * 260.0)), gold * 0.85);
    c = mix(c * (1.0 - 0.45 * smoothstep(0.06, 0.0, uv.y - hem) * (1.0 - over)), drape, over);
    return finish(c, p);
}
"""

/** Northern lights over snowy ridges; every note sends a flare up through them. */
@Language("AGSL")
private const val AURORA = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = clamp(size.x / size.y, 1.2, 4.5);
    float x = uv.x * wide;
    half3 c = mix(dark.rgb, body.rgb, pow(uv.y, 1.4));
    float2 cell = floor(p / (size.y / 90.0));
    float star = hash(cell);
    float2 off = fract(p / (size.y / 90.0)) - 0.5;
    c += half3(0.9, 0.95, 1.0) * step(0.985, star) * exp(-dot(off, off) * 18.0)
         * (0.35 + 0.4 * sin(time * (1.0 + star * 3.0) + star * 400.0)) * (1.0 - uv.y);
    float flare = 0.0;
    for (int i = 0; i < 8; i++) {
        float d = (uv.x - hits[i].x) * wide;
        flare += hits[i].z * exp(-hits[i].y * 1.4) * exp(-d * d * 9.0);
    }
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float drift = time * (0.045 + 0.02 * k);
        float line = 0.60 - 0.14 * k + 0.20 * (fbm(float2(x * 0.75 + k * 7.3, drift)) - 0.5)
                   + 0.045 * sin(x * 1.9 + time * 0.22 + k * 2.0);
        float up = line - uv.y;
        float ray = 0.45 + 0.75 * noise(float2(x * (13.0 + 5.0 * k) + sin(time * 0.3 + x) , drift * 5.0));
        float veil = smoothstep(-0.035, 0.012, up) * exp(-max(up, 0.0) * (7.5 - 3.2 * min(1.0, energy + flare)));
        half3 hue = mix(tone(0.42 + 0.10 * k), high.rgb, clamp(up * 2.6, 0.0, 1.0));
        c += hue * veil * ray * (0.50 - 0.11 * k) * (0.75 + 0.8 * energy + 1.5 * flare);
    }
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float scale = 1.5 + 1.1 * k;
        float ridge = 0.76 + 0.085 * k - 0.17 * (fbm(float2(x * scale + 11.0 * k, 3.7 * k)) - 0.25) * (1.25 - 0.3 * k);
        float in_ = smoothstep(-0.003, 0.004, uv.y - ridge);
        float snow = (0.55 + 0.45 * noise(float2(x * scale * 7.0, k * 5.0))) * exp(-(uv.y - ridge) * 24.0);
        half3 rock = mix(body.rgb * (0.62 - 0.20 * k), dark.rgb * 0.8, 0.25 * k + 0.15);
        half3 lit = tone(0.45) * (0.10 + 0.20 * energy + 0.35 * flare);
        c = mix(c, rock + (half3(0.30, 0.38, 0.44) * (0.55 - 0.13 * k) + lit) * snow + lit * 0.18, in_);
    }
    return finish(c, p);
}
"""

/** Gas clouds, layered stars and a ringed planet. */
@Language("AGSL")
private const val COSMIC = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = clamp(size.x / size.y, 1.2, 4.5);
    float2 q = float2(uv.x * wide, uv.y);
    float t = time * 0.018;
    float2 warp = float2(fbm(q * 1.3 + t), fbm(q * 1.3 - t + 4.7));
    float gas = fbm(q * 1.7 + warp * 1.9 + float2(t * 1.6, 0.0));
    float veil = fbm(q * 2.6 - warp * 1.4 + 9.1);
    half3 c = dark.rgb;
    c += body.rgb * smoothstep(0.30, 0.85, gas) * 1.25;
    c += mid.rgb * pow(smoothstep(0.42, 0.95, gas * 0.75 + veil * 0.45), 2.0) * (0.34 + 0.5 * energy);
    c += high.rgb * pow(smoothstep(0.55, 1.0, veil * 0.8 + warp.x * 0.42), 3.0) * (0.30 + 0.6 * energy);
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float grid = size.y / (34.0 + 26.0 * k);
        float2 s = p / grid + float2(time * (0.09 - 0.025 * k), 0.0);
        float2 cell = floor(s);
        float pick = hash(cell + k * 17.0);
        float2 d = fract(s) - 0.5 - 0.3 * (float2(hash(cell + 3.1), hash(cell + 8.7)) - 0.5);
        float blink = 0.65 + 0.35 * sin(time * (1.0 + 3.0 * pick) + pick * 90.0);
        float r = dot(d, d);
        float flare = exp(-abs(d.x) * 26.0) * exp(-abs(d.y) * 5.0) + exp(-abs(d.y) * 26.0) * exp(-abs(d.x) * 5.0);
        c += mix(half3(1.0), shine.rgb, half(hash(cell + 1.3))) * step(0.93, pick)
             * (exp(-r * 90.0) + (i == 0 ? 0.22 * flare : 0.0)) * blink * (0.95 - 0.2 * k);
    }
    for (int i = 0; i < 8; i++) {
        float2 d = float2((uv.x - hits[i].x) * wide, uv.y - 1.0 + hits[i].y * 0.55);
        float f = hits[i].z * exp(-hits[i].y * 1.8);
        c += tone(hits[i].x) * f * (0.05 / (0.03 + dot(d, d) * 9.0)) * 0.42;
    }
    float2 centre = float2(wide * 0.835, 0.34);
    float2 b = q - centre;
    float radius = 0.135;
    float rr = length(b) / radius;
    float2 ring = float2(b.x * 0.94 + b.y * 0.34, (b.y * 0.94 - b.x * 0.34) * 3.6) / radius;
    float rd = length(ring);
    float band = smoothstep(1.38, 1.44, rd) * smoothstep(2.25, 2.15, rd) * (0.55 + 0.45 * sin(rd * 46.0));
    float front = step(0.0, ring.y);
    half3 dust = mix(shine.rgb, high.rgb, 0.5) * band * 0.75;
    if (rr < 1.0) {
        float z = sqrt(1.0 - rr * rr);
        float3 n = float3(b / radius, z);
        float sun = clamp(dot(n, normalize(float3(-0.72, -0.45, 0.52))), 0.0, 1.0);
        float belts = 0.5 + 0.5 * sin((n.y * 0.94 - n.x * 0.34) * 13.0 + 2.2 * noise(float2(n.x * 3.0 + time * 0.05, n.y * 9.0)));
        half3 ground = mix(body.rgb * 1.7, mix(shine.rgb, high.rgb, 0.55), belts * 0.72);
        c = mix(c, ground * (0.05 + 1.05 * sun) + shine.rgb * pow(1.0 - z, 3.0) * 0.35 * sun, smoothstep(1.0, 0.975, rr));
        c = mix(c, dust, band * front);
    } else {
        c = mix(c, dust, band * 0.9);
        c += shine.rgb * exp(-(rr - 1.0) * 9.0) * 0.10;
    }
    return finish(c, p);
}
"""

/** Below the surface: shafts of sunlight, caustics and rings from every note. */
@Language("AGSL")
private const val OCEAN = """
float web(float2 q, float t) {
    float2 i = q;
    float c = 0.0;
    for (int n = 0; n < 4; n++) {
        float k = t * (1.0 - 3.0 / float(n + 2));
        i = q + float2(cos(k - i.x) + sin(k + i.y), sin(k - i.y) + cos(k + i.x));
        c += 1.0 / max(0.2, length(float2(q.x / (sin(i.x + k) * 90.0), q.y / (cos(i.y + k) * 90.0))) * 100.0);
    }
    return c;
}
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = clamp(size.x / size.y, 1.2, 4.5);
    float2 q = float2(uv.x * wide, uv.y);
    float2 bend = float2(0.0);
    float ringLight = 0.0;
    for (int i = 0; i < 8; i++) {
        float2 d = float2((uv.x - hits[i].x) * wide, uv.y - 1.0);
        float r = length(d);
        float a = hits[i].y;
        float wave = exp(-pow((r - a * 0.62) * 13.0, 2.0)) * hits[i].z * exp(-a * 1.25);
        bend += d / max(r, 0.02) * wave * 0.05;
        ringLight += wave;
    }
    q += bend;
    float deep = clamp(q.y, 0.0, 1.0);
    half3 c = mix(mix(shine.rgb, body.rgb, smoothstep(0.0, 0.42, deep)), dark.rgb, smoothstep(0.25, 1.05, deep));
    float2 sun = float2(wide * 0.42, -0.34);
    float2 from = q - sun;
    float angle = atan(from.x, from.y);
    float shaft = 0.55 * noise(float2(angle * 11.0 + time * 0.10, time * 0.13))
                + 0.45 * noise(float2(angle * 23.0 - time * 0.16, 3.0 + time * 0.09));
    shaft = pow(smoothstep(0.34, 0.95, shaft), 1.5) * exp(-from.y * 1.15) * exp(-angle * angle * 0.75);
    c += mix(shine.rgb, high.rgb, 0.35) * shaft * (0.95 + 0.8 * energy);
    float top = exp(-deep * 9.0);
    float net = clamp(web(float2(q.x * 7.5, q.y * 20.0 + 3.0), time * 0.55) * 0.35, 0.0, 1.4);
    c += half3(0.75, 0.95, 1.0) * top * net * 0.42;
    float bed = smoothstep(0.72, 1.0, deep);
    c += shine.rgb * bed * pow(net * 0.72, 2.0) * (0.16 + 0.3 * energy);
    c += mid.rgb * ringLight * 0.34;
    return finish(c, p);
}
"""

/** A huge warm moon behind drifting mist and layered hills. The blossoms are drawn on top. */
@Language("AGSL")
private const val SAKURA = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = clamp(size.x / size.y, 1.2, 4.5);
    float2 q = float2(uv.x * wide, uv.y);
    half3 c = mix(dark.rgb, body.rgb, smoothstep(0.0, 0.62, uv.y));
    c = mix(c, shine.rgb, 0.80 * smoothstep(0.34, 0.86, uv.y));
    float2 m = q - float2(wide * 0.70, 0.57);
    float r = length(m);
    float beat = 0.27 + 0.006 * energy;
    float disc = smoothstep(beat, beat - 0.006, r);
    float sea = fbm(m * 7.0 + 2.0);
    half3 moon = mix(half3(1.0, 0.95, 0.84), high.rgb, smoothstep(0.38, 0.75, sea) * 0.55);
    c += high.rgb * exp(-max(r - beat, 0.0) * 5.2) * (0.36 + 0.35 * energy);
    c = mix(c, moon, disc * 0.97);
    float cloud = fbm(float2(q.x * 1.15 - time * 0.024, q.y * 5.2));
    float mist = smoothstep(0.46, 0.80, cloud) * smoothstep(0.06, 0.35, uv.y) * (1.0 - 0.55 * uv.y);
    c = mix(c, mix(body.rgb, shine.rgb, 0.62) + 0.05, mist * 0.62);
    float flare = 0.0;
    for (int i = 0; i < 8; i++) {
        float d = (uv.x - hits[i].x) * wide;
        flare += hits[i].z * exp(-hits[i].y * 1.7) * exp(-d * d * 8.0);
    }
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float hill = 0.74 + 0.075 * k - 0.15 * (fbm(float2(q.x * (0.8 + 0.5 * k) + 5.0 * k + 1.4, k)) - 0.3)
                   - (i == 0 ? 0.24 * exp(-pow(abs(q.x - wide * 0.27) * 1.9, 1.15)) : 0.0);
        float in_ = smoothstep(-0.002, 0.004, uv.y - hill);
        half3 far = mix(mix(body.rgb, shine.rgb, 0.45), dark.rgb, 0.30 + 0.30 * k);
        if (i == 0) {
            float cap = smoothstep(0.045, 0.0, uv.y - hill - 0.02 * noise(float2(q.x * 26.0, 1.0)))
                      * smoothstep(0.58, 0.52, hill);
            far = mix(far, half3(0.96, 0.90, 0.90), cap * 0.8);
        }
        far += mix(shine.rgb, high.rgb, 0.4) * smoothstep(0.10, 0.0, uv.y - hill) * 0.10;
        c = mix(c, far, in_);
    }
    c += mix(mid.rgb, high.rgb, 0.4) * flare * smoothstep(0.5, 1.0, uv.y) * 0.5;
    return finish(c, p);
}
"""

/** A fire on the keys: flames leap where the notes are. */
@Language("AGSL")
private const val EMBER = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = clamp(size.x / size.y, 1.2, 4.5);
    float2 q = float2(uv.x * wide, 1.0 - uv.y);
    float lift = 0.0;
    for (int i = 0; i < 8; i++) {
        float d = (uv.x - hits[i].x) * wide;
        float a = hits[i].y;
        lift += hits[i].z * exp(-a * 1.35) * smoothstep(0.0, 0.07, a) * exp(-d * d * 15.0);
    }
    float smoke = fbm(float2(q.x * 1.6, q.y * 1.5 - time * 0.10) + fbm(q * 1.3 + time * 0.03));
    half3 c = mix(dark.rgb, body.rgb, smoothstep(0.35, 0.95, smoke) * 0.75);
    c += low.rgb * exp(-q.y * 2.6) * (0.20 + 0.25 * energy);
    float rise = time * 1.05;
    float2 f = float2(q.x * 3.1, q.y * 2.0 - rise);
    float curl = fbm(f + 0.6 * fbm(f * 1.7 + time * 0.35));
    float tall = 0.22 + 0.13 * energy + 0.40 * min(lift, 1.0) + 0.12 * noise(float2(q.x * 2.0, time * 0.5));
    float heat = curl * 1.45 + 0.02 - q.y / tall;
    float flame = smoothstep(0.02, 0.70, heat);
    half3 fire = mix(low.rgb * 0.75, mid.rgb, smoothstep(0.12, 0.46, flame));
    fire = mix(fire, high.rgb, smoothstep(0.46, 0.80, flame));
    fire = mix(fire, half3(1.0, 0.95, 0.80), smoothstep(0.90, 1.0, flame) * 0.45);
    c = mix(c, fire, smoothstep(0.0, 0.36, flame) * 0.88);
    return finish(c, p);
}
"""

/** A city at night: towers as an equalizer, a wet street that mirrors them, light trails. */
@Language("AGSL")
private const val NEON = """
half3 city(float2 q, float wide) {
    half3 c = mix(body.rgb * 0.95, dark.rgb, smoothstep(0.75, 0.0, q.y));
    float glow = exp(-abs(q.y - 0.70) * 5.0);
    c += mix(mid.rgb, high.rgb, smoothstep(0.2, 0.8, q.x / wide + 0.1 * sin(time * 0.2))) * glow * (0.20 + 0.35 * energy);
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float w = 0.105 + 0.040 * k;
        float slot = floor(q.x / w + 13.0 * k);
        float in_ = fract(q.x / w + 13.0 * k);
        float seed = hash(float2(slot, 3.0 + k));
        float hit = 0.0;
        for (int n = 0; n < 8; n++) {
            float d = (slot + 0.5 - 13.0 * k) * w - hits[n].x * wide;
            hit += hits[n].z * exp(-hits[n].y * 2.0) * exp(-d * d * 22.0);
        }
        float tall = (0.12 + 0.36 * seed) * (0.72 + 0.18 * k) + 0.05 * k
                   + (0.10 * energy * (0.5 + 0.5 * sin(time * 3.0 + slot * 2.1)) + 0.13 * min(hit, 1.0)) * (i == 1 ? 1.0 : 0.45);
        float roof = 0.72 - tall * (1.08 - 0.20 * k);
        float body_ = step(roof, q.y) * smoothstep(0.0, 0.03, in_) * smoothstep(1.0, 0.97, in_);
        half3 wall = mix(body.rgb * 0.55, dark.rgb, 0.35 + 0.28 * k);
        float2 pane = float2(in_ * (3.0 + floor(seed * 3.0)), (q.y - roof) * 34.0);
        float lit = step(0.66, hash(floor(pane) + slot * 7.0 + k * 31.0 + floor(time * 0.12 + seed * 9.0)));
        float2 e = abs(fract(pane) - 0.5);
        float window = step(e.x, 0.27) * step(e.y, 0.29) * lit;
        half3 lamp = mix(mix(shine.rgb, high.rgb, step(0.55, hash(float2(slot, 9.0 + k)))), half3(1.0, 0.86, 0.62), 0.45);
        wall += lamp * window * (0.24 + 0.16 * k + 0.6 * hit + 0.25 * energy);
        wall += tone(hash(float2(slot, 5.0))) * smoothstep(0.011, 0.0, abs(q.y - roof - 0.004)) * (0.65 + 1.4 * hit);
        c = mix(c, wall, body_);
    }
    return c;
}
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = clamp(size.x / size.y, 1.2, 4.5);
    float2 q = float2(uv.x * wide, uv.y);
    float street = 0.72;
    half3 c;
    if (q.y < street) {
        c = city(q, wide);
    } else {
        float depth = (q.y - street) / (1.0 - street);
        float ripple = (noise(float2(q.x * 7.0, depth * 34.0 - time * 1.1)) - 0.5) * (0.015 + 0.055 * depth);
        c = city(float2(q.x + ripple, street - (q.y - street) * 1.55), wide) * (0.62 - 0.25 * depth) + dark.rgb * 0.3;
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float way = i < 2 ? 1.0 : -1.0;
            float lane = 0.18 + 0.22 * k;
            float x = fract(q.x / wide * way - time * (0.10 + 0.035 * k) + 0.37 * k);
            float trail = smoothstep(0.0, 0.32, x) * smoothstep(0.345, 0.32, x);
            float d = (depth - lane) * 17.0;
            c += (way > 0.0 ? shine.rgb : high.rgb) * trail * exp(-d * d) * (0.75 + 0.5 * energy);
        }
        for (int i = 0; i < 8; i++) {
            float d = (uv.x - hits[i].x) * wide;
            c += tone(hits[i].x) * hits[i].z * exp(-hits[i].y * 1.9) * exp(-d * d * 26.0) * depth * 0.6;
        }
    }
    return finish(c, p);
}
"""

/** Walnut boards by candlelight. */
@Language("AGSL")
private const val WOOD = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = clamp(size.x / size.y, 1.2, 4.5);
    float2 q = float2(uv.x * wide, uv.y);
    float board = q.x * 2.6;
    float id = floor(board);
    float in_ = fract(board);
    float2 g = float2(q.x * 9.0 + id * 13.7, q.y * 0.42 + id * 3.1);
    float knot = fbm(float2(g.x * 0.30, g.y * 1.1));
    float grain = 0.5 + 0.5 * sin((g.x * 1.5 + knot * 5.0) * 4.6);
    float pores = noise(float2(q.x * 210.0, q.y * 7.0 + id * 5.0));
    half3 wood = mix(dark.rgb, body.rgb, 0.36 + 0.42 * grain * (0.6 + 0.4 * knot) + 0.13 * hash(float2(id, 2.0)));
    wood *= 0.86 + 0.20 * pores;
    float seam = smoothstep(0.0, 0.028, in_) * smoothstep(1.0, 0.972, in_);
    wood *= 0.34 + 0.66 * seam;
    float light = 0.0;
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float flicker = 0.86 + 0.10 * noise(float2(time * 3.6, k * 9.0)) + 0.08 * sin(time * 1.3 + k * 2.0);
        float2 d = q - float2(wide * (0.14 + 0.36 * k), 0.60 - 0.10 * abs(k - 1.0));
        light += flicker * exp(-dot(d, d) * 3.1);
    }
    float warm = 0.0;
    for (int i = 0; i < 8; i++) {
        float2 d = float2((uv.x - hits[i].x) * wide, (uv.y - 1.0) * 0.8);
        warm += hits[i].z * exp(-hits[i].y * 1.6) * exp(-dot(d, d) * 7.0);
    }
    float shade = 0.20 + 1.02 * light + 0.35 * energy;
    half3 c = wood * shade + wood * shine.rgb * (light * 0.55 + warm * 1.5);
    c += shine.rgb * pow(grain, 6.0) * light * 0.10;
    c *= 0.55 + 0.45 * smoothstep(0.0, 0.22, uv.y);
    return finish(c, p);
}
"""

/** Wet paper: every note is a drop of colour that spreads and dries. */
@Language("AGSL")
private const val PAPER = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = clamp(size.x / size.y, 1.2, 4.5);
    float2 q = float2(uv.x * wide, uv.y);
    float fibre = fbm(q * 34.0) * 0.6 + noise(q * 150.0) * 0.4;
    half3 c = mix(body.rgb, dark.rgb, 0.10 + 0.38 * fibre * 0.5 + 0.20 * uv.y);
    float wash = fbm(q * 1.5 + float2(time * 0.015, 0.0) + fbm(q * 2.2));
    c = mix(c, mix(half3(1.0), low.rgb, 0.24), smoothstep(0.42, 0.85, wash) * 0.42 * (1.0 - uv.y));
    c = mix(c, mix(half3(1.0), high.rgb, 0.24), smoothstep(0.48, 0.90, fbm(q * 1.3 + 7.0 - time * 0.012)) * 0.36);
    for (int i = 0; i < 8; i++) {
        float a = hits[i].y;
        float2 d = q - float2(hits[i].x * wide, 0.93 - 0.10 * hash(float2(hits[i].x, 1.0)) - min(a, 1.4) * 0.20 * hits[i].z);
        float edge = 0.62 * (fbm(d * 5.0 + hits[i].x * 40.0) - 0.45) + 0.12 * (noise(d * 21.0) - 0.5);
        float r = length(d) * (1.0 + edge);
        float reach = (0.10 + 0.26 * hits[i].z) * (1.0 - exp(-a * 2.6));
        float spot = smoothstep(reach, reach * 0.55, r);
        float rim = smoothstep(reach * 0.16, 0.0, abs(r - reach * 0.93));
        float dry = exp(-a * 0.62) * step(0.001, hits[i].z);
        c = mix(c, tone(hits[i].x), (0.46 * spot + 0.36 * rim * step(r, reach * 1.1)) * dry);
    }
    float line = 1.0;
    for (int i = 0; i < 5; i++) {
        float y = 0.30 + 0.045 * float(i) + (0.012 + 0.035 * energy) * sin(q.x * 2.3 - time * 0.8 + float(i) * 0.25);
        line = min(line, smoothstep(0.0, 0.0035, abs(uv.y - y)));
    }
    c = mix(mix(c, half3(0.28, 0.32, 0.36), 0.28), c, line);
    return finish(c, p);
}
"""

internal fun shaderOf(id: ThemeId): String = COMMON + when (id) {
    ThemeId.ConcertHall -> HALL
    ThemeId.Aurora -> AURORA
    ThemeId.Cosmic -> COSMIC
    ThemeId.Ocean -> OCEAN
    ThemeId.Sakura -> SAKURA
    ThemeId.Ember -> EMBER
    ThemeId.NeonNight -> NEON
    ThemeId.ClassicWood -> WOOD
    ThemeId.MinimalWhite -> PAPER
}
