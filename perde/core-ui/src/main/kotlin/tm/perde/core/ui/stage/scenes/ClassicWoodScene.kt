package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** Book-matched walnut with inlays of brass, by candlelight. */
@Language("AGSL")
internal const val WOOD = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float2 q = float2(uv.x * wide, uv.y);
    // Panels of walnut veneer, each sheet opened like a book so that its figure mirrors itself.
    float pw = 1.12;
    float at = (q.x - wide * 0.5) / pw + 0.5;
    float id = floor(at);
    float2 in_ = float2(fract(at) - 0.5, (uv.y - 0.5));
    float2 v = float2(abs(in_.x) * pw, uv.y);
    float2 s = float2(v.x * 1.5 + id * 5.3, v.y * 0.75 + id * 2.1);
    float swirl = fbm(s * 1.5);
    float swirl2 = fbm(s * 1.5 + float2(0.05, 0.0));
    float ring = s.x * 6.0 + swirl * 6.8;
    float grain = 0.5 + 0.5 * sin(ring * 4.6);
    float thin = 0.5 + 0.5 * sin(ring * 17.0 + swirl * 5.0);
    float pores = noise(float2(q.x * 190.0 + swirl * 40.0, q.y * 9.0));
    float chatoyant = noise(float2(ring * 0.9, v.y * 5.0));
    half3 wood = mix(dark.rgb * 1.2, body.rgb, 0.22 + 0.44 * grain + 0.16 * thin * (1.0 - grain) + 0.22 * chatoyant);
    wood = mix(wood, half3(0.80, 0.50, 0.24), 0.16 * smoothstep(0.55, 0.9, swirl));
    wood *= 0.80 + 0.26 * pores;

    // A frame around every panel, moulded and inlaid with a line of brass.
    float2 b = abs(in_) * float2(pw, 1.0) - float2(pw * 0.5 - 0.075, 0.5 - 0.085);
    float frame = max(b.x, b.y);
    float outside = smoothstep(-0.002, 0.002, frame);
    float fg = b.x > b.y ? noise(float2(q.x * 60.0, q.y * 3.0)) : noise(float2(q.x * 3.0, q.y * 60.0));
    half3 rail = mix(dark.rgb, body.rgb, 0.30 + 0.42 * fg);
    float2 n = b.x > b.y ? float2(sign(in_.x), 0.0) : float2(0.0, sign(in_.y));
    float slope = 0.0;
    slope += smoothstep(0.0, 0.006, frame) * smoothstep(0.022, 0.012, frame);
    slope -= smoothstep(-0.022, -0.012, frame) * smoothstep(0.0, -0.006, frame);

    // Candle light from three places, with its reflection in the polish.
    float light = 0.0;
    float gloss = 0.0;
    float edge = 0.0;
    float2 tilt = float2((swirl - swirl2) * 1.4, 0.05 * (pores - 0.5));
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float flicker = 0.86 + 0.10 * noise(float2(time * 3.6, k * 9.0)) + 0.08 * sin(time * 1.3 + k * 2.0);
        float2 l = float2(wide * (0.14 + 0.36 * k), 0.52 - 0.10 * abs(k - 1.0));
        float2 d = q - l;
        float r2 = dot(d, d);
        light += flicker * exp(-r2 * 2.3);
        float2 g = d + tilt * 0.32;
        gloss += flicker * (exp(-dot(g, g) * 34.0) * 0.8 + exp(-abs(g.x) * 26.0 - abs(g.y) * 3.2) * 0.35);
        edge += flicker * exp(-r2 * 1.7) * dot(normalize(-d + 0.001), n);
    }
    float warm = 0.0;
    for (int i = 0; i < 8; i++) {
        float2 d = float2((uv.x - hits[i].x) * wide, (uv.y - 1.0) * 0.8);
        warm += hits[i].z * exp(-hits[i].y * 1.6 - dot(d, d) * 7.0);
    }
    half3 c = mix(wood, rail, outside);
    c = c * (0.17 + 1.05 * light + 0.35 * energy) + c * shine.rgb * (light * 0.60 + warm * 1.7);
    c += shine.rgb * slope * edge * 0.34;
    c *= 1.0 - 0.48 * smoothstep(0.035, 0.0, abs(frame + 0.004)) * (1.0 - outside);
    c += shine.rgb * gloss * (0.26 + 0.14 * outside);
    float brass = smoothstep(0.0036, 0.0020, abs(frame + 0.055));
    float corner = length(max(b + 0.055 + 0.05, 0.0)) - 0.05;
    brass = smoothstep(0.0040, 0.0022, abs(corner));
    float shine2 = 0.30 + 0.95 * light * (0.6 + 0.4 * sin((q.x + q.y) * 21.0)) + 0.9 * warm + gloss;
    c = mix(c, half3(0.86, 0.63, 0.30) * shine2, brass);
    // A lyre of brass in the middle of each panel.
    float2 y = float2(abs(in_.x) * pw, in_.y + 0.03) / 0.21;
    float arm = abs(length((y - float2(0.0, 0.30)) * float2(1.0, 0.86)) - 0.52) ;
    float lyre = y.y > 0.18 ? arm : abs(length(y - float2(0.86, -0.22)) - 0.56);
    lyre = y.y > 0.18 || (y.x < 0.66 && y.y > -0.72) ? lyre : 9.0;
    float bars = min(abs(y.y + 0.60) + step(0.42, y.x) * 9.0, 9.0);
    float strings = min(abs(y.x), abs(y.x - 0.12)) + (y.y > -0.60 && y.y < 0.52 ? 0.0 : 9.0);
    float base = max(abs(y.y - 0.88) - 0.035, y.x - 0.30);
    float mark = max(smoothstep(0.042, 0.026, min(lyre, bars)), max(smoothstep(0.016, 0.008, strings) * 0.75, smoothstep(0.01, -0.01, base)));
    c = mix(c, half3(0.86, 0.63, 0.30) * shine2, mark * 0.85);
    c *= 0.55 + 0.45 * smoothstep(0.0, 0.20, uv.y);
    return finish(c, p);
}
"""
