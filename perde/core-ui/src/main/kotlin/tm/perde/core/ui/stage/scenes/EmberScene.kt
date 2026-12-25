package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** A hearth of rough stone: coals breathe, and flames leap where the notes are. */
@Language("AGSL")
internal const val EMBER = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float2 q = float2(uv.x * wide, 1.0 - uv.y);
    float lift = 0.0;
    for (int i = 0; i < 8; i++) {
        float d = (uv.x - hits[i].x) * wide;
        float a = hits[i].y;
        lift += hits[i].z * exp(-a * 1.35 - d * d * 15.0) * smoothstep(0.0, 0.07, a);
    }
    // Hot air bends what is behind it.
    q.x += (noise(float2(q.x * 9.0, q.y * 7.0 - time * 1.7)) - 0.5) * 0.012 * (1.0 - q.y);
    // A stone hearth, laid of rough blocks and lit from below.
    float course = floor(q.y * 6.5);
    float2 s = float2(q.x * 3.4 + 0.5 * mod(course, 2.0) + 0.23 * hash(float2(course, 3.0)), q.y * 6.5);
    float2 id = floor(s);
    float2 in_ = fract(s) - 0.5;
    float rough = fbm(q * 9.0 + id * 3.7);
    float rough2 = fbm(q * 9.0 + id * 3.7 + float2(0.0, 0.16));
    float2 e = abs(in_) - float2(0.485, 0.455) + 0.05 * (rough - 0.4);
    float block = smoothstep(0.03, -0.06, max(e.x, e.y));
    float bevel = smoothstep(-0.16, 0.0, max(e.x, e.y));
    float under = sat(0.45 + (rough - rough2) * 3.4 - in_.y * bevel * 1.5);
    float glow = exp(-q.y * 1.75) * (0.50 + 0.30 * energy + 0.65 * min(lift, 1.0)) * (0.86 + 0.14 * noise(float2(time * 5.0, floor(q.x * 2.0))));
    half3 stone = mix(dark.rgb, body.rgb, 0.45 + 0.45 * rough + 0.18 * hash(id));
    half3 c = stone * (0.16 + 0.10 * rough);
    c += stone * mix(low.rgb, mid.rgb, 0.62) * glow * under * 5.2 * block;
    c *= 0.30 + 0.70 * block;
    // Smoke curls up in front of it.
    float smoke = fbm(float2(q.x * 1.6, q.y * 1.5 - time * 0.12) + 1.3 * fbm(q * 1.3 + time * 0.03));
    c = mix(c, body.rgb * (0.30 + 0.65 * glow), smoothstep(0.42, 0.88, smoke) * 0.55);

    // Three sheets of flame, the nearest one the brightest.
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float scale = 2.1 + 1.0 * k;
        float2 f = float2(q.x * scale + 7.0 * k, q.y * (1.5 + 0.35 * k) - time * (0.85 + 0.22 * k));
        float2 w = float2(noise(f * 1.7 + time * 0.3), noise(f * 1.7 + 5.2 - time * 0.2)) - 0.5;
        float curl = fbm(f + 1.05 * w);
        float tongues = 0.55 + 0.9 * noise(float2(q.x * scale * 1.35 + 3.0 * k, time * 0.75 + k * 5.0));
        float tall = (0.34 - 0.075 * k + 0.16 * energy + (0.55 - 0.08 * k) * min(lift, 1.2)) * tongues;
        float heat = curl * 2.05 - 0.36 - q.y / max(tall, 0.03);
        float flame = smoothstep(0.0, 0.62, heat);
        // Threads of hotter and cooler gas run upward through the flame.
        float vein = noise(float2(q.x * scale * 6.5 + w.x * 5.0, q.y * 3.4 - time * (2.1 + 0.4 * k)));
        flame *= 0.58 + 0.56 * vein + 0.16 * smoothstep(0.9, 1.6, heat);
        half3 fire = mix(low.rgb * 0.62, mid.rgb, smoothstep(0.08, 0.55, flame));
        fire = mix(fire, high.rgb, smoothstep(0.50, 0.95, flame));
        fire = mix(fire, half3(1.0, 0.97, 0.86), smoothstep(0.55, 1.15, heat) * 0.70);
        // Light adds to light: a nearer flame never darkens a brighter one behind it.
        c = mix(c, max(c, fire), smoothstep(0.0, 0.34, flame) * (0.80 + 0.08 * k));
        c += low.rgb * smoothstep(-0.55, 0.1, heat) * 0.055;
    }
    // Glowing coals, cracked and breathing.
    float bank = 0.055 + 0.030 * noise(float2(q.x * 5.0, 2.0)) + 0.012 * noise(float2(q.x * 19.0, 6.0));
    if (q.y < bank + 0.01) {
        float2 g = float2(q.x * 13.0, q.y * 21.0);
        float2 gi = floor(g);
        float nearest = 9.0;
        float second = 9.0;
        float pick = 0.0;
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                float2 o = gi + float2(float(x), float(y));
                float2 at = o + 0.2 + 0.6 * float2(hash(o), hash(o + 7.7)) - g;
                float d = dot(at, at);
                if (d < nearest) { second = nearest; nearest = d; pick = hash(o + 2.2); } else if (d < second) { second = d; }
            }
        }
        float crack = sqrt(second) - sqrt(nearest);
        float breath = 0.55 + 0.45 * sin(time * (0.8 + pick) + pick * 40.0);
        float ash = noise(q * 90.0);
        float round_ = smoothstep(0.0, 0.55, crack);
        half3 coal = mix(half3(0.10, 0.07, 0.06), half3(0.30, 0.25, 0.23), ash * round_ * (1.0 - 0.6 * pick));
        coal = mix(coal, mix(low.rgb, mid.rgb, 0.35 * breath) * 0.95, (0.25 + 0.75 * breath) * smoothstep(0.35, 0.9, pick + 0.4 * min(lift, 1.0)) * (0.45 + 0.55 * ash));
        coal += mix(low.rgb, mid.rgb, 0.45) * exp(-crack * (9.0 - 3.0 * breath)) * (0.75 + 0.7 * min(lift, 1.0));
        coal *= 0.45 + 0.75 * round_ + 0.5 * exp(-crack * 14.0);
        c = mix(c, coal, smoothstep(bank + 0.006, bank - 0.006, q.y) * 0.94);
    }
    return finish(c, p);
}
"""
