package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** Watercolour on rough paper: every note is a drop of paint that spreads and dries. */
@Language("AGSL")
internal const val PAPER = """
half3 wash(half3 paper, half3 ink, float amount) { return mix(paper, paper * mix(half3(1.0), ink, 0.92), sat(amount)); }
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float2 q = float2(uv.x * wide, uv.y);
    // Cold-pressed paper: small hollows that hold the pigment.
    float tooth = noise(q * 120.0) * 0.6 + noise(q * 260.0 + 3.0) * 0.4;
    float tooth2 = noise(q * 120.0 + float2(0.35, 0.35)) * 0.6 + noise(q * 260.0 + 3.6) * 0.4;
    float relief = (tooth - tooth2) * 0.10;
    half3 c = mix(body.rgb, dark.rgb, 0.06 + 0.10 * uv.y) + relief;
    float grain = 0.72 + 0.56 * tooth;

    // Sky and a pale sun, still wet.
    float sky = fbm(q * 1.4 + float2(time * 0.010, 0.0) + 0.8 * noise(q * 2.2));
    c = wash(c, half3(0.45, 0.68, 0.80), smoothstep(0.34, 0.78, sky) * (0.62 - 0.55 * uv.y) * grain);
    float2 sun = q - float2(wide * 0.72, 0.30);
    float sr = length(sun) + 0.020 * (noise(sun * 14.0) - 0.5);
    c = wash(c, mix(high.rgb, half3(0.95, 0.55, 0.40), 0.35), (exp(-sq(max(sr - 0.10, 0.0) * 9.0)) * 0.30 + smoothstep(0.115, 0.100, sr) * 0.42) * grain);

    // Mountains in layers, the edge of each wash a little darker where it dried.
    for (int i = 0; i < 4; i++) {
        float k = float(i);
        float ridge = 0.44 + 0.105 * k - 0.30 * (fbm(float2(q.x * (0.85 + 0.35 * k) + 7.0 * k, k * 2.0)) - 0.34) * (1.1 - 0.16 * k)
                    - 0.012 * noise(float2(q.x * 21.0, k));
        float d = q.y - ridge;
        half3 ink = mix(half3(0.42, 0.62, 0.72), mix(low.rgb, mid.rgb, 0.35 + 0.2 * k), 0.30 + 0.17 * k);
        float body_ = smoothstep(0.0, 0.006, d);
        float fade = exp(-d * (7.6 - 0.6 * k));
        float bloom = fbm(float2(q.x * 3.0 + 5.0 * k, q.y * 5.0));
        c = wash(c, ink, body_ * (0.10 + 0.055 * k + 0.40 * fade * (0.55 + 0.75 * bloom)) * grain);
        c = wash(c, ink * 0.8, smoothstep(0.012, 0.003, abs(d - 0.004)) * body_ * 0.42 * grain);
    }
    // A few quick strokes of pine and a flight of birds.
    for (int i = 0; i < 2; i++) {
        float k = float(i);
        float w = 0.10 + 0.05 * k;
        float at = q.x / w + 5.0 * k;
        float id = floor(at);
        float r = hash(float2(id, 3.0 + k));
        float seat = step(0.52, noise(float2(id * 0.31, 8.0 + k)));
        float h = (0.905 + 0.05 * k - q.y) / (0.08 + 0.11 * r);
        float x = fract(at) - 0.5 - 0.2 * (r - 0.5);
        float bough = (1.0 - h) * (0.30 + 0.16 * sin(h * 34.0 + 5.0 * noise(float2(q.x * 40.0, h * 6.0))));
        float tree = step(0.0, h) * step(h, 1.0) * smoothstep(bough + 0.03, bough - 0.02, abs(x)) * seat * smoothstep(0.0, 0.16, h);
        c = wash(c, mix(mid.rgb, low.rgb, 0.4) * 0.55, tree * (0.42 + 0.22 * k) * (0.55 + 0.7 * tooth));
    }
    for (int i = 0; i < 6; i++) {
        float k = float(i);
        float2 b = q - float2(fract(0.12 + time * 0.006 + 0.021 * k) * (wide + 0.4) - 0.2 + 0.05 * k, 0.17 + 0.026 * abs(k - 2.4) + 0.010 * sin(time * 0.5 + k));
        float s = 0.018 - 0.0012 * k;
        float flap = 0.30 + 0.30 * sin(time * 4.6 + k * 1.3);
        float wing = abs(b.y + flap * abs(b.x) - 1.1 * b.x * b.x / s * 0.55);
        c = wash(c, half3(0.12, 0.16, 0.20), smoothstep(0.0030, 0.0012, wing) * step(abs(b.x), s) * 0.85);
    }
    // Every note is a drop of colour that runs into the wet paper.
    for (int i = 0; i < 8; i++) {
        float a = hits[i].y;
        float2 d = q - float2(hits[i].x * wide, 0.90 - 0.10 * hash(float2(hits[i].x, 1.0)) - min(a, 1.4) * 0.17 * hits[i].z);
        if (hits[i].z < 0.001 || a > 7.0 || dot(d, d) > 0.24) continue;
        float edge = 0.62 * (fbm(d * 5.0 + hits[i].x * 40.0) - 0.45) + 0.14 * (noise(d * 23.0) - 0.5);
        float r = length(d) * (1.0 + edge);
        float reach = (0.09 + 0.24 * hits[i].z) * (1.0 - exp(-a * 2.6));
        float spot = smoothstep(reach, reach * 0.62, r);
        float rim = smoothstep(reach * 0.13, 0.0, abs(r - reach * 0.94));
        float back = smoothstep(reach * 0.75, reach * 0.2, r) * 0.35;
        c = wash(c, tone(hits[i].x), ((0.62 - back) * spot + 0.40 * rim * step(r, reach * 1.1)) * exp(-a * 0.55) * grain);
    }
    // A stave that sways with the sound.
    float line = 0.0;
    for (int i = 0; i < 5; i++) {
        float y = 0.315 + 0.036 * float(i) + (0.010 + 0.035 * energy) * sin(q.x * 2.3 - time * 0.8 + float(i) * 0.25);
        line = max(line, smoothstep(0.0030, 0.0008, abs(uv.y - y)));
    }
    c = mix(c, half3(0.22, 0.27, 0.32), line * 0.30 * grain);
    // Deckled, slightly aged edges.
    float2 e = min(uv, 1.0 - uv) * float2(wide, 1.0);
    c = mix(c, c * half3(0.95, 0.92, 0.85), smoothstep(0.09, 0.0, min(e.x, e.y) + 0.03 * (noise(q * 9.0) - 0.5)));
    return finish(c * 1.02, p);
}
"""
