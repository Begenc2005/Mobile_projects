import 'dart:async';
import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';
import 'package:sensors_plus/sensors_plus.dart';

import 'theme.dart';

/// A balloon that fills with accent-coloured water according to [value].
/// The surface waves continuously, sloshes when the value changes and – when
/// [tilt] is on – stays level while the phone is tilted.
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
  late final Ticker _ticker;
  final _frame = ValueNotifier<int>(0);
  StreamSubscription<AccelerometerEvent>? _acc;
  double _t = 0;
  Duration _last = Duration.zero;
  double _level = 0; // animated fill
  double _levelVel = 0;
  double _slosh = 0; // extra wave amplitude
  double _angle = 0, _angleVel = 0, _targetAngle = 0;

  @override
  void initState() {
    super.initState();
    _level = 0;
    _slosh = 1;
    _ticker = createTicker(_tick)..start();
    _listen();
  }

  void _listen() {
    _acc?.cancel();
    _acc = null;
    _targetAngle = 0;
    if (!widget.tilt) return;
    try {
      _acc = accelerometerEventStream(samplingPeriod: SensorInterval.uiInterval)
          .listen((e) {
        // roll: positive when the right edge goes down
        _targetAngle = atan2(e.x, sqrt(e.y * e.y + e.z * e.z)).clamp(-0.9, 0.9);
      }, onError: (_) {});
    } catch (_) {}
  }

  @override
  void didUpdateWidget(covariant WaterBalloon old) {
    super.didUpdateWidget(old);
    if (old.tilt != widget.tilt) _listen();
    if ((old.value - widget.value).abs() > 0.001) _slosh = 1;
  }

  void _tick(Duration now) {
    final dt = _last == Duration.zero
        ? 1 / 60
        : ((now - _last).inMicroseconds / 1e6).clamp(0.0, 0.05);
    _last = now;
    _t += dt;
    // spring towards target level
    final target = widget.value.clamp(0.0, 1.0);
    _levelVel += ((target - _level) * 28 - _levelVel * 9) * dt;
    _level += _levelVel * dt;
    // spring towards the tilt angle (water keeps level => counter-rotate)
    _angleVel += ((_targetAngle - _angle) * 40 - _angleVel * 7) * dt;
    _angle += _angleVel * dt;
    _slosh = max(0.0, _slosh - dt * 0.55) + (_angleVel.abs() * dt * 0.6);
    _slosh = _slosh.clamp(0.0, 1.2);
    _frame.value++;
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
      height: s * 1.22,
      child: CustomPaint(
        painter: _BalloonPainter(this, kAccent, p.dark, _frame),
        child: Align(
          alignment: const Alignment(0, -0.18),
          child: ValueListenableBuilder<int>(
            valueListenable: _frame,
            builder: (_, __, ___) {
              final over = _level > 0.5;
              return Text(
                widget.label,
                style: TextStyle(
                  color: over ? Colors.white : p.text,
                  fontSize: s * 0.22,
                  fontWeight: FontWeight.w800,
                  letterSpacing: -0.5,
                  shadows: over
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

class _BalloonPainter extends CustomPainter {
  final _WaterBalloonState st;
  final Color color;
  final bool dark;
  _BalloonPainter(this.st, this.color, this.dark, Listenable repaint)
      : super(repaint: repaint);

  Path _balloon(Size size) {
    final w = size.width;
    final h = size.width * 1.08; // body height
    final cx = w / 2;
    final path = Path()
      ..moveTo(cx, h)
      ..cubicTo(cx - w * 0.18, h * 0.97, 0, h * 0.72, 0, h * 0.45)
      ..cubicTo(0, h * 0.16, w * 0.22, 0, cx, 0)
      ..cubicTo(w * 0.78, 0, w, h * 0.16, w, h * 0.45)
      ..cubicTo(w, h * 0.72, cx + w * 0.18, h * 0.97, cx, h)
      ..close();
    return path;
  }

  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width;
    final bodyH = w * 1.08;
    final body = _balloon(size);
    final level = st._level.clamp(0.0, 1.0);

    // string + knot
    final knot = Path()
      ..moveTo(w / 2 - w * 0.06, bodyH + w * 0.05)
      ..lineTo(w / 2 + w * 0.06, bodyH + w * 0.05)
      ..lineTo(w / 2, bodyH - 1)
      ..close();
    final rimColor = dark
        ? Colors.white.withValues(alpha: 0.28)
        : color.withValues(alpha: 0.35);
    canvas.drawPath(knot, Paint()..color = Color.lerp(rimColor, color, level)!);
    final str = Path()..moveTo(w / 2, bodyH + w * 0.05);
    final t = st._t;
    for (var i = 1; i <= 8; i++) {
      final y = bodyH + w * 0.05 + i * (size.height - bodyH - w * 0.06) / 8;
      str.lineTo(w / 2 + sin(i * 0.9 + t * 2) * w * 0.025, y);
    }
    canvas.drawPath(
        str,
        Paint()
          ..color = rimColor
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.4);

    // empty balloon (glass)
    canvas.drawPath(
        body,
        Paint()
          ..color = dark
              ? Colors.white.withValues(alpha: 0.07)
              : color.withValues(alpha: 0.07));

    // water
    canvas.save();
    canvas.clipPath(body);
    final surfaceY = bodyH * (1 - level);
    canvas.translate(w / 2, surfaceY);
    canvas.rotate(-st._angle);
    final amp =
        (2.2 + st._slosh * 5) * (level > 0.02 && level < 0.98 ? 1 : 0.3);
    final span = w * 1.6;
    Path wave(double phase, double a, double k) {
      final p = Path()..moveTo(-span, bodyH * 2);
      for (double x = -span; x <= span; x += 3) {
        p.lineTo(x, sin(x / w * pi * k + phase) * a);
      }
      p
        ..lineTo(span, bodyH * 2)
        ..close();
      return p;
    }

    final back = wave(t * 2.4 + 1.3, amp * 0.8, 2.2);
    final front = wave(t * 3.1, amp, 1.8);
    canvas.drawPath(
        back, Paint()..color = shade(color, 0.12).withValues(alpha: 0.55));
    canvas.drawPath(
      front,
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [shade(color, 0.06), shade(color, -0.12)],
        ).createShader(Rect.fromLTWH(-span, -amp, span * 2, bodyH * 1.2)),
    );
    // bubbles
    final bub = Paint()..color = Colors.white.withValues(alpha: 0.35);
    for (var i = 0; i < 5; i++) {
      final cycle = (t * (0.18 + i * 0.05) + i * 0.37) % 1.0;
      final by = bodyH * level * (1 - cycle) + 4;
      if (by < 4) continue;
      canvas.drawCircle(Offset((i - 2) * w * 0.13 + sin(t * 2 + i) * 3, by),
          1.2 + (i % 3) * 0.8, bub);
    }
    canvas.restore();

    // rim + highlight
    canvas.drawPath(
        body,
        Paint()
          ..color = rimColor
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.4);
    final hl = Path()
      ..addOval(Rect.fromLTWH(w * 0.2, bodyH * 0.12, w * 0.16, bodyH * 0.26));
    canvas.drawPath(
        hl,
        Paint()
          ..color = Colors.white.withValues(alpha: dark ? 0.22 : 0.5)
          ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 2));
  }

  @override
  bool shouldRepaint(covariant _BalloonPainter old) =>
      old.color != color || old.dark != dark;
}
