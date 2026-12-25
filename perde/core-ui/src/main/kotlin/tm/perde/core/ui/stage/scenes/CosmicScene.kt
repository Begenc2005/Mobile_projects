package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** A river of gas and dust, a ringed planet with weather of its own and a cratered moon. */
@Language("AGSL")
internal const val COSMIC = """
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float2 q = float2(uv.x * wide, uv.y);
    float t = time * 0.018;
    // A river of gas across the sky, with dark lanes of dust in front of it.
    float2 g = float2(q.x * 0.92 + q.y * 0.42, q.y * 0.92 - q.x * 0.16 + 0.12 * wide * 0.5);
    float2 warp = float2(fbm(g * 1.5 + t), fbm(g * 1.5 - t + 4.7));
    float gas = fbm(g * 2.1 + warp * 2.3 + float2(t * 1.6, 0.0));
    float veil = fbm(g * 3.4 - warp * 1.9 + 9.1);
    float river = exp(-sq((g.y - 0.52 + 0.30 * (warp.x - 0.5)) * 2.1));
    float lanes = smoothstep(0.40, 0.66, fbm(g * 4.2 + warp * 3.0 + 21.0));
    half3 c = dark.rgb * (0.9 + 0.7 * warp.y);
    c += body.rgb * smoothstep(0.26, 0.80, gas) * (0.55 + 1.05 * river);
    c += mid.rgb * sq(smoothstep(0.38, 0.92, gas * 0.72 + veil * 0.45)) * river * (0.60 + 0.6 * energy);
    c += high.rgb * pow(smoothstep(0.48, 0.98, veil * 0.85 + warp.x * 0.42), 2.4) * river * (0.62 + 0.8 * energy);
    c += half3(1.0, 0.42, 0.30) * pow(smoothstep(0.50, 0.90, warp.y * 0.6 + veil * 0.55), 2.2) * river * 0.42;
    c *= 1.0 - 0.72 * lanes * river;
    for (int i = 0; i < 4; i++) {
        float k = float(i);
        float grid = 1.0 / (30.0 + 34.0 * k);
        float2 s = q / grid + float2(time * (0.09 - 0.02 * k), 0.0);
        float2 cell = floor(s);
        float pick = hash(cell + k * 17.0);
        float2 d = fract(s) - 0.5 - 0.3 * (float2(hash(cell + 3.1), hash(cell + 8.7)) - 0.5);
        float blink = 0.65 + 0.35 * sin(time * (1.0 + 3.0 * pick) + pick * 90.0);
        float r = dot(d, d);
        float cross_ = exp(-abs(d.x) * 30.0 - abs(d.y) * 6.0) + exp(-abs(d.y) * 30.0 - abs(d.x) * 6.0);
        float seat = step(0.955 - 0.05 * river * (k > 0.5 ? 1.0 : 0.0), pick);
        half3 hue = mix(half3(1.0, 0.86, 0.70), mix(half3(1.0), shine.rgb, 0.7), half(hash(cell + 1.3)));
        c += hue * seat * (exp(-r * 110.0) * 1.2 + (i == 0 ? 0.34 * cross_ : 0.0)) * blink * (1.0 - 0.17 * k);
    }
    // Every note is a small sun that rises from its key.
    for (int i = 0; i < 8; i++) {
        float2 d = float2((uv.x - hits[i].x) * wide, uv.y - 1.0 + hits[i].y * 0.55);
        float f = hits[i].z * exp(-hits[i].y * 1.8);
        float r = length(d);
        c += tone(hits[i].x) * f * (0.05 / (0.03 + r * r * 9.0)) * 0.42;
        c += tone(hits[i].x) * f * 0.35 * exp(-sq((r - hits[i].y * 0.5) * 30.0));
    }
    float2 centre = float2(wide * 0.835, 0.38);
    float2 b = q - centre;
    float radius = 0.185;
    float rr = length(b) / radius;
    float3 sunAt = normalize(float3(-0.74, -0.42, 0.46));
    float2 ring = float2(b.x * 0.94 + b.y * 0.34, (b.y * 0.94 - b.x * 0.34) * 3.4) / radius;
    float rd = length(ring);
    float grooves = 0.62 + 0.22 * sin(rd * 61.0) + 0.16 * sin(rd * 143.0 + 1.0) - 0.55 * exp(-sq((rd - 1.86) * 26.0));
    float band = smoothstep(1.26, 1.36, rd) * smoothstep(2.34, 2.22, rd) * sat(grooves);
    // The planet's shadow falls across the far side of its rings.
    float along = dot(ring, float2(0.86, 0.50));
    float off = abs(dot(ring, float2(-0.50, 0.86)));
    float shaded = along > 0.0 ? smoothstep(1.02, 0.86, off) : 0.0;
    half3 dust = mix(mix(shine.rgb, high.rgb, 0.55), half3(0.9, 0.72, 0.55), 0.35 + 0.3 * sin(rd * 9.0)) * band * (0.92 - 0.84 * shaded);
    float front = step(0.0, ring.y);
    if (rr < 1.0) {
        float z = sqrt(1.0 - rr * rr);
        float3 n = float3(b / radius, z);
        float lat = n.y * 0.94 - n.x * 0.34;
        float lon = n.x * 0.94 + n.y * 0.34;
        float sun = dot(n, sunAt);
        float roll = lon / (0.35 + z) + time * 0.05;
        float swirl = fbm(float2(roll * 2.4, lat * 7.0)) - 0.5;
        float belts = 0.5 + 0.5 * sin(lat * 15.0 + 3.4 * swirl);
        float fine = 0.5 + 0.5 * sin(lat * 47.0 + 7.0 * swirl);
        float2 eye = float2(fract(roll * 0.32 + 0.12) - 0.5, (lat - 0.30) * 1.25);
        float storm = smoothstep(0.075, 0.045, length(eye * float2(1.0, 1.6)));
        half3 ground = mix(body.rgb * 2.0, mix(shine.rgb, high.rgb, 0.55), belts * 0.70 + fine * 0.14);
        ground = mix(ground, half3(0.98, 0.56, 0.36), storm * 0.8);
        float day = smoothstep(-0.10, 0.85, sun);
        float2 rs = float2(n.x * 0.94 + n.y * 0.34, 0.0);
        float stripe = exp(-sq((lat + 0.17 + 0.16 * z) * 13.0)) * 0.55;
        half3 globe = ground * (0.025 + 1.15 * day) * (1.0 - stripe * day);
        globe += shine.rgb * pow(1.0 - z, 2.6) * (0.10 + 0.95 * day);
        globe += half3(1.0) * pow(sat(sun), 26.0) * 0.10;
        c = mix(c, globe, smoothstep(1.0, 0.985, rr));
        c = mix(c, dust, band * front * 0.94);
    } else {
        c = mix(c, dust, band * 0.94);
        c += shine.rgb * exp(-(rr - 1.0) * 11.0) * 0.20 * sat(0.55 + dot(normalize(b), sunAt.xy));
    }
    // A cratered moon near by.
    float2 m = (q - float2(wide * 0.835 - 0.62, 0.20 + 0.012 * sin(time * 0.1))) / 0.042;
    float mr = length(m);
    if (mr < 1.0) {
        float3 n = float3(m, sqrt(1.0 - mr * mr));
        float rough = fbm(n.xy * 3.4 + 5.0) - fbm(n.xy * 3.4 + 5.12);
        float day = sat(dot(n, sunAt) + rough * 2.2);
        c = mix(c, half3(0.78, 0.76, 0.74) * (0.03 + day * (0.65 + 0.5 * fbm(n.xy * 2.0))), smoothstep(1.0, 0.93, mr));
    }
    return finish(c, p);
}
"""
