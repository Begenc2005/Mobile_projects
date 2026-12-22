package tm.perde.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Everything a theme can change about the instrument and the screens around it. */
@Immutable
data class PerdeColors(
    /** Polished case of the piano: the app background. */
    val lacquer: Color,
    val lacquerSheen: Color,
    /** Raised surfaces such as buttons on the lacquer. */
    val panel: Color,
    val panelLine: Color,
    val text: Color,
    val textMuted: Color,
    /** Inlay, active controls. */
    val brass: Color,
    val onBrass: Color,
    /** The strip of felt behind the keys. */
    val felt: Color,
    val ivory: Color,
    val ivoryShade: Color,
    val ivoryLip: Color,
    val ivoryLabel: Color,
    val ebony: Color,
    val ebonyTop: Color,
    val keyBed: Color,
    /** Warmth that spreads over a key while it is held. */
    val pressed: Color,
)

val ConcertHall = PerdeColors(
    lacquer = Color(0xFF14110F),
    lacquerSheen = Color(0xFF2B2521),
    panel = Color(0xFF231E1B),
    panelLine = Color(0xFF463D36),
    text = Color(0xFFF3ECE0),
    textMuted = Color(0xFFB5A998),
    brass = Color(0xFFD3AB62),
    onBrass = Color(0xFF231A0A),
    felt = Color(0xFF8C2230),
    ivory = Color(0xFFFBF7EE),
    ivoryShade = Color(0xFFE4DCCD),
    ivoryLip = Color(0xFFC9BFAE),
    ivoryLabel = Color(0xFF6B6053),
    ebony = Color(0xFF0D0B0A),
    ebonyTop = Color(0xFF38322E),
    keyBed = Color(0xFF070505),
    pressed = Color(0xFFE0A03C),
)
