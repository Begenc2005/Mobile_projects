import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';

import 'theme.dart';

class _Particle {
  Offset pos;
  Offset vel;
  double rot;
  double spin;
  final Color color;
  final double size;
  final int shape; // 0 rect, 1 circle, 2 star/ribbon
  double life = 1;
  final double decay;
  _Particle(this.pos, this.vel, this.rot, this.spin, this.color, this.size,
      this.shape, this.decay);
}

/// App-wide key so any screen can trigger celebrations.
final celebrationKey = GlobalKey<CelebrationState>();

/// Global confetti layer. Any widget can call [Celebration.of(context).burst].
class Celebration extends StatefulWidget {
  final Widget child;
  const Celebration({super.key, required this.child});

  static CelebrationState? of(BuildContext context) =>
      context.findAncestorStateOfType<CelebrationState>();

  @override
  State<Celebration> createState() => CelebrationState();
}

class CelebrationState extends State<Celebration>
    with SingleTickerProviderStateMixin {
  final List<_Particle> _ps = [];
  final _rnd = Random();
  late final Ticker _ticker;
  Duration _last = Duration.zero;
  final _repaint = ValueNotifier<int>(0);
  String? _banner;
  int _bannerId = 0;

  @override
  void initState() {
    super.initState();
    _ticker = createTicker(_onTick);
  }

  @override
  void dispose() {
    _ticker.dispose();
    _repaint.dispose();
    super.dispose();
  }

  void _onTick(Duration t) {
    final dt = _last == Duration.zero
        ? 0.016
        : ((t - _last).inMicroseconds / 1e6).clamp(0.0, 0.05);
    _last = t;
    for (final p in _ps) {
      p.vel = Offset(
          p.vel.dx * (1 - 0.9 * dt), p.vel.dy * (1 - 0.6 * dt) + 900 * dt);
      p.pos += p.vel * dt;
      p.rot += p.spin * dt;
      p.life -= p.decay * dt;
    }
    final h = context.size?.height ?? 2000;
    _ps.removeWhere((p) => p.life <= 0 || p.pos.dy > h + 40);
    _repaint.value++;
    if (_ps.isEmpty) {
      _ticker.stop();
      _last = Duration.zero;
    }
  }

  /// Explode confetti from a global position.
  void burst(Offset global, List<Color> colors,
      {int count = 70, double power = 1}) {
    final box = context.findRenderObject() as RenderBox?;
    final local = box?.globalToLocal(global) ?? global;
    for (var i = 0; i < count; i++) {
      final a = -pi / 2 + (_rnd.nextDouble() - 0.5) * pi * 1.5;
      final sp = (350 + _rnd.nextDouble() * 650) * power;
      _ps.add(_Particle(
        local,
        Offset(cos(a) * sp, sin(a) * sp),
        _rnd.nextDouble() * pi,
        (_rnd.nextDouble() - 0.5) * 14,
        colors[_rnd.nextInt(colors.length)],
        5 + _rnd.nextDouble() * 7,
        _rnd.nextInt(3),
        0.35 + _rnd.nextDouble() * 0.4,
      ));
    }
    if (!_ticker.isActive) _ticker.start();
  }

  /// Big two-sided cannon + banner for a perfect day.
  void party(String banner) {
    final size = context.size ?? const Size(400, 800);
    final box = context.findRenderObject() as RenderBox?;
    Offset g(Offset o) => box?.localToGlobal(o) ?? o;
    final colors = [
      kAccent,
      const Color(0xFFFFD54F),
      const Color(0xFF4FC3F7),
      const Color(0xFFFF6FAE),
      const Color(0xFF69F0AE),
      Colors.white,
    ];
    for (var k = 0; k < 2; k++) {
      final origin = g(Offset(k == 0 ? 0 : size.width, size.height * 0.75));
      final local = box?.globalToLocal(origin) ?? origin;
      for (var i = 0; i < 90; i++) {
        final base = k == 0 ? -pi / 3 : -2 * pi / 3;
        final a = base + (_rnd.nextDouble() - 0.5) * 0.9;
        final sp = 700 + _rnd.nextDouble() * 900;
        _ps.add(_Particle(
          local,
          Offset(cos(a) * sp, sin(a) * sp),
          _rnd.nextDouble() * pi,
          (_rnd.nextDouble() - 0.5) * 16,
          colors[_rnd.nextInt(colors.length)],
          6 + _rnd.nextDouble() * 8,
          _rnd.nextInt(3),
          0.25 + _rnd.nextDouble() * 0.25,
        ));
      }
    }
    if (!_ticker.isActive) _ticker.start();
    setState(() {
      _banner = banner;
      _bannerId++;
    });
    final id = _bannerId;
    Future.delayed(const Duration(milliseconds: 2600), () {
      if (mounted && id == _bannerId) setState(() => _banner = null);
    });
  }

  @override
  Widget build(BuildContext context) {
    return Stack(
      children: [
        widget.child,
        Positioned.fill(
          child: IgnorePointer(
            child: RepaintBoundary(
              child: CustomPaint(painter: _ConfettiPainter(_ps, _repaint)),
            ),
          ),
        ),
        Positioned(
          left: 0,
          right: 0,
          top: MediaQuery.of(context).size.height * 0.32,
          child: IgnorePointer(
            child: AnimatedSwitcher(
              duration: const Duration(milliseconds: 500),
              switchInCurve: Curves.elasticOut,
              switchOutCurve: Curves.easeIn,
              transitionBuilder: (c, a) => ScaleTransition(
                  scale: a, child: FadeTransition(opacity: a, child: c)),
              child: _banner == null
                  ? const SizedBox.shrink()
                  : Center(
                      key: ValueKey(_bannerId),
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                            horizontal: 28, vertical: 18),
                        decoration: BoxDecoration(
                          gradient:
                              LinearGradient(colors: [kAccent, kAccentDeep]),
                          borderRadius: BorderRadius.circular(26),
                          boxShadow: [
                            BoxShadow(
                                color: kAccent.withValues(alpha: 0.5),
                                blurRadius: 40,
                                spreadRadius: 2)
                          ],
                        ),
                        child: Text(
                          _banner!,
                          style: const TextStyle(
                            color: Colors.white,
                            fontSize: 26,
                            fontWeight: FontWeight.w800,
                            decoration: TextDecoration.none,
                            fontFamily: 'Poppins',
                            fontFamilyFallback: kFontFallback,
                          ),
                        ),
                      ),
                    ),
            ),
          ),
        ),
      ],
    );
  }
}

