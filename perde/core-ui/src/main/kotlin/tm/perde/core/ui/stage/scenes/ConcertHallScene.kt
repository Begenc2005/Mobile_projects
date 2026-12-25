package tm.perde.core.ui.stage.scenes

import org.intellij.lang.annotations.Language

/** Velvet with a gold-fringed drape, sweeping spotlights, footlights and a lacquered stage. */
@Language("AGSL")
internal const val HALL = """
half3 velvet(float x, float y, float push, float lightAt, float wide) {
    float hang = 0.25 + y * y;
    float u = x + sin(y * 2.4 + time * 0.35 + x) * (0.012 + 0.022 * energy) * hang + push * 0.022 * hang;
    float a = u * 11.0 + sin(u * 2.7 + time * 0.09) * 1.5;
    float b = u * 29.0 + sin(a) * 1.4;
    float c3 = u * 51.0 + sin(b) * 1.1 + y * 0.8;
    float fold = 0.5 + 0.30 * sin(a) + 0.17 * sin(b) + 0.06 * sin(c3);
    float slope = 0.34 * cos(a) + 0.33 * cos(b) + 0.16 * cos(c3);
    float facing = 1.0 / sqrt(1.0 + slope * slope * 2.2);
    float side = 0.5 - 0.5 * slope * facing * 1.5 * clamp((lightAt - x) * 3.0, -1.0, 1.0);
    float nap = noise(float2(u * 260.0, y * 60.0));
    float deep = smoothstep(0.02, 0.62, fold);
    half3 c = mix(dark.rgb * 0.7, body.rgb, deep * (0.35 + 0.65 * side)) * (0.88 + 0.22 * nap);
    // Velvet is brightest where it turns away from the eye.
    c += mix(body.rgb, shine.rgb, 0.45) * pow(1.0 - facing, 1.4) * deep * side * 0.95;
    c += shine.rgb * pow(sat(fold), 9.0) * 0.16;
    return c;
}
half4 main(float2 p) {
    float2 uv = p / size;
    float wide = wideness();
    float x = uv.x * wide;
    float push = 0.0;
    for (int i = 0; i < 8; i++) {
        float d = (uv.x - hits[i].x) * wide;
        push += hits[i].z * exp(-hits[i].y * 1.9 - d * d * 2.6) * sin(d * 16.0 - hits[i].y * 11.0);
    }
    float flare = struck(uv.x, wide, 7.0, 1.9);
    float edge = 0.865;
    bool ground = uv.y > edge;
    float down = ground ? (uv.y - edge) / (1.0 - edge) : 0.0;
    float y = ground ? edge - (uv.y - edge) * 1.35 : uv.y;
    float lx = ground ? x + (noise(float2(x * 22.0, uv.y * 160.0)) - 0.5) * 0.02 : x;

    float lamp = 0.0;
    float haze = 0.0;
    float pool = 0.0;
    for (int i = 0; i < 3; i++) {
        float k = float(i) - 1.0;
        float aim = 0.5 + k * 0.27 + 0.05 * sin(time * 0.27 + k * 2.1);
        float from = 0.5 + k * 0.44;
        float axis = mix(from, aim, y * 1.05 + 0.05);
        float spread = (0.022 + 0.062 * y) * 5.0 / wide * 1.15;
        float d = (uv.x - axis) / spread;
        lamp += exp(-d * d * 0.8) * (0.55 + 0.45 * y);
        haze += exp(-d * d * 1.6) * (0.25 + 0.75 * noise(float2(x * 3.0 - time * 0.12, y * 4.0 + time * 0.07 + k * 9.0))) * (1.0 - 0.55 * y);
        float pd = (uv.x - mix(from, aim, 1.0)) / (spread * 1.5);
        pool += exp(-pd * pd - sq((down - 0.42) * 2.1));
    }
    float middle = exp(-sq((uv.x - 0.5) * 1.9));
    float light = 0.10 + 0.16 * middle + lamp * (0.62 + 0.45 * energy) + 0.35 * flare * y * y;
    half3 c = velvet(lx, y, push, lx + (0.5 - uv.x), wide) * light * 1.55;

    // Heavy side curtains, gathered by a rope.
    float s = min(uv.x, 1.0 - uv.x) * wide;
    float rope = 0.60;
    float gather = y < rope ? mix(0.62, 0.17, pow(sat(y / rope), 1.7)) : mix(0.17, 0.30, sat((y - rope) / 0.3));
    gather *= wide / 5.0;
    float in_ = smoothstep(0.006, -0.006, s - gather);
    float across = s / max(gather, 0.05);
    float pull = sin(across * 21.0 + sin(across * 6.0) * 1.2 + push * 0.5);
    half3 leg = mix(dark.rgb * 0.8, body.rgb * 0.92, 0.5 + 0.5 * pull) * (0.20 + 0.75 * across * across) ;
    leg += mix(body.rgb, shine.rgb, 0.5) * pow(0.5 + 0.5 * pull, 6.0) * 0.32 * across;
    float knot = smoothstep(0.024, 0.016, abs(y - rope - 0.02 * sin(across * 3.0)));
    leg = mix(leg, high.rgb * (0.42 + 0.50 * sq(0.5 + 0.5 * sin(across * 40.0 + y * 90.0))), knot);
    c *= 1.0 - 0.6 * smoothstep(0.22, 0.0, s - gather) * (1.0 - in_);
    c = mix(c, leg, in_);
    c += mix(shine.rgb, high.rgb, 0.5) * haze * (0.055 + 0.07 * energy);

    if (ground) {
        // Lacquered boards that mirror the stage.
        float persp = 1.0 / (0.35 + down);
        float bx = (uv.x - 0.5) * wide * persp * 5.0;
        float board = fract(bx);
        float id = floor(bx);
        float grain = noise(float2(bx * 9.0, down * 5.0 + id * 7.0));
        half3 wood = half3(0.36, 0.19, 0.09) * (0.55 + 0.30 * hash(float2(id, 4.0)) + 0.35 * grain);
        wood *= 0.55 + 0.45 * smoothstep(0.0, 0.05, board) * smoothstep(1.0, 0.95, board);
        half3 lit = wood * (0.22 + 0.25 * middle + 1.25 * pool * (0.7 + 0.5 * energy) + 1.4 * flare * down);
        c = lit + c * (0.62 - 0.38 * down);
        c += high.rgb * smoothstep(0.05, 0.0, down) * 0.20;
    }
    // Footlights in brass shells along the edge of the stage.
    float row = x * 2.6;
    float shell = (fract(row) - 0.5) / 2.6;
    float2 f = float2(shell, uv.y - edge - 0.012);
    float glow = exp(-dot(f, f) * 900.0) + 0.24 * exp(-length(f) * 16.0);
    c += mix(shine.rgb, high.rgb, 0.65) * glow * (0.50 + 0.55 * energy + 1.1 * flare);

    // The drape above the stage, in swags with a gold hem and a fringe that swings.
    float bay = x * 1.05 + 0.5;
    float arc = fract(bay) - 0.5;
    float hem = 0.185 - 0.40 * arc * arc + 0.004 * sin(time * 0.6 + x * 3.0) + 0.006 * push;
    float swing = (uv.y - hem) * (0.22 * sin(time * 1.1 + x * 2.0) + 0.7 * clamp(push, -1.0, 1.0));
    float thread = 0.5 + 0.5 * sin((x + swing) * 190.0);
    float fringe = smoothstep(0.062, 0.056, uv.y - hem + 0.012 * thread) * step(hem, uv.y);
    c *= 1.0 - 0.55 * smoothstep(0.17, 0.0, uv.y - hem);
    half3 gold = high.rgb * (0.16 + 0.62 * pow(thread, 3.0)) * (0.55 + 0.45 * middle + 0.35 * flare);
    c = mix(c, gold, fringe);
    float over = smoothstep(0.003, -0.003, uv.y - hem);
    float pleat = (uv.y * 1.35 + arc * arc * 2.4) * 58.0 + sin(arc * 9.0) * 0.8;
    float bend = 0.5 + 0.5 * sin(pleat);
    half3 drape = mix(dark.rgb * 0.7, body.rgb * 1.1, 0.15 + 0.75 * bend) * (0.45 + 0.60 * middle);
    drape += mix(body.rgb, shine.rgb, 0.55) * pow(bend, 5.0) * 0.34 * (0.6 + 0.4 * middle);
    drape *= 0.55 + 0.45 * smoothstep(0.5, 0.40, abs(arc));
    float braid = smoothstep(0.017, 0.013, abs(uv.y - hem + 0.012));
    drape = mix(drape, high.rgb * (0.48 + 0.40 * sin(x * 150.0) * sin(uv.y * 330.0)), braid);
    float tassel = length(float2(fract(bay + 0.5) - 0.5, (uv.y - 0.10) * 0.55));
    drape += high.rgb * smoothstep(0.034, 0.022, tassel) * (0.55 + 0.35 * bend);
    c = mix(c, drape, over);
    return finish(c, p);
}
"""
