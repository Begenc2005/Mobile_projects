package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** Dusk over the Karakum: dunes, a caravan, a yurt with its lamp lit, and the guls of a carpet along the keys. */
@Language("AGSL")
internal const val DESERT = """
/** Height of a dune's back at x. */
float dune(float x, float k) {
    float s = x * (0.55 + 0.32 * k) + 5.7 * k;
    float i = floor(s);
    float f = s - i;
    // Gentle toward the wind, steep behind the crest.
    float top = 0.60 + 0.16 * hash(float2(i, k));
    float rise = f < top ? sq(sin(f / top * 1.5708)) : 1.0 - smoothstep(0.0, 1.0, (f - top) / (1.0 - top));
    return rise * (0.5 + 0.5 * hash(float2(i, 4.0 + k))) + 0.10 * noise(float2(x * 2.0, k));
}
half3 sand(float2 q, float k, float d, float x0, float glow, float moonX) {
    // The shadow of the crest falls down the dune in a slanting, slightly curved line.
    float down = q.x - d * (1.5 - 0.3 * k) + 0.05 * sin(d * 24.0 + k * 2.0);
    float slope = (dune(down + 0.020, k) - dune(down - 0.020, k)) * 13.0;
    float lee = smoothstep(-0.10, -0.75, slope);
    float persp = 1.0 / (0.10 + d * 2.2);
    float wave = q.x * 26.0 + 5.0 * noise(float2(q.x * 3.0, d * 9.0 + k)) + d * 60.0 * persp * 0.25;
    float rip = sin(wave + d * persp * 38.0);
    float grain = noise(float2(q.x * 260.0, q.y * 260.0));
    half3 lit = mix(shine.rgb, high.rgb, 0.35) * (0.52 - 0.09 * k);
    half3 shade = mix(body.rgb, dark.rgb, 0.35) * 0.75 + low.rgb * 0.05;
    float side = sat(0.62 + 0.40 * slope * 0.5 * clamp((moonX - q.x) * 1.5, -1.0, 1.0) + 0.10 * rip * (1.0 - lee));
    half3 c = mix(lit * (0.30 + 0.75 * side), shade, lee * 0.85);
    c *= 0.90 + 0.18 * grain;
    c += mix(shine.rgb, high.rgb, 0.5) * exp(-d * 70.0) * 0.30 * (1.0 - 0.7 * lee);
    c += low.rgb * 0.10 * exp(-d * 9.0) + mix(mid.rgb, high.rgb, 0.4) * glow * 0.5;
    return c;
}
/** One eight-sided gol of a Turkmen carpet, quartered in two colours. */
half3 carpet(float2 g, float lit) {
    half3 red = half3(0.46, 0.07, 0.06);
    half3 ink = half3(0.10, 0.05, 0.09);
    half3 ivory = half3(0.90, 0.80, 0.62);
    half3 orange = half3(0.86, 0.36, 0.14);
    float2 a = abs(g);
    float oct = max(max(a.x * 0.80, a.y * 1.06), (a.x + a.y) * 0.68);
    half3 c = red;
    float quarter = g.x * g.y > 0.0 ? 1.0 : 0.0;
    c = mix(c, ivory, step(oct, 0.40));
    c = mix(c, mix(orange, ink, quarter), step(oct, 0.365));
    float tooth = step(0.5, fract((a.x + a.y) * 9.0));
    c = mix(c, ivory, step(oct, 0.30) * step(0.255, oct) * tooth);
    float star = max(a.x, a.y) + 0.45 * min(a.x, a.y);
    c = mix(c, ivory, step(oct, 0.235));
    c = mix(c, red, step(star, 0.20));
    c = mix(c, mix(ink, orange, quarter), step(star, 0.135));
    c = mix(c, ivory, step(a.x + a.y, 0.055));
    // Small crosses between the guls.
    float2 b = abs(abs(g) - float2(0.5, 0.0));
    float cross_ = min(max(b.x * 2.4, b.y), max(b.x, b.y * 2.4));
    c = mix(c, ivory, step(cross_, 0.085) * step(0.43, oct));
    c = mix(c, ink, step(cross_, 0.045) * step(0.43, oct));
    return c * (0.62 + 0.9 * lit) + orange * lit * 0.22 * step(oct, 0.40);
}
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float2 q = float2(uv.x * wide, uv.y);
    float flare = struck(uv.x, wide, 8.0, 1.7);
    // Dusk: a last red band of light under a sky full of stars.
    half3 c = mix(dark.rgb, body.rgb, smoothstep(0.0, 0.46, q.y));
    c = mix(c, mix(low.rgb, shine.rgb, 0.45), smoothstep(0.30, 0.66, q.y) * 0.86);
    c = mix(c, high.rgb, smoothstep(0.52, 0.70, q.y) * 0.55 * exp(-sq((q.x - wide * 0.36) * 0.75)));
    float2 w = float2(q.x * 0.86 + q.y * 0.5, q.y * 0.86 - q.x * 0.22 + wide * 0.11);
    float cloud = fbm(w * 3.0);
    float way = exp(-sq((w.y - 0.16) * 5.2)) * smoothstep(0.55, 0.12, q.y);
    c += mix(half3(0.62, 0.74, 0.95), high.rgb, 0.25) * way * smoothstep(0.22, 0.75, cloud) * 0.52;
    c *= 1.0 - way * 0.45 * smoothstep(0.45, 0.70, fbm(w * 5.0 + 9.0));
    float moonX = wide * 0.74;
    float2 m = (q - float2(moonX, 0.23)) / 0.085;
    float r = length(m);
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float2 s = q * (34.0 + 36.0 * k) + k * 3.0;
        float2 cell = floor(s);
        float pick = hash(cell + 7.0 * k);
        float2 d = fract(s) - 0.5 - 0.35 * (float2(hash(cell + 3.1), hash(cell + 8.7)) - 0.5);
        c += mix(half3(1.0, 0.90, 0.76), half3(0.80, 0.90, 1.0), hash(cell + 1.0)) * step(0.945 - 0.10 * way, pick)
             * exp(-dot(d, d) * 90.0) * (0.70 + 0.30 * sin(time * (1.0 + 3.0 * pick) + pick * 90.0)) * smoothstep(0.52, 0.10, q.y) * step(1.0, r);
    }
    // A young moon.
    float bite = length(m - float2(0.42, -0.24));
    c += high.rgb * exp(-r * 1.15) * 0.26;
    c = mix(c, half3(1.0, 0.96, 0.84), smoothstep(1.0, 0.95, r) * smoothstep(0.86, 0.92, bite) * 0.98);
    c += half3(0.5, 0.6, 0.7) * smoothstep(1.0, 0.95, r) * (1.0 - smoothstep(0.86, 0.92, bite)) * 0.07;

    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float line = 0.735 + 0.062 * k - (0.165 - 0.030 * k) * dune(q.x, k);
        float d = q.y - line;
        if (i == 1) {
            // A caravan walks along the ridge of the second dune.
            float walk = q.x - (fract(time * 0.0045 + 0.20) * (wide + 2.0) - 1.0);
            float slot = floor(walk / 0.155);
            if (slot >= 0.0 && slot < 6.0) {
                float cx = (fract(walk / 0.155) - 0.5) * 0.155;
                float gx = q.x - cx;
                float ground = 0.735 + 0.062 - 0.135 * dune(gx, 1.0);
                float s = 0.060 + 0.006 * hash(float2(slot, 2.0));
                float2 b = float2(cx, ground - q.y) / s;  // feet at zero, facing right
                float step_ = time * 2.4 + slot * 1.7;
                b.y -= 0.02 * abs(sin(step_));
                float shape = 9.0;
                shape = min(shape, length((b - float2(-0.05, 0.62)) * float2(0.86, 1.55)) - 0.30);   // body
                shape = min(shape, length((b - float2(-0.20, 0.86)) * float2(1.25, 1.0)) - 0.13);  // humps
                shape = min(shape, length((b - float2(0.12, 0.86)) * float2(1.25, 1.0)) - 0.13);
                float t = sat((b.x - 0.25) / 0.33);
                float neck = 0.58 - 0.20 * sin(t * 3.1416) + 0.42 * t * t;
                shape = min(shape, max(abs(b.y - neck) - 0.075 + 0.02 * t, abs(b.x - 0.42) - 0.18));
                shape = min(shape, length((b - float2(0.68, 1.00)) * float2(0.72, 1.35)) - 0.095);   // head
                for (int n = 0; n < 4; n++) {
                    float f = float(n);
                    float hip = f < 1.5 ? -0.28 + 0.07 * f : 0.12 + 0.07 * (f - 2.0);
                    float foot = hip + 0.11 * sin(step_ + f * 1.9) * sat(1.0 - b.y * 1.7);
                    shape = min(shape, max(abs(b.x - foot) - 0.032, abs(b.y - 0.28) - 0.28));
                }
                float load = max(abs(b.x + 0.04) - 0.17, abs(b.y - 0.70) - 0.12);
                float in_ = smoothstep(0.02, -0.02, shape);
                half3 hide = mix(dark.rgb * 0.6, low.rgb * 0.30, 0.35);
                c = mix(c, hide, in_);
                c = mix(c, half3(0.62, 0.12, 0.09) * (0.45 + 0.35 * step(0.5, fract(b.x * 9.0))), smoothstep(0.015, -0.015, load) * (0.9));
            }
        }
        if (d > -0.003) {
            half3 s = sand(q, k, max(d, 0.0), 0.0, flare * smoothstep(0.6, 1.0, uv.y), wide * 0.36);
            s = mix(s, mix(body.rgb, low.rgb, 0.42), (0.66 - 0.28 * k) * exp(-d * 2.0));
            c = mix(c, s, smoothstep(-0.002, 0.002, d));
        }
    }
    // A yurt with its lamp lit, and the smoke of a fire beside it.
    float2 y = (q - float2(wide * 0.155, 0.905)) / 0.235;
    float h = -y.y;
    float wall = max(abs(y.x) - 0.56, max(h - 0.44, -h));
    float dome = h > 0.44 ? length(float2(y.x * 0.80, (h - 0.44) * 1.12)) - 0.47 : 9.0;
    float yurt = min(wall, max(dome, 0.44 - h));
    float body_ = smoothstep(0.008, -0.008, yurt);
    if (body_ > 0.0) {
        float round_ = sqrt(max(0.0, 1.0 - sq(y.x / 0.60)));
        half3 felt = mix(half3(0.30, 0.22, 0.17), half3(0.86, 0.72, 0.54), 0.25 + 0.55 * round_ * (y.x > 0.0 ? 0.85 : 1.0));
        felt *= 0.62 + 0.10 * noise(float2(y.x * 60.0, h * 40.0));
        float lattice = step(0.86, max(fract((y.x / max(round_, 0.3)) * 6.0 + h * 9.0), fract(h * 9.0 - (y.x / max(round_, 0.3)) * 6.0)));
        felt = mix(felt, half3(0.44, 0.20, 0.10), lattice * step(h, 0.42) * 0.55);
        float bandY = abs(h - 0.42);
        float zig = step(0.5, fract(y.x * 7.0 + step(0.42, h) * 0.5));
        felt = mix(felt, mix(half3(0.62, 0.10, 0.08), half3(0.92, 0.80, 0.58), zig * step(bandY, 0.022)), step(bandY, 0.038));
        felt = mix(felt, half3(0.20, 0.13, 0.10), step(0.86, h));
        float door = max(abs(y.x) - 0.135, h - 0.36);
        half3 lamp = mix(mid.rgb, high.rgb, 0.45) * (0.95 + 0.10 * sin(time * 7.0) * noise(float2(time * 4.0, 1.0)) + 0.6 * flare);
        felt = mix(felt, lamp * (0.65 + 0.5 * exp(-dot(y + float2(0, 0.15), y + float2(0, 0.15)) * 30.0)), step(door, 0.0));
        felt = mix(felt, half3(0.55, 0.09, 0.07), step(door, 0.022) * step(0.0, door));
        felt += lamp * exp(-max(door, 0.0) * 9.0) * 0.16;
        c = mix(c, felt, body_);
    }
    c += mix(mid.rgb, high.rgb, 0.3) * exp(-dot(y * float2(1.0, 2.6), y * float2(1.0, 2.6)) * 1.9) * step(0.0, y.y) * 0.34;
    float2 fire = q - float2(wide * 0.155 + 0.235, 0.905);
    float flick = 0.75 + 0.25 * noise(float2(time * 9.0, 3.0));
    c += mix(low.rgb, mid.rgb, 0.7) * exp(-length(fire * float2(1.0, 1.5)) * 17.0) * 0.75 * flick;
    float tongue = length(float2(fire.x + 0.006 * sin(time * 9.0 + fire.y * 80.0), (fire.y + 0.020) * 0.50)) - 0.010 * flick;
    c = mix(c, half3(1.0, 0.84, 0.46), smoothstep(0.004, -0.002, tongue));
    float smokeX = fire.x - 0.05 * sin(fire.y * 9.0 + time * 0.7) * sat(-fire.y * 3.0) + 0.16 * sq(min(fire.y, 0.0));
    c = mix(c, mix(body.rgb, shine.rgb, 0.4), exp(-sq(smokeX / (0.010 - 0.075 * min(fire.y, 0.0)))) * step(fire.y, -0.03) * exp(fire.y * 4.2) * 0.32 * (0.5 + noise(float2(fire.x * 20.0, fire.y * 9.0 + time))));

    // The border of a carpet along the keys; its guls light up under the notes.
    float edge = 0.918;
    if (uv.y > edge) {
        float v = (uv.y - edge) / (1.0 - edge);
        float tile = (1.0 - edge) * 1.42;
        float s = q.x / tile;
        float lit = struck((floor(s) + 0.5) * tile / wide, wide, 34.0, 1.5) + 0.22 * energy;
        half3 rug = carpet(float2(fract(s) - 0.5, (v - 0.54) * 0.88), min(lit, 1.2));
        float hem = step(v, 0.10);
        rug = mix(rug, step(0.5, fract(q.x * 34.0)) > 0.5 ? half3(0.90, 0.80, 0.62) : half3(0.46, 0.07, 0.06), hem);
        rug *= 0.84 + 0.22 * noise(float2(q.x * 330.0, uv.y * 330.0));
        c = rug * (0.80 + 0.20 * v);
    }
    c *= 1.0 - 0.45 * smoothstep(0.035, 0.0, edge - uv.y) * step(uv.y, edge);
    return finish(c, p);
}
"""