class _ConfettiPainter extends CustomPainter {
  final List<_Particle> ps;
  _ConfettiPainter(this.ps, Listenable repaint) : super(repaint: repaint);

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint();
    for (final p in ps) {
      paint.color = p.color.withValues(alpha: p.life.clamp(0.0, 1.0));
      canvas.save();
      canvas.translate(p.pos.dx, p.pos.dy);
      canvas.rotate(p.rot);
      final flip = cos(p.rot * 2).abs() * 0.8 + 0.2;
      switch (p.shape) {
        case 0:
          canvas.drawRRect(
              RRect.fromRectAndRadius(
                  Rect.fromCenter(
                      center: Offset.zero,
                      width: p.size,
                      height: p.size * 0.6 * flip),
                  const Radius.circular(1.5)),
              paint);
          break;
        case 1:
          canvas.drawCircle(Offset.zero, p.size * 0.38, paint);
          break;
        default:
          canvas.drawRRect(
              RRect.fromRectAndRadius(
                  Rect.fromCenter(
                      center: Offset.zero,
                      width: p.size * 0.35,
                      height: p.size * 1.4 * flip),
                  const Radius.circular(2)),
              paint);
      }
      canvas.restore();
    }
  }

  @override
  bool shouldRepaint(covariant _ConfettiPainter oldDelegate) => true;
}
