package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** A huge moon, a snow-capped mountain and a pagoda over still water with lanterns. The blossoms are drawn on top. */
@Language("AGSL")
internal const val SAKURA = """
half3 view(float2 q, float wide, float flare) {
    half3 c = mix(dark.rgb, body.rgb, smoothstep(0.0, 0.55, q.y));
    c = mix(c, shine.rgb, 0.86 * smoothstep(0.26, 0.74, q.y));
    float2 cell = q * 70.0;
    float2 off = fract(cell) - 0.5;
    c += half3(1.0, 0.94, 0.88) * step(0.975, hash(floor(cell))) * exp(-dot(off, off) * 30.0) * sat(0.5 - q.y * 1.5) * 1.3;
    float2 m = q - float2(wide * 0.70, 0.40);
    float r = length(m);
    float beat = 0.235 + 0.005 * energy;
    float2 face_ = float2(m.x * 0.8 - m.y * 0.6, m.x * 0.6 + m.y * 0.8);
    float sea = fbm(face_ * 9.0 + 2.0 + 0.9 * noise(face_ * 13.0));
    float crater = fbm(face_ * 31.0 + 8.0);
    half3 moon = mix(half3(1.0, 0.96, 0.86), high.rgb, smoothstep(0.36, 0.72, sea) * 0.60) * (0.90 + 0.18 * crater);
    c += high.rgb * exp(-max(r - beat, 0.0) * 5.0) * (0.34 + 0.35 * energy);
    c += high.rgb * exp(-sq((r - beat * 1.62) * 13.0)) * 0.05;
    c = mix(c, moon, smoothstep(beat, beat - 0.005, r) * 0.98);
    // Long thin clouds, lit from behind.
    float2 cq = float2(q.x * 0.85 - time * 0.020, q.y * 6.4);
    float cloud = fbm(cq + 0.7 * noise(cq * 0.7));
    float mist = smoothstep(0.42, 0.78, cloud) * smoothstep(0.04, 0.26, q.y);
    half3 lining = mix(mix(body.rgb, shine.rgb, 0.60), high.rgb, 0.55 * exp(-r * 3.4));
    c = mix(c, lining + 0.05, mist * 0.60);

    // The mountain, with snow running down its gullies.
    float mx = q.x - wide * 0.30;
    float slope = 0.36 * exp(-pow(abs(mx) * 1.75, 1.12)) ;
    float fuji = 0.72 - max(0.0, slope - 0.02) - 0.006 * noise(float2(q.x * 30.0, 1.0));
    fuji = max(fuji, 0.395 + 0.008 * noise(float2(q.x * 44.0, 3.0)));
    float d = q.y - fuji;
    if (d > -0.004 && q.y < 0.76) {
        float gully = noise(float2(mx / max(0.05, q.y - 0.30) * 6.5, q.y * 5.0));
        float face = sat(0.62 + 1.7 * mx + 0.45 * (gully - 0.5));
        half3 rock = mix(mix(body.rgb, dark.rgb, 0.30), mix(body.rgb, shine.rgb, 0.55), face * 0.62);
        float snow = smoothstep(0.035, -0.02, q.y - 0.475 - 0.115 * gully);
        rock = mix(rock, mix(mix(body.rgb, shine.rgb, 0.45), half3(1.0, 0.94, 0.92), 0.30 + 0.70 * face), snow);
        rock = mix(rock, mix(body.rgb, shine.rgb, 0.80), smoothstep(0.52, 0.74, q.y) * 0.85);
        c = mix(c, rock, smoothstep(-0.002, 0.003, d));
    }
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float hill = 0.690 + 0.030 * k - 0.13 * (fbm(float2(q.x * (0.9 + 0.55 * k) + 5.0 * k + 1.4, k)) - 0.30);
        float wood = 0.011 * (1.0 + 0.5 * k) * noise(float2(q.x * (62.0 - 12.0 * k), k * 3.0));
        float e = q.y - hill + wood;
        half3 near = mix(mix(body.rgb, shine.rgb, 0.52), dark.rgb, 0.22 + 0.27 * k);
        near += mix(shine.rgb, high.rgb, 0.4) * smoothstep(0.035, 0.0, e) * 0.10;
        near = mix(near, mix(body.rgb, shine.rgb, 0.72), smoothstep(0.0, 0.11, e) * (0.55 - 0.14 * k));
        c = mix(c, near, smoothstep(-0.002, 0.003, e));
    }
    // A pagoda among the trees.
    float2 g = (q - float2(wide * 0.555, 0.745)) / 0.31;
    float h = -g.y;
    if (h > 0.0 && h < 1.18 && abs(g.x) < 0.5) {
        float tier = floor(h * 5.0);
        float in_ = fract(h * 5.0);
        float shrink = 1.0 - 0.105 * tier;
        float room = step(abs(g.x), 0.135 * shrink) * step(in_, 0.66);
        float eave = (0.255 + 0.075 * pow(1.0 - in_, 3.0)) * shrink - (in_ - 0.60) * 0.42 * shrink;
        float curve = in_ - 0.58 - 0.55 * sq(abs(g.x) / shrink) * 1.6;
        float roof = step(abs(g.x), eave) * step(0.0, curve) * step(0.55, in_);
        float mast = step(abs(g.x), 0.010) * step(1.0, h) + step(length(float2(g.x, h - 1.07)), 0.022);
        float solid = h < 1.0 ? max(room, roof) : mast;
        half3 wood = mix(dark.rgb * 0.55, body.rgb * 0.5, 0.25);
        float pane = step(0.18, in_) * step(in_, 0.50) * step(0.25, fract(g.x / shrink * 15.0 + 0.5)) * room;
        wood = mix(wood, half3(1.0, 0.76, 0.42) * (0.92 + 0.5 * flare + 0.3 * energy), pane);
        wood += shine.rgb * roof * smoothstep(0.10, 0.0, curve) * 0.28;
        c = mix(c, wood, solid);
    }
    return c;
}
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float2 q = float2(uv.x * wide, uv.y);
    float flare = struck(uv.x, wide, 8.0, 1.7);
    float shore = 0.755;
    half3 c;
    if (q.y < shore) {
        c = view(q, wide, flare);
    } else {
        float depth = (q.y - shore) / (1.0 - shore);
        float2 w = float2(q.x * (4.0 + 5.0 * (1.0 - depth)), depth * 21.0 - time * 0.45);
        float ripple = noise(w) - 0.5 + 0.5 * (noise(w * 2.6 + 5.0) - 0.5);
        for (int i = 0; i < 8; i++) {
            float2 d = float2((uv.x - hits[i].x) * wide, (depth - 0.72) * 0.5);
            float r = length(d);
            ripple += hits[i].z * exp(-hits[i].y * 1.5 - sq((r - hits[i].y * 0.42) * 22.0)) * sin(r * 120.0 - hits[i].y * 28.0) * 0.8;
        }
        float2 m = float2(q.x + ripple * 0.032 * (0.3 + depth), shore - depth * 0.70 + ripple * 0.045 * depth);
        c = mix(view(m, wide, flare) * 0.90, mix(body.rgb, dark.rgb, 0.45), 0.16 + 0.32 * depth);
        // The moon leaves a path of broken light.
        float path_ = exp(-sq((q.x - wide * 0.70) * (4.6 - 2.0 * depth)));
        c += high.rgb * path_ * smoothstep(0.08, 0.42, ripple) * 0.75;
        // Paper lanterns drift by.
        for (int i = 0; i < 6; i++) {
            float k = float(i);
            float near = 0.18 + 0.13 * k;
            float at = fract(0.17 * k + 0.31 * hash(float2(k, 1.0)) + time * 0.0032 * (0.6 + near)) * (wide + 0.3) - 0.15;
            float s = 0.012 + 0.022 * near;
            float2 d = float2(q.x - at, q.y - shore - near * (1.0 - shore) + 0.003 * sin(time * 1.2 + k * 2.0)) / s;
            float box = smoothstep(1.0, 0.85, max(abs(d.x), abs(d.y + 0.9) * 0.9));
            float spill = exp(-d.x * d.x * 0.7) * exp(-max(d.y, 0.0) * 0.42) * step(0.0, d.y);
            half3 flame = half3(1.0, 0.66, 0.34);
            c += flame * exp(-dot(d + float2(0, 0.9), d + float2(0, 0.9)) * 0.16) * 0.26 + flame * spill * (0.30 + 0.5 * sat(ripple));
            c = mix(c, mix(flame, half3(1.0, 0.92, 0.70), exp(-dot(d + float2(0, 0.7), d + float2(0, 0.7)) * 1.6)) * (0.95 + 0.3 * flare), box);
        }
    }
    float fog = exp(-abs(q.y - shore) * 22.0) * (0.3 + 0.7 * noise(float2(q.x * 1.8 - time * 0.04, 2.0)));
    c = mix(c, mix(body.rgb, shine.rgb, 0.85), fog * 0.42);
    c += mix(mid.rgb, high.rgb, 0.4) * flare * smoothstep(0.62, 1.0, uv.y) * 0.28;
    return finish(c, p);
}
"""
