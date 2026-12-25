package tm.perde.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

enum class ThemeId {
    ConcertHall, Aurora, Karakum, Sakura, Ocean, EnchantedForest, RainyWindow, Cosmic, Ember, NeonNight, ClassicWood, MinimalWhite,
}

/** What flies up from a key and drifts through the scene. */
enum class SparkStyle { Glitter, Snow, Star, Bubble, Petal, Flame, Neon, Dust, Ink, Firefly, Drop, Sand }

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
    /** The scene behind the notes, from its shadows over its main color to its light. */
    val sceneDark: Color,
    val sceneBody: Color,
    val sceneLight: Color,
    /** Light of a played note, from the lowest over the middle to the highest key. */
    val glowLow: Color,
    val glowMid: Color,
    val glowHigh: Color,
    /** Falling notes. Blue against orange stays distinct with every common color blindness. */
    val rightHand: Color,
    val leftHand: Color,
    val spark: SparkStyle,
    /** A second light in the scene that no note has. */
    val sceneAccent: Color? = null,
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
    sceneDark = Color(0xFF12060A),
    sceneBody = Color(0xFF8E1B2C),
    sceneLight = Color(0xFFFFA36B),
    glowLow = Color(0xFFFF4D5E),
    glowMid = Color(0xFFFF9A3D),
    glowHigh = Color(0xFFFFE27A),
    rightHand = Color(0xFFFFB347),
    leftHand = Color(0xFF6FB7FF),
    spark = SparkStyle.Glitter,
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
    sceneDark = Color(0xFF050A14),
    sceneBody = Color(0xFF123248),
    sceneLight = Color(0xFF38E6FF),
    glowLow = Color(0xFF2B8CFF),
    glowMid = Color(0xFF28F0D2),
    glowHigh = Color(0xFFFFE66B),
    rightHand = Color(0xFFFF9F43),
    leftHand = Color(0xFF37B6FF),
    spark = SparkStyle.Neon,
    sceneAccent = Color(0xFFFF5C8A),
)

val MinimalWhite = base.copy(
    id = ThemeId.MinimalWhite,
    light = true,
    lacquer = Color(0xFFF4F3EF),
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
    sceneDark = Color(0xFFDAD9D2),
    sceneBody = Color(0xFFFAF9F5),
    sceneLight = Color(0xFFFFFFFF),
    glowLow = Color(0xFF1D5FA8),
    glowMid = Color(0xFF1F8A70),
    glowHigh = Color(0xFFD9962A),
    rightHand = Color(0xFFC8501E),
    leftHand = Color(0xFF1C62A8),
    spark = SparkStyle.Ink,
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
    sceneDark = Color(0xFF1E0F07),
    sceneBody = Color(0xFF8A5228),
    sceneLight = Color(0xFFFFC978),
    glowLow = Color(0xFFFF9A3D),
    glowMid = Color(0xFFFFD36B),
    glowHigh = Color(0xFFD9F0A0),
    rightHand = Color(0xFFFFC24D),
    leftHand = Color(0xFF8CC8F2),
    spark = SparkStyle.Dust,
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
    sceneDark = Color(0xFF04050D),
    sceneBody = Color(0xFF1B2F66),
    sceneLight = Color(0xFF8FD8F2),
    glowLow = Color(0xFF4D7BFF),
    glowMid = Color(0xFF7FE8E0),
    glowHigh = Color(0xFFFFE08A),
    rightHand = Color(0xFFFFC65C),
    leftHand = Color(0xFF69B4FF),
    spark = SparkStyle.Star,
)

val Aurora = base.copy(
    id = ThemeId.Aurora,
    lacquer = Color(0xFF07131A),
    panel = Color(0xFF10232C),
    panelLine = Color(0xFF2A4A55),
    text = Color(0xFFEAF8F4),
    textMuted = Color(0xFF9DBDBB),
    accent = Color(0xFF6CF0B4),
    onAccent = Color(0xFF032217),
    felt = Color(0xFF2FAE86),
    ivory = Color(0xFFF6FBFA),
    ivoryShade = Color(0xFFD3E2E2),
    ivoryLip = Color(0xFFA9BFC1),
    ivoryLabel = Color(0xFF4F686C),
    ebony = Color(0xFF060D11),
    ebonyTop = Color(0xFF22363E),
    keyBed = Color(0xFF02070A),
    sceneDark = Color(0xFF050D18),
    sceneBody = Color(0xFF17405A),
    sceneLight = Color(0xFFB9FFE4),
    glowLow = Color(0xFF3FA2FF),
    glowMid = Color(0xFF45F5A6),
    glowHigh = Color(0xFFC9FF7A),
    rightHand = Color(0xFFFFC04D),
    leftHand = Color(0xFF52C8FF),
    spark = SparkStyle.Snow,
)

