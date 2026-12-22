package tm.perde.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

enum class ThemeId { ConcertHall, NeonNight, MinimalWhite, ClassicWood, Cosmic }

/** Everything a theme can change about the instrument and the screens around it. */
@Immutable
data class PerdeColors(
    val id: ThemeId,
    /** Light themes blend their glows normally; dark ones add them up like real light. */
    val light: Boolean,
    /** Polished case of the piano: the app background. */
    val lacquer: Color,
    /** Raised surfaces such as panels and buttons. */
    val panel: Color,
    val panelLine: Color,
    val text: Color,
    val textMuted: Color,
    /** Active controls. */
    val accent: Color,
    val onAccent: Color,
    /** The strip of felt behind the keys. */
    val felt: Color,
    val ivory: Color,
    val ivoryShade: Color,
    val ivoryLip: Color,
    val ivoryLabel: Color,
    val ebony: Color,
    val ebonyTop: Color,
    val keyBed: Color,
    /** The stage curtain: shadow between the folds, the cloth, and the light on it. */
    val curtainShadow: Color,
    val curtain: Color,
    val curtainLight: Color,
    /** Light of a played note, from the lowest over the middle to the highest key. */
    val glowLow: Color,
    val glowMid: Color,
    val glowHigh: Color,
    /** Falling notes. Blue against orange stays distinct with every common color blindness. */
    val rightHand: Color,
    val leftHand: Color,
)

private val base = PerdeColors(
    id = ThemeId.ConcertHall,
    light = false,
    lacquer = Color(0xFF120D0D),
    panel = Color(0xFF241B1A),
    panelLine = Color(0xFF4A3A36),
    text = Color(0xFFF6EEE3),
    textMuted = Color(0xFFBDAE9F),
    accent = Color(0xFFE0B565),
    onAccent = Color(0xFF241906),
    felt = Color(0xFF9C2433),
    ivory = Color(0xFFFCF8F0),
    ivoryShade = Color(0xFFE6DECF),
    ivoryLip = Color(0xFFC9BFAE),
    ivoryLabel = Color(0xFF6B6053),
    ebony = Color(0xFF0D0B0A),
    ebonyTop = Color(0xFF3A3430),
    keyBed = Color(0xFF070505),
    curtainShadow = Color(0xFF14070A),
    curtain = Color(0xFF6B1724),
    curtainLight = Color(0xFFFF8A5C),
    glowLow = Color(0xFFFF4D5E),
    glowMid = Color(0xFFFF9A3D),
    glowHigh = Color(0xFFFFE27A),
    rightHand = Color(0xFFFFB347),
    leftHand = Color(0xFF6FB7FF),
)

val ConcertHall = base

val NeonNight = base.copy(
    id = ThemeId.NeonNight,
    lacquer = Color(0xFF060B12),
    panel = Color(0xFF0F1A26),
    panelLine = Color(0xFF27405A),
    text = Color(0xFFE9F6FF),
    textMuted = Color(0xFF94AEC4),
    accent = Color(0xFF35E0D0),
    onAccent = Color(0xFF022420),
    felt = Color(0xFF35E0D0),
    ivory = Color(0xFFF2F7FB),
    ivoryShade = Color(0xFFC9D8E4),
    ivoryLip = Color(0xFF9DB2C2),
    ivoryLabel = Color(0xFF4B6072),
    ebony = Color(0xFF05090E),
    ebonyTop = Color(0xFF203242),
    keyBed = Color(0xFF02050A),
    curtainShadow = Color(0xFF03070D),
    curtain = Color(0xFF0C3A4A),
    curtainLight = Color(0xFF2BE4FF),
    glowLow = Color(0xFF2B8CFF),
    glowMid = Color(0xFF28F0D2),
    glowHigh = Color(0xFFFF4F9A),
    rightHand = Color(0xFFFF9F43),
    leftHand = Color(0xFF37B6FF),
)

