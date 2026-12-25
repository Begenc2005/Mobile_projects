package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** Light falls through old trees onto ferns, and mushrooms glow when their note is played. */
@Language("AGSL")
internal const val FOREST = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float2 q = float2(uv.x * wide, uv.y);
    float flare = struck(uv.x, wide, 8.0, 1.5);
    // Light falls through the leaves from the upper left.
    float2 sun = float2(wide * 0.40, -0.22);
    float2 from = q - sun;
    float open_ = exp(-dot(from * float2(0.55, 1.0), from * float2(0.55, 1.0)) * 1.15);
    float leaves = fbm(q * 7.0 + 0.3 * sin(time * 0.3));
    half3 c = mix(body.rgb * 0.55, mix(body.rgb, shine.rgb, 0.42), open_ * 0.95);
    c = mix(c, mix(body.rgb, shine.rgb, 0.75), open_ * smoothstep(0.42, 0.70, leaves) * 0.85);
    c = mix(c, body.rgb * 0.50 + mid.rgb * 0.06, smoothstep(0.46, 0.30, leaves) * smoothstep(0.62, 0.0, q.y) * 0.62);

    float angle = atan(from.x, from.y);
    float shaft = 0.58 * noise(float2(angle * 13.0 + 2.0, time * 0.06)) + 0.42 * noise(float2(angle * 31.0, 4.0 - time * 0.09));
    shaft = pow(smoothstep(0.38, 0.86, shaft), 1.4) * exp(-from.y * 0.85) * exp(-angle * angle * 0.75);

    // Five rows of trunks, swallowed by the mist the farther they are.
    for (int i = 0; i < 4; i++) {
        float k = float(i) * 1.34;
        float near = k / 4.02;
        float w = 0.14 + 0.115 * k;
        float sway = 0.004 * sin(time * 0.25 + k);
        float at = (q.x + sway * (1.0 - q.y)) / w + 17.0 * k;
        float id = floor(at);
        float r = hash(float2(id, 2.0 + k));
        float lean = (r - 0.5) * 0.22 * (1.0 - q.y) + 0.05 * sin(q.y * 4.0 + r * 9.0);
        float x = fract(at) - 0.5 - 0.24 * (hash(float2(id, 6.0 + k)) - 0.5) - lean;
        float foot = 0.80 + 0.050 * k;
        float girth = (0.050 + 0.052 * r) * (1.0 + 0.55 * exp(-(foot - q.y) * 13.0)) * (0.80 + 0.30 * near);
        float side = x / girth;
        if (abs(side) < 1.1 && r > 0.30 && q.y < foot + 0.02) {
            float bark = fbm(float2(x * 34.0 / (0.6 + near) + id * 3.0, q.y * (5.0 + 5.0 * near) + id));
            float trunk = smoothstep(1.0, 0.86, abs(side) + 0.16 * (bark - 0.5));
            float lit = sat(0.55 - 0.45 * side * clamp((q.x - sun.x) * 3.0, -1.0, 1.0) + 0.5 * (bark - 0.5));
            half3 wood = mix(dark.rgb * 0.8, mix(body.rgb, half3(0.42, 0.34, 0.22), 0.55), 0.20 + 0.65 * lit * bark * 1.5);
            float moss = smoothstep(0.50, 0.68, noise(float2(x * 16.0, q.y * 9.0 + id)) + 0.22 * smoothstep(0.35, 0.8, q.y) + 0.10 * side);
            wood = mix(wood, mix(body.rgb, mid.rgb, 0.45) * (0.35 + 0.75 * bark), moss * 0.75);
            wood += shine.rgb * pow(sat(abs(side)), 5.0) * open_ * 0.42;
            half3 mist = mix(body.rgb, shine.rgb, 0.36 * open_ + 0.08) * (0.75 + 0.35 * open_);
            c = mix(c, mix(mist, wood, 0.16 + 0.80 * near), trunk);
        }
        // Crowns and undergrowth of the row.
        if (q.y < 0.44 || q.y > foot - 0.18) {
        float tuft = fbm(float2(q.x * (5.5 - 0.6 * k) + 9.0 * k, q.y * 6.0 + k + 0.05 * sin(time * 0.5 + q.x * 2.0)));
        float top = smoothstep(0.24 + 0.02 * k, 0.02, q.y - 0.22 * (tuft - 0.42) * 2.0);
        float bush = smoothstep(0.0, 0.03, q.y - (foot - 0.12 * tuft - 0.05 * noise(float2(q.x * (26.0 - 3.0 * k), k))));
        half3 leaf = mix(dark.rgb, body.rgb, 0.25 + 0.80 * tuft) + mid.rgb * 0.07 * tuft;
        leaf = mix(leaf, mix(mid.rgb, shine.rgb, 0.45), open_ * smoothstep(0.42, 0.72, tuft) * (0.55 - 0.35 * near));
        leaf = mix(mix(body.rgb, shine.rgb, 0.30 * open_ + 0.06), leaf, 0.22 + 0.76 * near);
        c = mix(c, leaf, max(top * (0.32 + 0.5 * near), bush));
        }
        // Mist drifts between the rows.
        float2 f = float2(q.x * 1.3 - time * 0.03 * (1.0 + near) + k * 5.0, q.y * 3.0);
        float fog = smoothstep(0.30, 0.78, 0.68 * noise(f) + 0.32 * noise(f * 2.7 + 3.0)) * smoothstep(0.30, 0.80, q.y);
        c = mix(c, mix(body.rgb, shine.rgb, 0.40) * (0.75 + 0.5 * open_), fog * (0.26 - 0.16 * near));
        if (i == 1) c += mix(shine.rgb, high.rgb, 0.40) * shaft * (0.80 + 0.5 * energy);
    }
    // Ferns in front, and mushrooms that glow when their note is played.
    float floor_ = 0.955 - 0.030 * noise(float2(q.x * 3.0, 1.0));
    for (int i = 0; i < 2; i++) {
        float k = float(i);
        float w = 0.30 - 0.08 * k;
        float at = q.x / w + 7.3 * k;
        float id = floor(at);
        float r = hash(float2(id, 21.0 + k));
        float2 f = float2((fract(at) - 0.5) * w, floor_ + 0.02 * k - q.y);
        if (dot(f, f) < 0.05) for (int n = 0; n < 5; n++) {
            float a = (float(n) - 2.0) * 0.52 + 0.10 * sin(time * 0.7 + id + float(n));
            float len = (0.13 + 0.08 * r) * (1.0 - 0.10 * abs(float(n) - 2.0));
            // Each frond bends under its own weight.
            float t = sat(length(f) / len);
            float bend = a * (0.55 + 0.75 * t);
            float2 dir = float2(sin(bend), cos(bend));
            float across = f.x * dir.y - f.y * dir.x;
            float along = dot(f, dir);
            float leaflet = 0.5 + 0.5 * cos(along * 330.0 - abs(across) * 260.0);
            float width_ = 0.030 * (1.0 - t) * smoothstep(0.0, 0.18, t) * (0.35 + 0.65 * leaflet);
            float in_ = smoothstep(width_ + 0.0015, width_ - 0.0010, abs(across)) * step(0.0, along) * step(along, len) * step(0.25, r);
            half3 green = mix(body.rgb * 0.75, mid.rgb, 0.18 + 0.30 * leaflet + 0.22 * k + 0.5 * flare);
            c = mix(c, green * (0.45 + 0.65 * t) + shine.rgb * open_ * 0.10, in_);
        }
    }
    half3 soil = mix(dark.rgb * 0.7, body.rgb * 0.7, fbm(q * 14.0));
    soil += mid.rgb * 0.16 * smoothstep(0.55, 0.8, noise(q * 60.0));
    c = mix(c, soil, smoothstep(-0.004, 0.010, q.y - floor_));
    for (int i = 0; i < 2; i++) {
        float k = float(i);
        float w = 0.36 - 0.11 * k;
        float at = q.x / w + 3.1 + 11.0 * k;
        float id = floor(at);
        float r = hash(float2(id, 41.0 + k));
        if (r < 0.35) continue;
        float s = 0.030 + 0.028 * r - 0.008 * k;
        float2 m = float2((fract(at) - 0.5 - 0.4 * (r - 0.67)) * w, floor_ + 0.012 - q.y) / s;
        float lit = 0.30 + 0.30 * energy + 1.1 * struck((id + 0.5 - 3.1 - 11.0 * k + 0.4 * (r - 0.67)) * w / wide, wide, 30.0, 1.3) + 0.10 * sin(time * 0.8 + id);
        half3 hue = mix(mix(half3(0.35, 0.95, 0.85), high.rgb, step(0.68, r)), half3(1.0, 0.50, 0.42), step(0.86, r));
        float stem = smoothstep(0.16, 0.10, abs(m.x - 0.05 * sin(m.y * 2.0))) * step(0.0, m.y) * step(m.y, 1.25);
        float cap = length(float2(m.x * 0.92, (m.y - 1.12) * (m.y > 1.12 ? 1.25 : 4.5)));
        float hat = smoothstep(1.0, 0.92, cap);
        c += hue * exp(-dot(m - float2(0, 1.0), m - float2(0, 1.0)) * 0.42) * lit * 0.42;
        c = mix(c, mix(half3(0.80, 0.86, 0.76), hue, 0.4) * (0.35 + 0.65 * lit), stem * (1.0 - hat));
        float dots = smoothstep(0.17, 0.12, length(fract(float2(m.x * 1.6 + 0.2, m.y * 1.9)) - 0.5));
        c = mix(c, hue * (0.32 + 0.75 * lit) * (0.60 + 0.50 * sat(m.y - 1.0)) + dots * 0.30 * lit, hat);
    }
    c *= 1.0 - 0.30 * smoothstep(0.55, 1.0, abs(uv.x - 0.5) * 2.0);
    return finish(c, p);
}
"""
