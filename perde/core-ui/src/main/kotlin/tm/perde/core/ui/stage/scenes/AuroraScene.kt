package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** Northern lights over snowy ridges and spruces, mirrored in a lake; every note sends a flare up. */
@Language("AGSL")
internal const val AURORA = """
half3 sky(float2 q, float wide, float flare) {
    half3 c = mix(dark.rgb, body.rgb, pow(sat(q.y * 1.25), 1.5));
    float2 cell = q * 95.0;
    float pick = hash(floor(cell));
    float2 off = fract(cell) - 0.5;
    c += half3(0.88, 0.95, 1.0) * step(0.965, pick) * exp(-dot(off, off) * (14.0 + 60.0 * fract(pick * 71.0)))
         * (0.40 + 0.45 * sin(time * (1.0 + pick * 3.0) + pick * 400.0)) * sat(1.1 - q.y * 1.3);
    float milk = noise(float2(q.x * 1.4 + q.y * 1.7, q.y * 2.2 - q.x * 0.5));
    c += body.rgb * milk * milk * 0.24;
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float drift = time * (0.045 + 0.02 * k);
        float bend = noise(float2(q.x * 0.9 + k * 7.3, drift)) + 0.45 * noise(float2(q.x * 2.3 - k * 3.1, drift * 1.7 + 4.0));
        float line = 0.60 - 0.13 * k + 0.26 * (bend - 0.72) + 0.04 * sin(q.x * 1.9 + time * 0.22 + k * 2.0);
        float up = line - q.y;
        // Fine rays stand on a bright lower hem and fade upward, green below and red at the top.
        float slant = q.x + up * 0.12;
        float ray = 0.30 + 0.62 * noise(float2(slant * (15.0 + 6.0 * k), drift * 5.0))
                  + 0.38 * noise(float2(slant * (47.0 + 9.0 * k), drift * 11.0 + 3.0));
        float tall = 6.4 - 2.6 * min(1.0, energy + flare) + 3.0 * noise(float2(q.x * 3.0 + k, drift * 2.0));
        float veil = smoothstep(-0.028, 0.010, up) * exp(-max(up, 0.0) * tall);
        half3 hue = mix(mix(half3(0.85, 1.0, 0.92), tone(0.40 + 0.08 * k), sat(0.35 + up * 9.0)), high.rgb, sat(up * 2.4 - 0.15));
        hue = mix(hue, half3(0.95, 0.32, 0.42), sat(up * 2.3 - 0.75) * 0.75);
        c += hue * veil * ray * (0.47 - 0.10 * k) * (0.70 + 0.7 * energy + 1.5 * flare);
    }
    return c;
}
half3 land(float2 q, float wide, half3 c, float flare) {
    float glow = 0.16 + 0.22 * energy + 0.45 * flare;
    for (int i = 0; i < 2; i++) {
        float k = float(i);
        float scale = 1.5 + 0.9 * k;
        float base = fbm(float2(q.x * scale + 11.0 * k + 3.0, 3.7 * k));
        float peak = abs(fract(q.x * (0.62 + 0.25 * k) + 0.3 * k) - 0.5);
        float ridge = 0.655 + 0.055 * k - 0.14 * (base - 0.30) - (0.30 - 0.12 * k) * (0.5 - peak) * (0.35 + 1.0 * hash(float2(floor(q.x * (0.62 + 0.25 * k) + 0.3 * k), k)));
        float d = q.y - ridge;
        if (d > -0.004) {
            // Crags that catch the light from one side.
            float crag = fbm(float2(q.x * 13.0 + d * 9.0, q.y * 17.0 + k * 5.0));
            float crag2 = fbm(float2(q.x * 13.0 + d * 9.0 + 0.35, q.y * 17.0 + k * 5.0));
            float face = sat(0.5 + (crag - crag2) * 3.6);
            float cover = smoothstep(0.30, 0.62, crag + 0.42 - d * 3.2);
            half3 rock = mix(dark.rgb, body.rgb, 0.45 - 0.12 * k);
            half3 snow = mix(body.rgb * 1.15, half3(0.72, 0.84, 0.92), face) * (0.62 - 0.10 * k) + tone(0.45) * glow * face * 0.9;
            half3 hill = mix(rock * (0.45 + 0.6 * face), snow, cover);
            hill = mix(hill, body.rgb * 0.9 + tone(0.45) * 0.10, sat(d * 4.2) * 0.75);
            c = mix(c, hill, smoothstep(-0.003, 0.003, d));
        }
    }
    // Spruces along the shore, a far row and a near one.
    for (int i = 0; i < 2; i++) {
        float k = float(i);
        float w = 0.040 + 0.034 * k;
        float at = q.x / w + 31.0 * k;
        float id = floor(at);
        float r = hash(float2(id, 7.0 + k));
        float mid_ = 0.5 + 0.24 * (hash(float2(id, 2.0)) - 0.5);
        float tall = (0.055 + 0.060 * r * r) * (1.0 + 1.0 * k);
        float seat = smoothstep(0.15, 0.62, noise(float2(q.x * 0.9 + 9.0 * k, 5.0)) + 0.22 - 0.24 * k);
        tall *= seat;
        float h = (0.765 + 0.012 * k - q.y) / max(tall, 0.001);
        float tier = fract(h * (7.0 + 3.0 * k));
        float reach = (1.0 - h) * (0.26 + 0.17 * (1.0 - tier)) + 0.05 * (hash(float2(floor(h * 24.0), id)) - 0.5);
        float side = abs(fract(at) - mid_);
        float in_ = step(0.0, h) * step(h, 1.0) * smoothstep(reach + 0.03, reach, side);
        half3 tree = mix(dark.rgb * 0.75, body.rgb * 0.38, 0.5 - 0.35 * k) + tone(0.45) * glow * 0.10 * (1.0 - tier);
        tree = mix(tree, half3(0.62, 0.74, 0.80) * 0.6, step(0.72, tier) * 0.30 * step(fract(at), mid_));
        c = mix(c, tree, in_ * step(0.02, seat));
    }
    return c;
}
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float2 q = float2(uv.x * wide, uv.y);
    float flare = struck(uv.x, wide, 9.0, 1.4);
    float shore = 0.765;
    half3 c;
    if (q.y < shore) {
        c = land(q, wide, sky(q, wide, flare), flare);
    } else {
        float depth = (q.y - shore) / (1.0 - shore);
        float2 wave = float2(q.x * (5.0 + 6.0 * (1.0 - depth)), depth * 26.0 - time * 0.55);
        float ripple = noise(wave) - 0.5 + 0.5 * (noise(wave * 2.7 + 3.0) - 0.5);
        float rings = 0.0;
        for (int i = 0; i < 8; i++) {
            float2 d = float2((uv.x - hits[i].x) * wide, (depth - 0.75) * 0.55);
            float r = length(d);
            rings += hits[i].z * exp(-hits[i].y * 1.5 - sq((r - hits[i].y * 0.45) * 22.0)) * sin(r * 130.0 - hits[i].y * 30.0);
        }
        ripple += rings * 0.7;
        float2 m = float2(q.x + ripple * 0.030 * (0.4 + depth), shore - depth * 0.62 + ripple * 0.05 * depth);
        half3 back = land(m, wide, sky(m, wide, flare), flare);
        c = mix(back * 0.80, dark.rgb, 0.20 + 0.25 * depth);
        c += tone(0.45) * (sat(ripple * 2.0) * 0.10 + abs(rings) * 0.30) * (0.4 + energy + flare);
        c += half3(0.6, 0.8, 0.85) * smoothstep(0.03, 0.0, depth) * 0.12;
    }
    float fog = exp(-abs(q.y - shore) * 26.0) * (0.35 + 0.65 * noise(float2(q.x * 2.1 - time * 0.05, 2.0)));
    c += (body.rgb * 0.75 + tone(0.45) * 0.14) * fog * 0.42;
    return finish(c, p);
}
"""
