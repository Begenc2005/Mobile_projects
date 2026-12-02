import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

const kAccent = Color(0xFFFF8652);
const kAccentDeep = Color(0xFFFF6A3D);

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

  Color get scaffold => glow ? Colors.transparent : bg;

  static Pal of(BuildContext context) =>
      Pal(Theme.of(context).brightness == Brightness.dark);

  Color get bg => dark ? const Color(0xFF05080C) : const Color(0xFFF3F5F9);
  Color get sheet => dark ? const Color(0xFF080C11) : const Color(0xFFFFFFFF);
  Color get card => dark ? const Color(0xFF0D1218) : const Color(0xFFFFFFFF);
  Color get card2 => dark ? const Color(0xFF161D25) : const Color(0xFFE9EDF3);
  Color get raised => dark ? const Color(0xFF1E262F) : const Color(0xFFDDE3EB);
  Color get text => dark ? const Color(0xFFE9ECF2) : const Color(0xFF121722);
  Color get muted => dark ? const Color(0xFF8B94A3) : const Color(0xFF687385);
  Color get faint => dark ? const Color(0xFF3A4350) : const Color(0xFFC3CAD5);
  Color get dayCircle =>
      dark ? const Color(0xFF34211A) : const Color(0xFFFFE3D6);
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
    onPrimary: const Color(0xFF1A0E08),
    surface: p.sheet,
    onSurface: p.text,
  );
  return ThemeData(
    useMaterial3: true,
    brightness: b,
    colorScheme: scheme,
    fontFamily: 'Poppins',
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
          color: p.text, fontFamily: 'Poppins', fontWeight: FontWeight.w500),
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
