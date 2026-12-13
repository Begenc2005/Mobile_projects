import 'dart:async';
import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';
import 'package:sensors_plus/sensors_plus.dart';

import 'theme.dart';

/// A glass sphere filled with accent-coloured water.
///
/// The water is simulated:
/// * the surface is a 1D height field driven by the wave equation (ripples,
///   reflections at the walls, damping, volume conservation),
/// * the surface orientation follows the *effective* gravity measured by the
///   accelerometer (gravity minus the phone's own acceleration) through an
///   under-damped pendulum, so tilting, shaking or jerking the phone makes the
///   water lag, overshoot and slosh like in a real glass,
/// * angular acceleration of the surface and changes of the fill level feed
///   energy into the waves.
class WaterBalloon extends StatefulWidget {
  final double value; // 0..1
  final double size;
  final bool tilt;
  final String label;
  const WaterBalloon({
    super.key,
    required this.value,
    required this.label,
    this.size = 84,
    this.tilt = false,
  });

  @override
  State<WaterBalloon> createState() => _WaterBalloonState();
}

class _WaterBalloonState extends State<WaterBalloon>
    with SingleTickerProviderStateMixin {
  static const n = 48; // surface columns
  final _h = List<double>.filled(n, 0); // surface displacement (radius units)
  final _v = List<double>.filled(n, 0); // vertical velocity
  final _rnd = Random();

  late final Ticker _ticker;
  final _frame = ValueNotifier<int>(0);
  StreamSubscription<AccelerometerEvent>? _acc;
  Duration _last = Duration.zero;
  double t = 0;

  double level = 0, _levelVel = 0; // fill fraction (animated)
  double angle = 0, _angVel = 0; // surface angle (rad, screen space)
  double _target = 0; // angle of effective gravity
  double _gx = 0, _gy = 9.8; // filtered effective gravity (screen axes)

  @override
  void initState() {
    super.initState();
    _ticker = createTicker(_tick)..start();
    _listen();
  }

  void _listen() {
    _acc?.cancel();
    _acc = null;
    _target = 0;
    if (!widget.tilt) return;
    try {
      _acc =
          accelerometerEventStream(samplingPeriod: SensorInterval.gameInterval)
              .listen((e) {
        // reading = -(effective gravity) in device axes; device y points up,
        // screen y points down.
        const k = 0.35;
        _gx += (-e.x - _gx) * k;
        _gy += (e.y - _gy) * k;
        final planar = sqrt(_gx * _gx + _gy * _gy);
        if (planar > 1.2) {
          // canvas.rotate(a) maps +y to (-sin a, cos a) = gravity direction
          _target = atan2(-_gx, _gy);
        }
        // Sudden jerks (shaking) add turbulence.
        final jerk = (sqrt(e.x * e.x + e.y * e.y + e.z * e.z) - 9.81).abs();
        if (jerk > 3.5) _kick(min(1.0, (jerk - 3.5) / 12));
      }, onError: (_) {});
    } catch (_) {}
  }

  void _kick(double s) {
    for (var i = 0; i < n; i++) {
      _v[i] += (_rnd.nextDouble() - 0.5) * 0.9 * s;
    }
  }

  @override
  void didUpdateWidget(covariant WaterBalloon old) {
    super.didUpdateWidget(old);
    if (old.tilt != widget.tilt) _listen();
    final d = widget.value - old.value;
    if (d.abs() > 0.001) {
      // poured in (or drained): a splash in the middle
      for (var i = 0; i < n; i++) {
        final x = (i / (n - 1)) * 2 - 1;
        _v[i] +=
            -exp(-x * x * 14) * 1.6 * d.sign * min(1.0, d.abs() * 4 + 0.35);
      }
    }
  }

  static double _wrap(double a) {
    while (a > pi) {
      a -= 2 * pi;
    }
    while (a < -pi) {
      a += 2 * pi;
    }
    return a;
  }

  void _tick(Duration now) {
    final frameDt = _last == Duration.zero
        ? 1 / 60
        : ((now - _last).inMicroseconds / 1e6).clamp(0.0, 0.05);
    _last = now;
    t += frameDt;
    const steps = 4;
    final dt = frameDt / steps;
    final target = widget.value.clamp(0.0, 1.0);
    for (var s = 0; s < steps; s++) {
      // fill level: critically-damped spring
      _levelVel += ((target - level) * 30 - _levelVel * 11) * dt;
      level += _levelVel * dt;

      // surface orientation: under-damped pendulum towards gravity
      const w = 2 * pi * 1.25, zeta = 2.4;
      final acc = -w * w * _wrap(angle - _target) - zeta * _angVel;
      _angVel += acc * dt;
      angle = _wrap(angle + _angVel * dt);

      // wave equation on the surface
      const c2 = 1.5; // wave speed^2 (radius units / s)
      const dx = 2 / (n - 1);
      const k = c2 / (dx * dx);
      const damp = 1.15;
      var mean = 0.0;
      for (var i = 0; i < n; i++) {
        final l = _h[i == 0 ? 1 : i - 1];
        final r = _h[i == n - 1 ? n - 2 : i + 1];
        final x = (i / (n - 1)) * 2 - 1;
        // tilting acceleration pushes water towards one wall
        final force = -acc * x * 0.018;
        _v[i] += (k * (l + r - 2 * _h[i]) + force - damp * _v[i]) * dt;
      }
      for (var i = 0; i < n; i++) {
        _h[i] = (_h[i] + _v[i] * dt).clamp(-0.45, 0.45);
        mean += _h[i];
      }
      mean /= n;
      for (var i = 0; i < n; i++) {
        _h[i] -= mean; // conserve volume
      }
    }
    // tiny ambient ripples so the water never looks frozen
    if (_rnd.nextDouble() < 0.08) {
      final i = _rnd.nextInt(n);
      _v[i] += (_rnd.nextDouble() - 0.5) * 0.12;
    }
    _frame.value++;
  }

  /// Distance of the flat surface from the centre (in radius units, along
  /// gravity) so that the water occupies [f] of the circle's area.
  static double chordFor(double f) {
    if (f <= 0) return 1;
    if (f >= 1) return -1;
    var lo = -1.0, hi = 1.0;
    for (var i = 0; i < 30; i++) {
      final m = (lo + hi) / 2;
      final area = (acos(m) - m * sqrt(1 - m * m)) / pi;
      if (area > f) {
        lo = m;
      } else {
        hi = m;
      }
    }
    return (lo + hi) / 2;
  }

  @override
  void dispose() {
    _ticker.dispose();
    _acc?.cancel();
    _frame.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final s = widget.size;
    return SizedBox(
      width: s,
      height: s,
      child: CustomPaint(
        painter: _SpherePainter(this, kAccent, p.dark, _frame),
        child: Center(
          child: ValueListenableBuilder<int>(
            valueListenable: _frame,
            builder: (_, __, ___) {
              final under = chordFor(level) + _h[n ~/ 2] < 0.05;
              return Text(
                widget.label,
                style: TextStyle(
                  color: under ? Colors.white : p.text,
                  fontSize: s * 0.24,
                  fontWeight: FontWeight.w800,
                  letterSpacing: -0.5,
                  shadows: under
                      ? [
                          Shadow(
                              color: Colors.black.withValues(alpha: 0.35),
                              blurRadius: 6)
                        ]
                      : null,
                ),
              );
            },
          ),
        ),
      ),
    );
  }
}