val MinimalWhite = base.copy(
    id = ThemeId.MinimalWhite,
    light = true,
    lacquer = Color(0xFFF1F2F0),
    panel = Color(0xFFFFFFFF),
    panelLine = Color(0xFFC9CDC9),
    text = Color(0xFF171A1C),
    textMuted = Color(0xFF596064),
    accent = Color(0xFF17508C),
    onAccent = Color(0xFFFFFFFF),
    felt = Color(0xFFD6452B),
    ivory = Color(0xFFFFFFFF),
    ivoryShade = Color(0xFFEDEEEC),
    ivoryLip = Color(0xFFCFD2CF),
    ivoryLabel = Color(0xFF6A7074),
    ebony = Color(0xFF1B1E20),
    ebonyTop = Color(0xFF454A4E),
    keyBed = Color(0xFF8D9290),
    curtainShadow = Color(0xFFDFE2DF),
    curtain = Color(0xFFF7F8F6),
    curtainLight = Color(0xFFFFFFFF),
    glowLow = Color(0xFF17508C),
    glowMid = Color(0xFF1F8A70),
    glowHigh = Color(0xFFD6452B),
    rightHand = Color(0xFFC8501E),
    leftHand = Color(0xFF1C62A8),
)

val ClassicWood = base.copy(
    id = ThemeId.ClassicWood,
    lacquer = Color(0xFF24150C),
    panel = Color(0xFF382214),
    panelLine = Color(0xFF6A462B),
    text = Color(0xFFFBF0DF),
    textMuted = Color(0xFFD0B798),
    accent = Color(0xFFF0C27A),
    onAccent = Color(0xFF2C1A07),
    felt = Color(0xFF2F6B46),
    ivory = Color(0xFFFBF3DF),
    ivoryShade = Color(0xFFE5D7B8),
    ivoryLip = Color(0xFFC6B48F),
    curtainShadow = Color(0xFF2A160B),
    curtain = Color(0xFF7A4A25),
    curtainLight = Color(0xFFFFD08A),
    glowLow = Color(0xFFFF9A3D),
    glowMid = Color(0xFFFFD36B),
    glowHigh = Color(0xFFD9F0A0),
    rightHand = Color(0xFFFFC24D),
    leftHand = Color(0xFF8CC8F2),
)

val Cosmic = base.copy(
    id = ThemeId.Cosmic,
    lacquer = Color(0xFF05070F),
    panel = Color(0xFF111628),
    panelLine = Color(0xFF333D60),
    text = Color(0xFFEFF2FF),
    textMuted = Color(0xFFA4AECB),
    accent = Color(0xFFFFD27A),
    onAccent = Color(0xFF261A02),
    felt = Color(0xFF3B5BDB),
    ivory = Color(0xFFF5F6FC),
    ivoryShade = Color(0xFFD2D7E8),
    ivoryLip = Color(0xFFA9B1C9),
    ivoryLabel = Color(0xFF555E7C),
    ebony = Color(0xFF070912),
    ebonyTop = Color(0xFF2A314C),
    keyBed = Color(0xFF020308),
    curtainShadow = Color(0xFF04060E),
    curtain = Color(0xFF16264F),
    curtainLight = Color(0xFF7FE3E0),
    glowLow = Color(0xFF4D7BFF),
    glowMid = Color(0xFF7FE8E0),
    glowHigh = Color(0xFFFFE08A),
    rightHand = Color(0xFFFFC65C),
    leftHand = Color(0xFF69B4FF),
)

/** Light of a note. Most of the change happens in the middle octaves, where most is played. */
fun PerdeColors.pitchColor(note: Int): Color {
    val t = ((note - 38) / 50f).coerceIn(0f, 1f)
    return if (t < 0.5f) lerp(glowLow, glowMid, t * 2) else lerp(glowMid, glowHigh, t * 2 - 1)
}

fun colorsOf(id: ThemeId): PerdeColors = when (id) {
    ThemeId.ConcertHall -> ConcertHall
    ThemeId.NeonNight -> NeonNight
    ThemeId.MinimalWhite -> MinimalWhite
    ThemeId.ClassicWood -> ClassicWood
    ThemeId.Cosmic -> Cosmic
}
