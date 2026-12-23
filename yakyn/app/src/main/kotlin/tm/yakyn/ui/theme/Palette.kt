package tm.yakyn.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Somebody's light. Everybody picks one in their profile; it glows around their picture while they
 * are here and colours what they write. All of them are bright enough to carry dark text.
 */
@Immutable
class Light(
    val core: Color,
    val deep: Color,
    /** Text and icons on top of the light. */
    val on: Color,
    /** The same colour, dark enough to be read on a bright background. */
    private val dark: Color,
) {
    val brush: Brush = Brush.linearGradient(listOf(core, deep))

    @Composable
    @ReadOnlyComposable
    fun text(): Color = if (Yakyn.palette.dark) core else dark

    companion object {
        val all = listOf(
            Light(Color(0xFFFFC263), Color(0xFFFF9A44), Color(0xFF2B1700), Color(0xFF9A4B00)), // lamp
            Light(Color(0xFF55DEC9), Color(0xFF22B3BE), Color(0xFF03292C), Color(0xFF0A6B76)), // sea
            Light(Color(0xFF7CC0FF), Color(0xFF4C96F7), Color(0xFF06203F), Color(0xFF1D5DBF)), // sky
            Light(Color(0xFFBBAFFF), Color(0xFF9183F8), Color(0xFF17104A), Color(0xFF5142C4)), // iris
            Light(Color(0xFFFF97B9), Color(0xFFF36A97), Color(0xFF3A0519), Color(0xFFB02056)), // berry
            Light(Color(0xFFAEE676), Color(0xFF61C36B), Color(0xFF0C2A08), Color(0xFF28702F)), // grass
        )

        fun of(accent: Int): Light = all[accent.mod(all.size)]
    }
}

/** Dusk and morning: the air between the lights is always a little blue. */
@Immutable
class Palette(
    val dark: Boolean,
    val sky: Color,
    val ground: Color,
    /** Opaque panels. */
    val surface: Color,
    /** Something set into a panel, like a text field. */
    val well: Color,
    val ink: Color,
    val soft: Color,
    val faint: Color,
    val line: Color,
    val glass: Color,
    /** What glass looks like on phones that cannot blur. */
    val glassFallback: Color,
    val shadow: Color,
    val danger: Color,
    val leaf: Color,
) {
    companion object {
        val Dusk = Palette(
            dark = true,
            sky = Color(0xFF0E2233),
            ground = Color(0xFF0A1824),
            surface = Color(0xFF173044),
            well = Color(0x14B9DCF5),
            ink = Color(0xFFF1F6FA),
            soft = Color(0xFFA9BDCC),
            faint = Color(0xFF718A9C),
            line = Color(0x1FBFE0F7),
            glass = Color(0x8C17334A),
            glassFallback = Color(0xF2173044),
            shadow = Color(0xFF020A12),
            danger = Color(0xFFFF6B6B),
            leaf = Color(0xFF3ED598),
        )
        val Morning = Palette(
            dark = false,
            sky = Color(0xFFDDEAF3),
            ground = Color(0xFFEFF4F8),
            surface = Color(0xFFFFFFFF),
            well = Color(0x12143C5A),
            ink = Color(0xFF0F2231),
            soft = Color(0xFF4A6173),
            faint = Color(0xFF7D92A2),
            line = Color(0x1A143C5A),
            glass = Color(0xA6FFFFFF),
            glassFallback = Color(0xF5FAFCFE),
            shadow = Color(0xFF2A4A63),
            danger = Color(0xFFD9363E),
            leaf = Color(0xFF12A36B),
        )
    }
}

val LocalPalette = staticCompositionLocalOf { Palette.Dusk }

/** The light of the person using this phone. */
val LocalLight = staticCompositionLocalOf { Light.of(0) }

object Yakyn {
    val palette: Palette
        @Composable @ReadOnlyComposable
        get() = LocalPalette.current
    val light: Light
        @Composable @ReadOnlyComposable
        get() = LocalLight.current
}
