import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';

import '../core/dates.dart';
import '../core/store.dart';
import 'theme.dart';

/// Shared clock + "completion pulse" for the live glowing background.
///
/// Every screen paints its own background, but all of them read the same
/// global clock, so the glow continues seamlessly during page transitions.
class Glow {
  static final Stopwatch _clock = Stopwatch()..start();
  static double get seconds => _clock.elapsedMicroseconds / 1e6;

  static double _pulseAt = -100;
  static Color _pulseColor = kAccent;

  /// Briefly flares the background in [color] (e.g. a habit was completed).
  static void pulse(Color color) {
    _pulseAt = seconds;
    _pulseColor = color;
  }

  static const pulseDuration = 1.8;

  static double get pulseValue {
    final e = seconds - _pulseAt;
    if (e < 0 || e > pulseDuration) return 0;
    // quick attack, smooth release
    final x = e / pulseDuration;
    return x < 0.12 ? x / 0.12 : pow(1 - (x - 0.12) / 0.88, 2).toDouble();
  }

  static Color get pulseColor => _pulseColor;

  static const palettes = <String, List<int>>{
    'sunset': [0xFFFF8652, 0xFFFF5E8A, 0xFFFFC371],
    'ocean': [0xFF2196F3, 0xFF00BCD4, 0xFF3D5AFE],
    'forest': [0xFF43A047, 0xFF1DE9B6, 0xFF8BC34A],
    'neon': [0xFF7C4DFF, 0xFFFF4081, 0xFF00E5FF],
    'royal': [0xFF6A3DE8, 0xFFAB47BC, 0xFF3D5AFE],
  };

  static List<Color> colorsFor(AppStore s, String palette) {
    if (palette == 'habits') {
      final seen = <int>{};
      final out = <Color>[];
      for (final h in s.habitsFor(D.today())) {
        if (seen.add(h.color)) out.add(Color(h.color));
        if (out.length == 4) break;
      }
      if (out.isEmpty) return colorsFor(s, 'accent');
      while (out.length < 3) {
        out.add(out[0]);
      }
      return out;
    }
    final p = palettes[palette];
    if (p == null) return [kAccent, kAccentDeep, kAccentLight];
    return p.map(Color.new).toList();
  }
}

/// Paints the app background (solid, or live glow when enabled) behind a page.
class GlowBackground extends StatelessWidget {
  final Widget child;
  const GlowBackground({super.key, required this.child});

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final st = s.settings;
    if (!st.glow) {
      return DecoratedBox(
          decoration: BoxDecoration(gradient: p.bgGradient), child: child);
    }
    return DecoratedBox(
      decoration: BoxDecoration(gradient: p.bgGradient),
      child: Stack(
        fit: StackFit.expand,
        children: [
          Positioned.fill(
            child: RepaintBoundary(
              child: LiveGlow(
                style: st.glowStyle,
                colors: Glow.colorsFor(s, st.glowPalette),
                intensity: st.glowIntensity,
                speed: st.glowSpeed,
                react: st.glowReact,
                dark: p.dark,
              ),
            ),
          ),
          child,
        ],
      ),
    );
  }
}

/// The animated glow itself (also used for previews in settings).
class LiveGlow extends StatefulWidget {
  final String style;
  final List<Color> colors;
  final double intensity;
  final double speed;
  final bool react;
  final bool dark;
  final bool preview;
  const LiveGlow({
    super.key,
    required this.style,
    required this.colors,
    required this.intensity,
    required this.speed,
    required this.dark,
    this.react = true,
    this.preview = false,
  });

  @override
  State<LiveGlow> createState() => _LiveGlowState();
}

class _LiveGlowState extends State<LiveGlow>
    with SingleTickerProviderStateMixin {
  late final Ticker _ticker;
  final _frame = ValueNotifier<int>(0);
  double _lastPaint = 0;

  @override
  void initState() {
    super.initState();
    _ticker = createTicker((_) {
      // The motion is slow – ~30 fps is visually identical and saves battery.
      final now = Glow.seconds;
      if (now - _lastPaint >= 1 / 30 || Glow.pulseValue > 0) {
        _lastPaint = now;
        _frame.value++;
      }
    });
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final reduce = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    if (reduce) {
      if (_ticker.isActive) _ticker.stop();
    } else if (!_ticker.isActive) {
      _ticker.start();
    }
  }

  @override
  void dispose() {
    _ticker.dispose();
    _frame.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return CustomPaint(
      painter: _GlowPainter(
        repaint: _frame,
        style: widget.style,
        colors: widget.colors,
        intensity: widget.intensity,
        speed: widget.speed,
        react: widget.react,
        dark: widget.dark,
      ),
      size: Size.infinite,
    );
  }
}

class _GlowPainter extends CustomPainter {
  final String style;
  final List<Color> colors;
  final double intensity;
  final double speed;
  final bool react;
  final bool dark;

  _GlowPainter({
    required Listenable repaint,
    required this.style,
    required this.colors,
    required this.intensity,
    required this.speed,
    required this.react,
    required this.dark,
  }) : super(repaint: repaint);

