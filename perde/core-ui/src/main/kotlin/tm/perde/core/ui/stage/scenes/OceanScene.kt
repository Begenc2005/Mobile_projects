package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** Below the surface: shafts of sunlight, a reef, jellyfish and rings from every note. */
@Language("AGSL")
internal const val OCEAN = """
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
    float wide = wideness();
    float2 q = float2(uv.x * wide, uv.y);
    float2 bend = float2(0.0);
    float ringLight = 0.0;
    for (int i = 0; i < 8; i++) {
        float2 d = float2((uv.x - hits[i].x) * wide, uv.y - 1.0);
        float r = length(d);
        float a = hits[i].y;
        float wave = exp(-sq((r - a * 0.62) * 13.0)) * hits[i].z * exp(-a * 1.25);
        bend += d / max(r, 0.02) * wave * 0.05;
        ringLight += wave;
    }
    q += bend;
    q.x += 0.006 * sin(q.y * 9.0 + time * 0.7);
    float deep = sat(q.y);
    half3 far = mix(mix(shine.rgb, body.rgb, smoothstep(0.0, 0.46, deep)), mix(body.rgb, dark.rgb, 0.72), smoothstep(0.22, 0.95, deep));
    half3 c = far;
    // The surface from below, and the sun behind it.
    float2 sun = float2(wide * 0.42, -0.34);
    float2 from = q - sun;
    float angle = atan(from.x, from.y);
    float shaft = 0.50 * noise(float2(angle * 11.0 + time * 0.10, time * 0.13))
                + 0.34 * noise(float2(angle * 23.0 - time * 0.16, 3.0 + time * 0.09))
                + 0.16 * noise(float2(angle * 61.0 + time * 0.21, 8.0));
    shaft = pow(smoothstep(0.32, 0.90, shaft), 1.6) * exp(-from.y * 1.05) * exp(-angle * angle * 0.75);
    float top = exp(-deep * 9.0);
    float net = clamp(web(float2(q.x * 7.5, q.y * 20.0 + 3.0), time * 0.55) * 0.35, 0.0, 1.4);
    c += half3(0.75, 0.95, 1.0) * top * net * 0.46;
    c += half3(1.0, 0.98, 0.85) * exp(-dot(q - float2(sun.x, 0.0), (q - float2(sun.x, 0.0)) * float2(3.0, 30.0))) * 0.42;

    // Reefs, one behind the other, each nearer one darker and more colourful.
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float lift = fbm(float2(q.x * (1.1 + 0.5 * k) + 13.0 * k, k * 3.0));
        float edges = pow(abs(uv.x - 0.5) * 2.0, 1.6);
        float bumps = noise(float2(q.x * (17.0 - 3.0 * k) + k * 5.0, 1.0)) * 0.035
                    + 0.050 * pow(noise(float2(q.x * (9.0 - k) + 31.0 * k, 4.0)), 3.0);
        float line = 0.93 + 0.035 * k - (lift - 0.28) * (0.34 - 0.05 * k) * (0.30 + 0.9 * edges) - bumps * (0.6 + edges);
        float d = q.y - line;
        if (d > -0.05) {
            float grain = fbm(float2(q.x * (15.0 + 7.0 * k), q.y * (19.0 + 8.0 * k)));
            float knobs = noise(float2(q.x * (46.0 - 8.0 * k), q.y * (46.0 - 8.0 * k)));
            half3 coral = mix(half3(0.95, 0.36, 0.30), half3(0.98, 0.70, 0.32), noise(float2(q.x * 2.3 + 9.0 * k, 2.0)));
            coral = mix(coral, mid.rgb * 0.8, smoothstep(0.55, 0.8, noise(float2(q.x * 3.1 - 5.0 * k, 7.0))));
            half3 rock = mix(body.rgb, dark.rgb, 0.45 + 0.12 * k) * (0.55 + 0.75 * grain);
            rock = mix(rock, coral * (0.10 + 0.13 * k) * (0.45 + 1.1 * knobs), smoothstep(0.46, 0.66, grain + 0.10) * (0.30 + 0.30 * k));
            float crest = smoothstep(0.05, 0.0, d);
            rock += shine.rgb * crest * (0.22 - 0.05 * k) + shine.rgb * net * net * crest * (0.20 + 0.3 * energy);
            rock = mix(rock, far, 0.55 - 0.24 * k);
            c = mix(c, rock, smoothstep(-0.004, 0.004, d));
        }
    }
    float bed = smoothstep(0.80, 1.0, deep);
    c += shine.rgb * bed * sq(net * 0.72) * (0.12 + 0.3 * energy);

    // Jellyfish that pulse and glow, brighter when the music is.
    for (int i = 0; i < 4; i++) {
        float k = float(i);
        float beat = time * (0.9 + 0.13 * k) + k * 1.9;
        float squeeze = 0.5 + 0.5 * sin(beat);
        float s = 0.050 + 0.022 * hash(float2(k, 5.0));
        float2 at = float2(fract(0.13 + 0.27 * k + time * 0.0035 * (1.0 + k)) * (wide + 0.4) - 0.2,
                           0.36 + 0.12 * sin(k * 2.7) + 0.03 * sin(time * 0.35 + k) - 0.012 * squeeze);
        float2 d = (q - at) / s;
        d.x += 0.12 * d.y * sin(time * 0.4 + k);
        half3 hue = mix(mix(half3(1.0, 0.55, 0.62), shine.rgb, 0.35), high.rgb, hash(float2(k, 9.0)) * 0.6);
        float lit = 0.55 + 0.6 * energy;
        c += hue * exp(-dot(d, d) * 0.55) * 0.13 * lit;
        if (abs(d.x) < 1.7 && d.y > -1.3 && d.y < 5.0) {
            float rim = 1.0 + 0.10 * squeeze;
            float r = length(float2(d.x / rim, d.y < 0.0 ? d.y : d.y * 2.6));
            float bell = smoothstep(1.0, 0.90, r);
            float skin = pow(sat(r), 3.0) * bell;
            float ribs = 0.6 + 0.4 * cos(d.x / max(0.25, sqrt(max(0.02, 1.0 - d.y * d.y))) * 13.0);
            c = mix(c, c * 0.7 + hue * 0.35, bell * 0.35);
            c += hue * (skin * 0.62 + bell * ribs * 0.10 + exp(-dot(d - float2(0, -0.2), d - float2(0, -0.2)) * 9.0) * 0.45) * lit;
            if (d.y > 0.15) {
                float fall = d.y - 0.15;
                for (int n = 0; n < 5; n++) {
                    float m = float(n) - 2.0;
                    float wave = 0.10 * sin(fall * 2.6 - time * 2.0 + m * 1.7 + k) * min(fall, 1.4) + m * (0.30 - 0.035 * squeeze) * (1.0 - 0.05 * fall);
                    float lace = 0.030 + (abs(m) < 1.5 ? 0.030 * (0.5 + 0.5 * sin(fall * 17.0 + m * 3.0 - time * 3.0)) : 0.0);
                    c += hue * exp(-sq((d.x - wave) / lace)) * exp(-fall * 0.72) * 0.34 * lit;
                }
            }
        }
    }
    c += mix(shine.rgb, high.rgb, 0.35) * shaft * (0.95 + 0.8 * energy);
    c += mid.rgb * ringLight * 0.34;
    return finish(c, p);
}
"""
