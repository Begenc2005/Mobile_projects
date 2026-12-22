package tm.perde.core.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.util.Locale
import tm.perde.core.ui.R

private val InstrumentSans = FontFamily(
    Font(R.font.instrument_sans_regular, FontWeight.Normal),
    Font(R.font.instrument_sans_semibold, FontWeight.SemiBold),
)

/** Engraved-looking face, used only for the maker's name and screen titles. */
private val BodoniModa = FontFamily(Font(R.font.bodoni_moda_medium, FontWeight.Medium))

// The two faces above have no Cyrillic letters. These are their closest relatives that do.
private val GolosText = FontFamily(
    Font(R.font.golos_text_regular, FontWeight.Normal),
    Font(R.font.golos_text_semibold, FontWeight.SemiBold),
)
private val PlayfairDisplay = FontFamily(Font(R.font.playfair_display_medium, FontWeight.Medium))

private val cyrillic: Boolean get() = Locale.getDefault().language == "ru"

/** For everything that is read. */
val TextFace: FontFamily get() = if (cyrillic) GolosText else InstrumentSans

/** For titles and names. */
val TitleFace: FontFamily get() = if (cyrillic) PlayfairDisplay else BodoniModa

private fun typography(base: TextStyle, title: FontFamily) = Typography(
    headlineMedium = TextStyle(
        fontFamily = title,
        fontWeight = FontWeight.Medium,
        fontSize = 30.sp,
        lineHeight = 36.sp,
    ),
    titleMedium = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 24.sp),
    bodyLarge = base.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = base.copy(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp),
)

val LocalPerdeColors = staticCompositionLocalOf { ConcertHall }

@Composable
fun PerdeTheme(colors: PerdeColors = ConcertHall, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPerdeColors provides colors) {
        MaterialTheme(
            colorScheme = (if (colors.light) lightColorScheme() else darkColorScheme()).copy(
                primary = colors.accent,
                onPrimary = colors.onAccent,
                secondaryContainer = colors.accent,
                onSecondaryContainer = colors.onAccent,
                background = colors.lacquer,
                onBackground = colors.text,
                surface = colors.lacquer,
                onSurface = colors.text,
                surfaceVariant = colors.panel,
                onSurfaceVariant = colors.textMuted,
                surfaceContainer = colors.panel,
                surfaceContainerHigh = colors.panel,
                surfaceContainerHighest = colors.panelLine,
                outline = colors.panelLine,
                outlineVariant = colors.panelLine,
                inverseSurface = colors.text,
                inverseOnSurface = colors.lacquer,
                inversePrimary = colors.accent,
            ),
            typography = remember(TextFace) { typography(TextStyle(fontFamily = TextFace), TitleFace) },
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.text, content = content)
        }
    }
}
