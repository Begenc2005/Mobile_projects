import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

/// Poppins has no Cyrillic: Russian text falls back to Montserrat.
const kFontFallback = ['MontserratCyr'];

const kDefaultAccent = 0xFFFF8652;

/// Accent colours offered in Settings (any custom colour is allowed too).
const kAccentChoices = <int>[
  0xFFFF8652, // orange (default)
  0xFFFF5E5E, // coral red
  0xFFFF5C8A, // pink
  0xFFB45CFF, // purple
  0xFF7C6CFF, // indigo
  0xFF3E91FF, // blue
  0xFF1EC8E8, // cyan
  0xFF1FCFA0, // mint
  0xFF34C759, // green
  0xFFA6D93B, // lime
  0xFFFFC233, // gold
  0xFFE0B48A, // sand
];

/// The app-wide accent colour (changed from Settings).
class AccentColor {
  static Color value = const Color(kDefaultAccent);
}

Color get kAccent => AccentColor.value;

/// Deeper/darker variant used in gradients.
Color get kAccentDeep {
  final h = HSLColor.fromColor(kAccent);
  return h
      .withLightness((h.lightness - 0.07).clamp(0.0, 1.0))
      .withSaturation((h.saturation + 0.05).clamp(0.0, 1.0))
      .toColor();
}

/// Lighter variant used in gradients.
Color get kAccentLight {
  final h = HSLColor.fromColor(kAccent);
  return h.withLightness((h.lightness + 0.08).clamp(0.0, 1.0)).toColor();
}

/// Text/icon colour on top of the accent (dark on light accents).
Color get kOnAccent =>
    kAccent.computeLuminance() > 0.33 ? const Color(0xFF1A0E08) : Colors.white;

const kHabitColors = <int>[
  0xFF2196F3, 0xFFE53935, 0xFF6A3DE8, 0xFFE8643A, 0xFFE5B83A, 0xFFDDDD3A, //
  0xFF8BC34A, 0xFF43A047, 0xFF00C853, 0xFF1DE9B6, 0xFF00BCD4, 0xFF26A69A, //
  0xFF3D5AFE, 0xFF7C4DFF, 0xFFAB47BC, 0xFFFF6FAE, 0xFFF06292, 0xFFFF4081, //
  0xFF8D6E63, 0xFF90A4AE, 0xFFFF7043, 0xFFFFCA28, 0xFF5C6BC0, 0xFF9CCC65, //
];

/// Palette that adapts to the current brightness.
class Pal {
  final bool dark;
  const Pal(this.dark);

  /// True while the live glowing background is enabled: pages then use a
  /// transparent scaffold so the glow painted behind them shows through.
  static bool glow = false;

  /// Pages paint the gradient background behind a transparent scaffold.
  Color get scaffold => Colors.transparent;

  static Pal of(BuildContext context) =>
      Pal(Theme.of(context).brightness == Brightness.dark);

  Color get bg => dark ? const Color(0xFF000000) : const Color(0xFFF6F7FB);

  /// Bottom colour of the background gradient (accent-tinted, Gemini style).
  Color get bgGlow {
    final h = HSLColor.fromColor(kAccent);
    return dark
        ? h
            .withSaturation((h.saturation * 0.75).clamp(0.0, 0.7))
            .withLightness(0.17)
            .toColor()
        : h
            .withSaturation((h.saturation * 0.8).clamp(0.0, 0.8))
            .withLightness(0.9)
            .toColor();
  }

  Gradient get bgGradient => LinearGradient(
        begin: Alignment.topCenter,
        end: Alignment.bottomCenter,
        colors: [bg, bg, Color.lerp(bg, bgGlow, 0.55)!, bgGlow],
        stops: const [0, 0.48, 0.78, 1],
      );
  Color get sheet => dark ? const Color(0xFF080C11) : const Color(0xFFFFFFFF);

  /// Translucent "glass" surfaces – they let the live background through.
  Color get card => dark ? const Color(0x14FFFFFF) : const Color(0xD9FFFFFF);
  Color get card2 => dark ? const Color(0x1FFFFFFF) : const Color(0x14000000);
  Color get stroke => dark ? const Color(0x17FFFFFF) : const Color(0x0F000000);