class _SpherePainter extends CustomPainter {
  final _WaterBalloonState st;
  final Color color;
  final bool dark;
  _SpherePainter(this.st, this.color, this.dark, Listenable repaint)
      : super(repaint: repaint);

  @override
  void paint(Canvas canvas, Size size) {
    final r = size.width / 2;
    final c = Offset(r, r);
    final circle = Rect.fromCircle(center: c, radius: r);
    final clip = Path()..addOval(circle.deflate(1));

    // glass body
    canvas.drawCircle(
      c,
      r,
      Paint()
        ..shader = RadialGradient(
          center: const Alignment(-0.3, -0.35),
          radius: 1.0,
          colors: dark
              ? [
                  Colors.white.withValues(alpha: 0.10),
                  Colors.white.withValues(alpha: 0.03)
                ]
              : [color.withValues(alpha: 0.05), color.withValues(alpha: 0.12)],
        ).createShader(circle),
    );

    final level = st.level.clamp(0.0, 1.0);
    if (level > 0.002) {
      final d = _WaterBalloonState.chordFor(level);
      const n = _WaterBalloonState.n;
      canvas.save();
      canvas.clipPath(clip);
      canvas.translate(c.dx, c.dy);
      canvas.rotate(st.angle);
      canvas.scale(r, r);

      // surface curve in the rotated frame (x across, y along gravity)
      final span = 1.45; // wider than the sphere so corners are covered
      Offset pt(int i, double extra) {
        final x = (i / (n - 1)) * 2 - 1;
        return Offset(x * span, d + st._h[i] + extra);
      }

      final water = Path()..moveTo(-span, 2);
      for (var i = 0; i < n; i++) {
        final q = pt(i, 0);
        water.lineTo(q.dx, q.dy);
      }
      water
        ..lineTo(span, 2)
        ..close();

      // back surface (seen through the glass) – slightly higher, lighter
      final back = Path()..moveTo(-span, 2);
      for (var i = 0; i < n; i++) {
        final q = pt(n - 1 - i, -0.06 - st._h[n - 1 - i] * 0.5);
        back.lineTo(-q.dx, q.dy);
      }
      back
        ..lineTo(span, 2)
        ..close();
      canvas.drawPath(
          back, Paint()..color = shade(color, 0.16).withValues(alpha: 0.55));

      final bodyRect = Rect.fromLTRB(-1.2, d - 0.1, 1.2, 1.2);
      canvas.drawPath(
        water,
        Paint()
          ..shader = LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [shade(color, 0.07), color, shade(color, -0.16)],
            stops: const [0, 0.35, 1],
          ).createShader(bodyRect),
      );

      // light band just below the surface (refraction/caustic feel)
      final band = Path();
      for (var i = 0; i < n; i++) {
        final q = pt(i, 0.035);
        i == 0 ? band.moveTo(q.dx, q.dy) : band.lineTo(q.dx, q.dy);
      }
      canvas.drawPath(
        band,
        Paint()
          ..color = Colors.white.withValues(alpha: 0.18)
          ..style = PaintingStyle.stroke
          ..strokeWidth = 0.07
          ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 0.03),
      );
      // meniscus line
      final line = Path();
      for (var i = 0; i < n; i++) {
        final q = pt(i, 0);
        i == 0 ? line.moveTo(q.dx, q.dy) : line.lineTo(q.dx, q.dy);
      }
      canvas.drawPath(
        line,
        Paint()
          ..color = Colors.white.withValues(alpha: 0.55)
          ..style = PaintingStyle.stroke
          ..strokeWidth = 0.025,
      );

