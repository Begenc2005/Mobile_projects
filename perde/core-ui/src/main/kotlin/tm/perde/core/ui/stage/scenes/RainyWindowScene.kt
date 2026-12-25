package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** An evening behind a window: drops run down the misted glass and bend the lights of the street. */
@Language("AGSL")
internal const val RAIN = """
/** The street outside, out of focus: soft discs of light over a dark blue evening. */
half3 outside(float2 q, float wide, float soft) {
    half3 c = mix(dark.rgb, body.rgb, smoothstep(0.0, 0.85, q.y));
    c += body.rgb * 0.5 * noise(float2(q.x * 1.3, q.y * 2.0 + 4.0));
    float block = noise(float2(q.x * 2.1, 9.0));
    c = mix(c, dark.rgb * 1.3, smoothstep(0.42 - 0.3 * block - 0.10 * soft, 0.52 - 0.3 * block + 0.10 * soft, q.y) * 0.45);
    for (int i = 0; i < 4; i++) {
        float k = float(i);
        float grid = 0.17 + 0.085 * k;
        float drift = i == 3 ? time * 0.05 : (i == 2 ? -time * 0.035 : 0.0);
        float2 s = float2(q.x + drift, q.y) / grid + 3.0 * k;
        float2 cell = floor(s);
        for (int n = 0; n < 2; n++) {
            float2 o = cell + float2(float(n) * (fract(s.x) > 0.5 ? 1.0 : -1.0), 0.0);
            float pick = hash(o + k * 13.0);
            float2 at = 0.5 + (float2(hash(o + 1.7), hash(o + 5.3)) - 0.5) * float2(0.70, 0.22);
            float2 d = s - o - at;
            float place = (o.y + at.y - 3.0 * k) * grid;
            float seat = smoothstep(0.10, 0.55, place) * smoothstep(1.02, 0.80, place);
            float r = length(d) / (0.24 + 0.14 * hash(o + 9.0));
            float disc = smoothstep(1.0, 0.86 - 0.55 * soft, r) * (0.62 + 0.38 * smoothstep(0.5, 0.95, r));
            float blink = 0.80 + 0.20 * sin(time * (0.4 + pick) + pick * 50.0);
            half3 hue = pick > 0.86 ? half3(1.0, 0.26, 0.22) : (pick > 0.72 ? shine.rgb : mix(mid.rgb, high.rgb, hash(o + 4.0)));
            c += hue * disc * seat * step(0.36, pick) * blink * (0.62 + 0.30 * energy);
        }
    }
    for (int i = 0; i < 8; i++) {
        float2 d = float2(q.x - hits[i].x * wide, (q.y - 0.92 + min(hits[i].y, 2.0) * 0.12) * 1.0);
        float f = hits[i].z * exp(-hits[i].y * 1.5);
        c += tone(hits[i].x) * f * (smoothstep(0.150, 0.110, length(d)) * 0.42 + exp(-dot(d, d) * 14.0) * 0.36);
    }
    return c;
}
/** Drops that run down in lanes: offset for bending the light, and how clear they wipe the glass. */
float3 lane(float2 q, float t, float scale) {
    float2 grid = float2(scale, scale * 0.24);
    float2 s = q * grid;
    float col = floor(s.x);
    float slip = hash(float2(col, scale));
    s.y -= t * (0.10 + 0.05 * slip) + slip * 11.0;
    float2 id = float2(col, floor(s.y));
    float2 f = fract(s) - float2(0.5, 0.0);
    float r = hash(id + 0.3);
    if (r < 0.34) return float3(0.0);
    float tick = fract(t * 0.13 * (0.5 + r) + r * 7.0);
    // Stands still for a while, then lets go.
    float y = 0.12 + 0.70 * smoothstep(0.0, 0.82, tick) * (1.0 - smoothstep(0.90, 1.0, tick));
    float bend = sin(f.y * 9.0 + r * 30.0) * 0.12 + sin(f.y * 23.0 + r * 11.0) * 0.05;
    float x = (r - 0.67) * 0.9 + bend * (0.5 - abs(r - 0.67));
    float2 d = float2(f.x - x, (f.y - y) / 0.24);
    float size_ = 0.12 + 0.07 * r;
    float drop = smoothstep(size_, size_ * 0.45, length(d * float2(1.0, 0.82 + 0.18 * step(0.0, d.y))));
    // What it leaves behind.
    float above = step(f.y, y) * smoothstep(0.0, y + 0.01, f.y);
    float trail = smoothstep(size_ * 0.85, size_ * 0.30, abs(f.x - x)) * above;
    float2 b = float2(f.x - x, (fract(f.y * 9.0) - 0.5) / 9.0 / 0.24);
    float bead = smoothstep(size_ * 0.42, size_ * 0.18, length(b)) * above * step(0.35, hash(float2(floor(f.y * 9.0), r)));
    float2 push = d * drop + b * bead;
    return float3(push / grid * float2(1.0, 1.0), max(trail, drop));
}
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float2 q = float2(uv.x * wide, uv.y);
    float3 a = lane(q, time, 6.2);
    float3 b = lane(q * 1.0 + float2(3.7, 1.3), time * 1.15, 11.0);
    // Beads of mist that hardly move.
    float2 g = float2(q.x * 0.94 + q.y * 0.34, q.y * 0.94 - q.x * 0.34) * 27.0;
    float2 gi = floor(g);
    float seed = hash(gi);
    float life = fract(time * 0.05 * (0.5 + seed) + seed * 9.0);
    float2 gd = fract(g) - 0.5 - 0.62 * (float2(hash(gi + 2.0), hash(gi + 6.0)) - 0.5);
    float gr = 0.03 + 0.20 * seed * seed * smoothstep(0.0, 0.25, life);
    float still = smoothstep(gr, gr * 0.5, length(gd)) * smoothstep(1.0, 0.8, life) * step(0.42, seed);
    float2 push = (a.xy + b.xy) * 9.0 + gd * still / 27.0 * 7.0;
    float wiped = sat(a.z + b.z);
    float wet = sat(wiped + still);
    // Drops show the street upside down and sharp, the misted glass only a glow.
    float2 look = q - push * 0.9;
    half3 c = outside(look, wide, 1.0 - 0.8 * wet);
    float fog = (0.62 + 0.38 * noise(q * 2.3 + 5.0)) * (1.0 - wet) * (0.55 + 0.45 * smoothstep(0.0, 0.9, uv.y));
    c = mix(c, mix(body.rgb, shine.rgb, 0.22) * (0.42 + 0.25 * energy), fog * 0.30);
    float rim = length(push) * 14.0;
    // Water gathers light: bright below, where it shows the sky, and dark only at its rim.
    c = mix(c, c * 1.25 + mix(body.rgb, shine.rgb, 0.5) * 0.24, wet);
    c += shine.rgb * smoothstep(0.1, 0.9, dot(normalize(push + 0.0001), float2(0.2, 0.98))) * smoothstep(0.2, 0.7, rim) * wet * 0.22;
    c *= 1.0 - 0.26 * smoothstep(0.75, 1.15, rim) * wet;
    c += half3(0.85, 0.95, 1.0) * smoothstep(0.50, 0.95, dot(normalize(push + 0.0001), normalize(float2(-0.6, -0.8)))) * smoothstep(0.30, 0.85, rim) * wet * 0.24;
    // The window frame, with rain on the sill.
    float bay = 1.62;
    float pane = abs(fract((q.x - wide * 0.5) / bay + 0.5 + 0.5) - 0.5) * bay;
    float bar = max(smoothstep(0.026, 0.023, pane), max(smoothstep(0.045, 0.041, uv.y), smoothstep(0.948, 0.952, uv.y)));
    float round_ = pane < 0.026 ? 1.0 - sq(pane / 0.026) : 0.6;
    half3 wood = mix(dark.rgb * 0.45, body.rgb * 0.62, 0.30 + 0.5 * round_) + half3(0.9, 0.6, 0.35) * 0.05;
    wood += mix(mid.rgb, high.rgb, 0.5) * struck(uv.x, wide, 5.0, 1.6) * smoothstep(0.6, 1.0, uv.y) * 0.25;
    c = mix(c, wood * (0.85 + 0.25 * noise(float2(q.x * 80.0, q.y * 5.0))), bar);
    c *= 1.0 - 0.35 * smoothstep(0.075, 0.026, pane) * (1.0 - bar);
    return finish(c, p);
}
"""
