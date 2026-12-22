package tm.perde.core.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import tm.perde.core.ui.R

val InstrumentSans = FontFamily(
    Font(R.font.instrument_sans_regular, FontWeight.Normal),
    Font(R.font.instrument_sans_semibold, FontWeight.SemiBold),
)

/** Engraved-looking face, used only for the maker's name and screen titles. */
val BodoniModa = FontFamily(Font(R.font.bodoni_moda_medium, FontWeight.Medium))

private val base = TextStyle(fontFamily = InstrumentSans)

private val PerdeTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = BodoniModa,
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
            typography = PerdeTypography,
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.text, content = content)
        }
    }
}