val Ocean = base.copy(
    id = ThemeId.Ocean,
    lacquer = Color(0xFF041A24),
    panel = Color(0xFF0B2C39),
    panelLine = Color(0xFF1F5566),
    text = Color(0xFFE8FAFC),
    textMuted = Color(0xFF9CC5CD),
    accent = Color(0xFFFFC27A),
    onAccent = Color(0xFF2B1802),
    felt = Color(0xFFFF7F66),
    ivory = Color(0xFFF7FCFB),
    ivoryShade = Color(0xFFD2E4E5),
    ivoryLip = Color(0xFFA5C2C5),
    ivoryLabel = Color(0xFF4A6A70),
    ebony = Color(0xFF041116),
    ebonyTop = Color(0xFF1D3E49),
    keyBed = Color(0xFF020B0F),
    sceneDark = Color(0xFF02141F),
    sceneBody = Color(0xFF08607A),
    sceneLight = Color(0xFF62D8DC),
    glowLow = Color(0xFF4FA8FF),
    glowMid = Color(0xFF5CF2C9),
    glowHigh = Color(0xFFFFE27A),
    rightHand = Color(0xFFFFB05C),
    leftHand = Color(0xFF6FD3FF),
    spark = SparkStyle.Bubble,
)

val Sakura = base.copy(
    id = ThemeId.Sakura,
    lacquer = Color(0xFF14202B),
    panel = Color(0xFF1F303D),
    panelLine = Color(0xFF46606E),
    text = Color(0xFFFFF3F0),
    textMuted = Color(0xFFC9BDC1),
    accent = Color(0xFFFFB3BF),
    onAccent = Color(0xFF3A0E1A),
    felt = Color(0xFFD9566F),
    ivory = Color(0xFFFFFAF7),
    ivoryShade = Color(0xFFEBDDDA),
    ivoryLip = Color(0xFFCBB7B6),
    ivoryLabel = Color(0xFF7A6266),
    ebony = Color(0xFF10151B),
    ebonyTop = Color(0xFF3A434C),
    keyBed = Color(0xFF080C10),
    sceneDark = Color(0xFF16283A),
    sceneBody = Color(0xFF3B5A70),
    sceneLight = Color(0xFFF2A79A),
    glowLow = Color(0xFFFF7C9A),
    glowMid = Color(0xFFFFA9B8),
    glowHigh = Color(0xFFFFE0B0),
    rightHand = Color(0xFFFFB86B),
    leftHand = Color(0xFF7CC4FF),
    spark = SparkStyle.Petal,
)

val Ember = base.copy(
    id = ThemeId.Ember,
    lacquer = Color(0xFF120A07),
    panel = Color(0xFF241510),
    panelLine = Color(0xFF573324),
    text = Color(0xFFFFF0E2),
    textMuted = Color(0xFFCDAE99),
    accent = Color(0xFFFFA53A),
    onAccent = Color(0xFF2B1300),
    felt = Color(0xFFE2571E),
    ivory = Color(0xFFFCF4EA),
    ivoryShade = Color(0xFFE4D3C2),
    ivoryLip = Color(0xFFC2AA96),
    ivoryLabel = Color(0xFF715A4B),
    ebony = Color(0xFF0E0806),
    ebonyTop = Color(0xFF40302A),
    keyBed = Color(0xFF070302),
    sceneDark = Color(0xFF0E0605),
    sceneBody = Color(0xFF3B1A12),
    sceneLight = Color(0xFFFFB55A),
    glowLow = Color(0xFFE0301A),
    glowMid = Color(0xFFFF8A1F),
    glowHigh = Color(0xFFFFD75E),
    rightHand = Color(0xFFFFC44D),
    leftHand = Color(0xFF62C2FF),
    spark = SparkStyle.Flame,
)

