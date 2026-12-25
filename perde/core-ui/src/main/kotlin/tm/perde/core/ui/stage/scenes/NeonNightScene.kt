package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** A city at night: towers as an equalizer, signs, traffic in the air and a wet street that mirrors it all. */
@Language("AGSL")
internal const val NEON = """
half3 city(float2 q, float wide) {
    half3 c = mix(dark.rgb, body.rgb * 1.05, smoothstep(0.0, 0.75, q.y));
    float cloud = fbm(float2(q.x * 0.8 - time * 0.012, q.y * 3.0));
    half3 haze = mix(mid.rgb, high.rgb, smoothstep(0.25, 0.75, q.x / wide + 0.12 * sin(time * 0.2)));
    c += haze * smoothstep(0.35, 0.8, cloud) * smoothstep(0.0, 0.6, q.y) * 0.20;
    c += haze * exp(-abs(q.y - 0.70) * 4.4) * (0.22 + 0.30 * energy);
    // Beams of searchlights far away.
    for (int i = 0; i < 2; i++) {
        float k = float(i);
        float2 b = q - float2(wide * (0.24 + 0.50 * k), 0.72);
        float tilt = 0.45 * sin(time * 0.17 + k * 2.4);
        float d = b.x + b.y * tilt;
        c += shine.rgb * exp(-sq(d / (0.012 - b.y * 0.07))) * exp(b.y * 1.5) * step(b.y, 0.0) * 0.13;
    }
    for (int i = 0; i < 4; i++) {
        float k = float(i);
        float w = 0.085 + 0.042 * k;
        float at = q.x / w + 13.0 * k;
        float slot = floor(at);
        float in_ = fract(at);
        float seed = hash(float2(slot, 3.0 + k));
        float hit = struck((slot + 0.5 - 13.0 * k) * w / wide, wide, 22.0, 2.0);
        float tall = (0.10 + 0.40 * seed) * (0.98 - 0.10 * k) + 0.09 * (1.0 - k * 0.25)
                   + (0.07 * energy * (0.5 + 0.5 * sin(time * 3.0 + slot * 2.1)) + 0.10 * min(hit, 1.0)) * (i == 2 ? 1.0 : 0.35);
        // Setbacks, slanted roofs and spires make every tower another one.
        float kind = hash(float2(slot, 11.0 + k));
        float side = abs(in_ - 0.5) * 2.0;
        float roof = 0.72 - tall;
        if (kind < 0.30) roof += side > 0.62 ? 0.055 : 0.0;
        else if (kind < 0.50) roof += in_ * 0.045;
        else if (kind < 0.66) roof += side * side * 0.040;
        float edge = 0.94 - 0.05 * kind;
        float solid = step(roof, q.y) * step(side, edge);
        float spire = step(0.62, seed) * step(side, 0.028) * step(roof - 0.085 * seed, q.y) * step(q.y, roof + 0.02);
        half3 wall = mix(body.rgb * (0.90 - 0.16 * k), dark.rgb * 0.85, 0.22 + 0.20 * k);
        wall *= 0.62 + 0.50 * (in_ < 0.5 ? 1.0 : 0.62);
        float2 pane = float2(in_ * (5.0 + floor(seed * 5.0)), (q.y - roof) * (52.0 - 7.0 * k));
        float2 pid = floor(pane);
        float lit = step(0.60 + 0.12 * kind, hash(pid + slot * 7.0 + k * 31.0 + floor(time * 0.10 + seed * 9.0)));
        float2 e = abs(fract(pane) - 0.5);
        float window = step(e.x, 0.33) * step(e.y, 0.27);
        half3 lamp = mix(half3(1.0, 0.80, 0.52), mix(shine.rgb, high.rgb, step(0.7, hash(pid + 4.0))), step(0.62, hash(float2(slot, 9.0 + k))));
        wall += lamp * window * lit * (0.20 + 0.19 * k + 0.6 * hit + 0.22 * energy) * (0.55 + 0.45 * hash(pid));
        wall += haze * window * (1.0 - lit) * 0.035;
        // Neon that runs along some edges, and signs that hang from others.
        half3 neon = tone(hash(float2(slot, 5.0 + k)));
        float flick = 0.86 + 0.14 * step(0.08, hash(float2(floor(time * 9.0), slot)));
        float line = smoothstep(0.010, 0.0, abs(q.y - roof - 0.005)) + smoothstep(0.05, 0.0, abs(side - edge + 0.05)) * step(0.5, kind) * 0.8;
        wall += neon * line * (0.55 + 1.4 * hit + 0.3 * energy) * flick;
        if (i > 1 && seed > 0.35) {
            float2 sign_ = float2((in_ - 0.70) * w, q.y - roof - 0.12);
            float2 half_ = float2(0.018 + 0.006 * k, 0.058 + 0.022 * k);
            float2 b = abs(sign_) - half_;
            float box = max(b.x, b.y);
            // Letters of a language nobody can read: strokes on a small grid, four signs in a column.
            float2 glyph = float2(abs(sign_.x / half_.x) * 2.6, sign_.y / half_.y * 2.0 + 2.0);
            float row = floor(glyph.y);
            float2 cell = float2(floor(glyph.x), floor(fract(glyph.y) * 5.0));
            float2 in2 = float2(fract(glyph.x), fract(fract(glyph.y) * 5.0));
            float bar = step(0.42, hash(cell + float2(slot * 3.0, row * 7.0))) * step(abs(in2.y - 0.5), 0.26);
            float stem = step(0.62, hash(float2(cell.x, row) + slot * 5.0 + 0.7)) * step(abs(in2.x - 0.5), 0.20);
            float ink = max(bar, stem) * step(cell.x, 1.5) * step(0.5, cell.y) * step(box, -0.004);
            wall = mix(wall, neon * 0.10, step(box, 0.0));
            wall += neon * (ink * 1.05 + smoothstep(0.005, 0.0, abs(box)) * 0.9 + exp(-max(box, 0.0) * 42.0) * 0.20) * flick * (0.8 + 0.8 * hit);
        }
        // Mist between the rows gives the street its depth.
        wall = mix(wall, body.rgb * 0.75 + haze * 0.22, (0.50 - 0.15 * k) * smoothstep(0.25, 0.72, q.y));
        c = mix(c, wall, solid);
        c = mix(c, dark.rgb, spire);
        c += half3(1.0, 0.25, 0.25) * exp(-dot(float2((in_ - 0.5) * w, q.y - roof + 0.085 * seed), float2((in_ - 0.5) * w, q.y - roof + 0.085 * seed)) * 30000.0)
             * step(0.62, seed) * step(0.5, fract(time * 0.5 + seed * 7.0));
    }
    // Traffic in the air.
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float way = i == 1 ? -1.0 : 1.0;
        float x = fract(q.x * 0.55 * way - time * (0.035 + 0.014 * k) + 0.3 * k);
        float y = q.y - 0.20 - 0.10 * k - 0.006 * sin(q.x * 3.0 + k);
        c += (way > 0.0 ? high.rgb : shine.rgb) * exp(-sq(y * 260.0)) * smoothstep(0.90, 1.0, x) * 0.9;
        c += half3(1.0) * exp(-sq(y * 190.0) - sq((x - 0.995) * 190.0)) * 0.8;
    }
    return c;
}
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float2 q = float2(uv.x * wide, uv.y);
    float street = 0.72;
    half3 c;
    if (q.y < street) {
        c = city(q, wide);
    } else {
        float depth = (q.y - street) / (1.0 - street);
        float puddle = smoothstep(0.36, 0.60, fbm(float2(q.x * 2.6, depth * 5.0)));
        float ripple = (noise(float2(q.x * 7.0, depth * 34.0 - time * 1.1)) - 0.5) * (0.015 + 0.055 * depth)
                     + (noise(float2(q.x * 90.0, depth * 60.0)) - 0.5) * 0.050 * (1.0 - puddle);
        // Drops leave small rings.
        float2 g = float2(q.x * 11.0, depth * 6.0);
        float2 gi = floor(g);
        float age = fract(time * 0.9 + hash(gi));
        float2 gd = (fract(g) - 0.3 - 0.4 * float2(hash(gi + 3.0), hash(gi + 5.0))) * float2(1.0, 1.7);
        ripple += sin((length(gd) - age * 0.5) * 60.0) * exp(-sq((length(gd) - age * 0.5) * 14.0)) * (1.0 - age) * 0.012;
        c = city(float2(q.x + ripple, street - (q.y - street) * 1.75), wide) * mix(0.36, 0.86, puddle) * (1.0 - 0.32 * depth) + dark.rgb * 0.25;
        c += body.rgb * 0.10 * noise(float2(q.x * 140.0, depth * 90.0)) * (1.0 - puddle);
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float way = i < 2 ? 1.0 : -1.0;
            float lane = 0.16 + 0.22 * k;
            float x = fract(q.x / wide * way - time * (0.10 + 0.035 * k) + 0.37 * k);
            float trail = smoothstep(0.0, 0.32, x) * smoothstep(0.345, 0.32, x);
            float d = (depth - lane) * 19.0;
            half3 lamp = way > 0.0 ? half3(1.0, 0.24, 0.26) : mix(half3(1.0), shine.rgb, 0.4);
            c += lamp * trail * (exp(-d * d) * 0.95 + exp(-abs(d) * 0.75) * 0.16) * (0.75 + 0.5 * energy);
        }
        for (int i = 0; i < 8; i++) {
            float d = (uv.x - hits[i].x) * wide + ripple * 2.0;
            c += tone(hits[i].x) * hits[i].z * exp(-hits[i].y * 1.9 - d * d * 26.0) * depth * 0.6;
        }
    }
    return finish(c, p);
}
"""
