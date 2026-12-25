package tm.perde.core.ui.stage

import org.intellij.lang.annotations.Language
import tm.perde.core.ui.stage.scenes.AURORA
import tm.perde.core.ui.stage.scenes.COSMIC
import tm.perde.core.ui.stage.scenes.DESERT
import tm.perde.core.ui.stage.scenes.EMBER
import tm.perde.core.ui.stage.scenes.FOREST
import tm.perde.core.ui.stage.scenes.HALL
import tm.perde.core.ui.stage.scenes.NEON
import tm.perde.core.ui.stage.scenes.OCEAN
import tm.perde.core.ui.stage.scenes.PAPER
import tm.perde.core.ui.stage.scenes.RAIN
import tm.perde.core.ui.stage.scenes.SAKURA
import tm.perde.core.ui.stage.scenes.WOOD
import tm.perde.core.ui.theme.ThemeId

/**
 * What all the little worlds share, one per theme, painted by the graphics chip.
 *
 * Every scene knows the last eight notes (`hits`: position across the stage, seconds since the
 * strike, strength) and the loudness (`energy`), so the picture moves with the music and not just
 * behind it. They stay within about twice the work of a plain noise sky per pixel, and are worked
 * out on a coarser grid than the screen has.
 */
@Language("AGSL")
private const val COMMON = """
uniform float2 size;
uniform float time;
uniform float energy;
uniform float3 hits[8];
layout(color) uniform half4 dark;
layout(color) uniform half4 body;
layout(color) uniform half4 shine;
layout(color) uniform half4 low;
layout(color) uniform half4 mid;
layout(color) uniform half4 high;

float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1, 0)), f.x),
               mix(hash(i + float2(0, 1)), hash(i + float2(1, 1)), f.x), f.y);
}
float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = float2(p.x * 1.62 - p.y * 1.18, p.x * 1.18 + p.y * 1.62);
        a *= 0.5;
    }
    return v;
}
/** Not sq(x): that is undefined for negative numbers and black on some chips. */
float sq(float x) { return x * x; }
float sat(float x) { return clamp(x, 0.0, 1.0); }
float wideness() { return clamp(size.x / size.y, 1.2, 5.5); }
/** Light that the last notes throw on a place, narrow or wide. */
float struck(float x, float wide, float narrow, float fade) {
    float v = 0.0;
    for (int i = 0; i < 8; i++) {
        float d = (x - hits[i].x) * wide;
        v += hits[i].z * exp(-hits[i].y * fade - d * d * narrow);
    }
    return v;
}
half3 tone(float x) { return x < 0.5 ? mix(low.rgb, mid.rgb, x * 2.0) : mix(mid.rgb, high.rgb, x * 2.0 - 1.0); }
/** Rolls bright light off instead of cutting it, and hides banding. */
half4 finish(half3 c, float2 p) {
    c = c / (1.0 + 0.16 * c * c);
    return half4(c + (hash(p) - 0.5) * 0.014, 1.0);
}
"""

internal fun shaderOf(id: ThemeId): String = COMMON + when (id) {
    ThemeId.ConcertHall -> HALL
    ThemeId.Aurora -> AURORA
    ThemeId.Karakum -> DESERT
    ThemeId.Sakura -> SAKURA
    ThemeId.Ocean -> OCEAN
    ThemeId.EnchantedForest -> FOREST
    ThemeId.RainyWindow -> RAIN
    ThemeId.Cosmic -> COSMIC
    ThemeId.Ember -> EMBER
    ThemeId.NeonNight -> NEON
    ThemeId.ClassicWood -> WOOD
    ThemeId.MinimalWhite -> PAPER
}