  /// Modern glass surface: translucent fill, hairline border, optional tint.
  BoxDecoration glass(
          {double radius = 24, Color? tint, double tintAlpha = 0.14}) =>
      BoxDecoration(
        color: tint == null
            ? card
            : Color.alphaBlend(
                tint.withValues(alpha: dark ? tintAlpha : tintAlpha * 0.7),
                card),
        borderRadius: BorderRadius.circular(radius),
        border: Border.all(color: stroke, width: 1),
      );
  Color get raised => dark ? const Color(0xFF1E262F) : const Color(0xFFDDE3EB);
  Color get text => dark ? const Color(0xFFE9ECF2) : const Color(0xFF121722);
  Color get muted => dark ? const Color(0xFF8B94A3) : const Color(0xFF687385);
  Color get faint => dark ? const Color(0xFF3A4350) : const Color(0xFFC3CAD5);
  Color get dayCircle => dark
      ? Color.alphaBlend(
          kAccent.withValues(alpha: 0.17), const Color(0xFF0B0F14))
      : Color.alphaBlend(kAccent.withValues(alpha: 0.16), Colors.white);
  Color get divider => dark ? const Color(0xFF1A2129) : const Color(0xFFE3E7EE);

  /// Background for a habit card tinted with the habit color.
  Color tint(Color c, [double a = 0.2]) =>
      Color.alphaBlend(c.withValues(alpha: dark ? a : a * 0.7), card);
}

Color shade(Color c, double amount) {
  final hsl = HSLColor.fromColor(c);
  return hsl.withLightness((hsl.lightness + amount).clamp(0.0, 1.0)).toColor();
}

/// Text/icon color that reads well on top of [c].
Color onColor(Color c) =>
    c.computeLuminance() > 0.45 ? const Color(0xFF0B0F14) : Colors.white;

ThemeData buildTheme(Brightness b) {
  final p = Pal(b == Brightness.dark);
  final scheme = ColorScheme.fromSeed(
    seedColor: kAccent,
    brightness: b,
  ).copyWith(
    primary: kAccent,
    onPrimary: kOnAccent,
    surface: p.sheet,
    onSurface: p.text,
  );
  return ThemeData(
    useMaterial3: true,
    brightness: b,
    colorScheme: scheme,
    fontFamily: 'Poppins',
    fontFamilyFallback: kFontFallback,
    scaffoldBackgroundColor: p.bg,
    canvasColor: p.bg,
    splashFactory: InkSparkle.splashFactory,
    textSelectionTheme: TextSelectionThemeData(
      cursorColor: kAccent,
      selectionColor: kAccent.withValues(alpha: 0.35),
      selectionHandleColor: kAccent,
    ),
    bottomSheetTheme: BottomSheetThemeData(
      backgroundColor: p.sheet,
      modalBackgroundColor: p.sheet,
      surfaceTintColor: Colors.transparent,
      shape: const RoundedRectangleBorder(
          borderRadius: BorderRadius.vertical(top: Radius.circular(32))),
    ),
    dialogTheme: DialogThemeData(
      backgroundColor: p.sheet,
      surfaceTintColor: Colors.transparent,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(28)),
    ),
    snackBarTheme: SnackBarThemeData(
      behavior: SnackBarBehavior.floating,
      backgroundColor: p.raised,
      contentTextStyle: TextStyle(
          color: p.text,
          fontFamily: 'Poppins',
          fontFamilyFallback: kFontFallback,
          fontWeight: FontWeight.w500),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(18)),
    ),
    pageTransitionsTheme: const PageTransitionsTheme(builders: {
      TargetPlatform.android: ZoomPageTransitionsBuilder(),
    }),
    appBarTheme: AppBarTheme(
      backgroundColor: p.bg,
      foregroundColor: p.text,
      elevation: 0,
      surfaceTintColor: Colors.transparent,
      systemOverlayStyle:
          p.dark ? SystemUiOverlayStyle.light : SystemUiOverlayStyle.dark,
    ),
  );
}