  Color _c(int i) => colors[i % colors.length];

  void _blob(Canvas canvas, Offset c, double r, Color color, double alpha) {
    if (r <= 0 || alpha <= 0.002) return;
    final a = alpha.clamp(0.0, 1.0);
    final paint = Paint()
      ..shader = RadialGradient(
        colors: [
          color.withValues(alpha: a),
          color.withValues(alpha: a * 0.42),
          color.withValues(alpha: a * 0.12),
          color.withValues(alpha: 0),
        ],
        stops: const [0, 0.38, 0.7, 1],
      ).createShader(Rect.fromCircle(center: c, radius: r));
    canvas.drawCircle(c, r, paint);
  }

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final t = Glow.seconds * speed;
    final w = size.width, h = size.height;
    // Light backgrounds need less alpha to look equally strong.
    final base = (dark ? 0.34 : 0.2) * (0.35 + intensity * 0.95);
    final pulse = react ? Glow.pulseValue : 0.0;
    final boost = 1 + pulse * 0.9;
    canvas.save();
    canvas.clipRect(Offset.zero & size);

    switch (style) {
      case 'orbs':
        // Bokeh-like orbs slowly rising and swaying.
        for (var i = 0; i < 7; i++) {
          final seed = i * 0.6180339 % 1;
          final cycle = (seed + t * (0.012 + i * 0.002)) % 1.0;
          final y = h * (1.15 - cycle * 1.3);
          final x = w * (0.1 + 0.8 * ((seed * 3.7) % 1)) +
              sin(t * 0.35 + i * 1.9) * w * 0.08;
          final r = w *
              (0.22 + 0.16 * ((i * 0.37) % 1)) *
              (1 + 0.08 * sin(t * 0.8 + i));
          final fade = sin(cycle * pi).clamp(0.0, 1.0);
          final tw = 0.75 + 0.25 * sin(t * 1.3 + i * 2.3);
          _blob(
              canvas, Offset(x, y), r, _c(i), base * 0.95 * fade * tw * boost);
        }
        // soft ambient wash at the top
        _blob(canvas, Offset(w * 0.5, -h * 0.08), w * 0.95, _c(0),
            base * 0.55 * boost);
        break;
      case 'pulse':
        // Calm breathing glow from the header and the bottom bar.
        final breath = 0.72 + 0.28 * sin(t * 0.9);
        final breath2 = 0.72 + 0.28 * sin(t * 0.9 + pi * 0.8);
        _blob(canvas, Offset(w * 0.5 + sin(t * 0.25) * w * 0.12, -h * 0.06),
            w * (0.95 + 0.08 * breath), _c(0), base * 1.15 * breath * boost);
        _blob(canvas, Offset(w * 0.5 + cos(t * 0.21) * w * 0.1, h * 1.06),
            w * (0.85 + 0.08 * breath2), _c(1), base * 1.0 * breath2 * boost);
        _blob(canvas, Offset(w * (0.12 + 0.05 * sin(t * 0.3)), h * 0.5),
            w * 0.45, _c(2), base * 0.35 * breath2 * boost);
        break;
      default: // aurora
        // Large blobs drifting along slow Lissajous paths.
        for (var i = 0; i < 4; i++) {
          final ph = i * 2.17;
          final cx = w * (0.5 + 0.42 * sin(t * (0.11 + i * 0.023) + ph));
          final cy = h * (0.42 + 0.4 * sin(t * (0.083 + i * 0.019) + ph * 1.3));
          final r =
              w * (0.62 + 0.14 * sin(t * 0.21 + ph)) * (i == 3 ? 0.75 : 1);
          final a =
              base * (0.78 + 0.22 * sin(t * 0.37 + ph)) * (i == 3 ? 0.6 : 1);
          _blob(canvas, Offset(cx, cy), r, _c(i), a * boost);
        }
    }

    if (pulse > 0) {
      // flare in the completed habit's colour
      _blob(canvas, Offset(w * 0.5, h * 0.42), w * (0.55 + 0.5 * (1 - pulse)),
          Glow.pulseColor, (dark ? 0.32 : 0.2) * pulse);
    }

    // gentle vignette keeps text readable at the edges
    if (dark) {
      final vg = Paint()
        ..shader = RadialGradient(
          radius: 1.05,
          colors: [Colors.transparent, Colors.black.withValues(alpha: 0.28)],
          stops: const [0.62, 1],
        ).createShader(Offset.zero & size);
      canvas.drawRect(Offset.zero & size, vg);
    }
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant _GlowPainter old) =>
      old.style != style ||
      old.intensity != intensity ||
      old.speed != speed ||
      old.dark != dark ||
      old.react != react ||
      !_sameColors(old.colors, colors);

  static bool _sameColors(List<Color> a, List<Color> b) {
    if (a.length != b.length) return false;
    for (var i = 0; i < a.length; i++) {
      if (a[i] != b[i]) return false;
    }
    return true;
  }
}