      // bubbles rising against gravity
      final bub = Paint()..color = Colors.white.withValues(alpha: 0.32);
      final t = st.t;
      for (var i = 0; i < 7; i++) {
        final cyc = (t * (0.12 + i * 0.035) + i * 0.29) % 1.0;
        final y = 1.0 - cyc * (1.0 - d);
        final x = ((i * 0.37) % 1) * 1.4 - 0.7 + sin(t * 1.8 + i) * 0.04;
        if (y < d + 0.04 || x * x + y * y > 0.9) continue;
        canvas.drawCircle(Offset(x, y), 0.018 + (i % 3) * 0.012, bub);
      }
      canvas.restore();
    }

    // inner shadow + rim
    canvas.drawCircle(
      c,
      r - 1,
      Paint()
        ..shader = RadialGradient(
          colors: [
            Colors.transparent,
            Colors.black.withValues(alpha: dark ? 0.28 : 0.12)
          ],
          stops: const [0.78, 1],
        ).createShader(circle),
    );
    canvas.drawCircle(
      c,
      r - 0.8,
      Paint()
        ..color = dark
            ? Colors.white.withValues(alpha: 0.22)
            : color.withValues(alpha: 0.3)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.4,
    );
    // specular highlights (fixed to the glass, not the water)
    final hl = Path()
      ..addArc(
          Rect.fromCircle(center: c, radius: r * 0.8), pi * 1.08, pi * 0.42);
    canvas.drawPath(
      hl,
      Paint()
        ..color = Colors.white.withValues(alpha: dark ? 0.35 : 0.7)
        ..style = PaintingStyle.stroke
        ..strokeCap = StrokeCap.round
        ..strokeWidth = r * 0.09
        ..maskFilter = MaskFilter.blur(BlurStyle.normal, r * 0.03),
    );
    canvas.drawCircle(c + Offset(-r * 0.42, -r * 0.5), r * 0.06,
        Paint()..color = Colors.white.withValues(alpha: dark ? 0.5 : 0.85));
  }

  @override
  bool shouldRepaint(covariant _SpherePainter old) =>
      old.color != color || old.dark != dark;
}
