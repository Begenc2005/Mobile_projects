package tm.perde.core.ui.theme

import androidx.annotation.StringRes
import tm.perde.core.ui.R

@get:StringRes
val ThemeId.label: Int
    get() = when (this) {
        ThemeId.ConcertHall -> R.string.theme_concert_hall
        ThemeId.Aurora -> R.string.theme_aurora
        ThemeId.Cosmic -> R.string.theme_cosmic
        ThemeId.Ocean -> R.string.theme_ocean
        ThemeId.Sakura -> R.string.theme_sakura
        ThemeId.RainyWindow -> R.string.theme_rainy_window
        ThemeId.Karakum -> R.string.theme_karakum
        ThemeId.EnchantedForest -> R.string.theme_enchanted_forest
        ThemeId.Ember -> R.string.theme_ember
        ThemeId.NeonNight -> R.string.theme_neon_night
        ThemeId.ClassicWood -> R.string.theme_classic_wood
        ThemeId.MinimalWhite -> R.string.theme_minimal_white
    }
