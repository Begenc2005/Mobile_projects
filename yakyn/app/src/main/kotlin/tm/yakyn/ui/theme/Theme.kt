package tm.yakyn.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import tm.yakyn.R
import tm.yakyn.data.Appearance

@OptIn(ExperimentalTextApi::class)
private fun family(font: Int, vararg weights: Int) = FontFamily(
    weights.map { Font(font, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

private val display = family(R.font.madefor_display, 600, 700, 800)
private val text = family(R.font.madefor_text, 400, 500, 600, 700)

object Type {
    val hero = TextStyle(fontFamily = display, fontWeight = FontWeight(800), fontSize = 34.sp, lineHeight = 39.sp, letterSpacing = (-0.025).em)
    val title = TextStyle(fontFamily = display, fontWeight = FontWeight(800), fontSize = 24.sp, lineHeight = 29.sp, letterSpacing = (-0.02).em)
    val heading = TextStyle(fontFamily = display, fontWeight = FontWeight(700), fontSize = 18.sp, lineHeight = 23.sp, letterSpacing = (-0.01).em)
    val name = TextStyle(fontFamily = text, fontWeight = FontWeight(600), fontSize = 16.sp, lineHeight = 21.sp)
    val body = TextStyle(fontFamily = text, fontWeight = FontWeight(400), fontSize = 16.sp, lineHeight = 22.sp)
    val small = TextStyle(fontFamily = text, fontWeight = FontWeight(400), fontSize = 14.sp, lineHeight = 19.sp)
    val label = TextStyle(fontFamily = text, fontWeight = FontWeight(600), fontSize = 14.sp, lineHeight = 18.sp)
    val tiny = TextStyle(fontFamily = text, fontWeight = FontWeight(500), fontSize = 12.sp, lineHeight = 15.sp)
}

@Composable
fun YakynTheme(
    appearance: Appearance = Appearance.System,
    accent: Int = 0,
    textScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val dark = when (appearance) {
        Appearance.System -> isSystemInDarkTheme()
        Appearance.Light -> false
        Appearance.Dark -> true
    }
    val palette = if (dark) Palette.Dusk else Palette.Morning
    val light = Light.of(accent)
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = light.core,
        onPrimary = light.on,
        background = palette.ground,
        surface = palette.surface,
        onBackground = palette.ink,
        onSurface = palette.ink,
        onSurfaceVariant = palette.soft,
        error = palette.danger,
    )
    val density = LocalDensity.current
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalPalette provides palette,
            LocalLight provides light,
            LocalContentColor provides palette.ink,
            LocalTextStyle provides Type.body.copy(color = palette.ink),
            LocalIndication provides ripple(color = palette.ink),
            LocalDensity provides Density(density.density, density.fontScale * textScale),
            content = content,
        )
    }
}