val RainyWindow = base.copy(
    id = ThemeId.RainyWindow,
    lacquer = Color(0xFF0B1219),
    panel = Color(0xFF17232D),
    panelLine = Color(0xFF3A4E5C),
    text = Color(0xFFF2F6F8),
    textMuted = Color(0xFFA9BCC8),
    accent = Color(0xFFFFC072),
    onAccent = Color(0xFF2A1803),
    felt = Color(0xFFB4783C),
    ivory = Color(0xFFF7F8F8),
    ivoryShade = Color(0xFFD6DEE2),
    ivoryLip = Color(0xFFAAB8C0),
    ivoryLabel = Color(0xFF546570),
    ebony = Color(0xFF080D12),
    ebonyTop = Color(0xFF2A3843),
    keyBed = Color(0xFF03060A),
    sceneDark = Color(0xFF0A1420),
    sceneBody = Color(0xFF1E3A50),
    sceneLight = Color(0xFF8CC8E8),
    glowLow = Color(0xFF5BA8FF),
    glowMid = Color(0xFF86E0F2),
    glowHigh = Color(0xFFFFC072),
    rightHand = Color(0xFFFFB457),
    leftHand = Color(0xFF6CBBFF),
    spark = SparkStyle.Drop,
)

val Karakum = base.copy(
    id = ThemeId.Karakum,
    lacquer = Color(0xFF17100E),
    panel = Color(0xFF2B1B17),
    panelLine = Color(0xFF6B3F31),
    text = Color(0xFFFFF2E0),
    textMuted = Color(0xFFD6B79C),
    accent = Color(0xFFF2B25C),
    onAccent = Color(0xFF2B1503),
    felt = Color(0xFF8E1B1B),
    ivory = Color(0xFFFCF5E8),
    ivoryShade = Color(0xFFE8D9C0),
    ivoryLip = Color(0xFFC9B496),
    ivoryLabel = Color(0xFF74604A),
    ebony = Color(0xFF110A08),
    ebonyTop = Color(0xFF443028),
    keyBed = Color(0xFF080403),
    sceneDark = Color(0xFF0B1A2E),
    sceneBody = Color(0xFF23506A),
    sceneLight = Color(0xFFFFB070),
    glowLow = Color(0xFFFF6A3C),
    glowMid = Color(0xFFFFB348),
    glowHigh = Color(0xFFFFE6A0),
    rightHand = Color(0xFFFFBE55),
    leftHand = Color(0xFF66C1F2),
    spark = SparkStyle.Sand,
)

val EnchantedForest = base.copy(
    id = ThemeId.EnchantedForest,
    lacquer = Color(0xFF08130E),
    panel = Color(0xFF12241B),
    panelLine = Color(0xFF33573F),
    text = Color(0xFFF0F8EC),
    textMuted = Color(0xFFA8C4AC),
    accent = Color(0xFFC6E86E),
    onAccent = Color(0xFF1A2603),
    felt = Color(0xFF3E7A3C),
    ivory = Color(0xFFF9FAF1),
    ivoryShade = Color(0xFFDCE4CF),
    ivoryLip = Color(0xFFB2BFA3),
    ivoryLabel = Color(0xFF5B6B50),
    ebony = Color(0xFF070E0A),
    ebonyTop = Color(0xFF26392D),
    keyBed = Color(0xFF020604),
    sceneDark = Color(0xFF06140F),
    sceneBody = Color(0xFF1C4A38),
    sceneLight = Color(0xFFC8F5B0),
    glowLow = Color(0xFF3FCF8E),
    glowMid = Color(0xFFA6F06A),
    glowHigh = Color(0xFFFFE58A),
    rightHand = Color(0xFFFFC857),
    leftHand = Color(0xFF66C9FF),
    spark = SparkStyle.Firefly,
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
    ThemeId.Aurora -> Aurora
    ThemeId.Ocean -> Ocean
    ThemeId.Sakura -> Sakura
    ThemeId.Ember -> Ember
    ThemeId.RainyWindow -> RainyWindow
    ThemeId.Karakum -> Karakum
    ThemeId.EnchantedForest -> EnchantedForest
}
