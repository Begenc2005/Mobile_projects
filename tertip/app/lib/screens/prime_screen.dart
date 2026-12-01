import 'dart:math';

import 'package:flutter/material.dart';

import '../core/l10n.dart';
import '../ui/common.dart';
import '../ui/theme.dart';

class PrimeScreen extends StatefulWidget {
  const PrimeScreen({super.key});
  @override
  State<PrimeScreen> createState() => _PrimeScreenState();
}

class _PrimeScreenState extends State<PrimeScreen>
    with SingleTickerProviderStateMixin {
  late final AnimationController _c =
      AnimationController(vsync: this, duration: const Duration(seconds: 8))
        ..repeat();

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final features = [
      (Icons.widgets_rounded, tr('Homescreen widgets')),
      (Icons.bar_chart_rounded, tr('Motivational statistics')),
      (Icons.event_repeat_rounded, tr('Plan recurring habits')),
      (Icons.notifications_active_rounded, tr('Advanced notifications')),
      (Icons.palette_rounded, tr('Unlimited color themes for your habits')),
      (Icons.cloud_sync_rounded, tr('Data backup & restore')),
      (Icons.insights_rounded, tr('Habit strength & heatmaps')),
      (Icons.emoji_emotions_rounded, tr('And much more!')),
    ];
    return Scaffold(
      backgroundColor: p.bg,
      body: Stack(
        children: [
          // animated aurora background
          Positioned.fill(
            child: AnimatedBuilder(
              animation: _c,
              builder: (_, __) => CustomPaint(
                painter: _AuroraPainter(_c.value, p.dark),
              ),
            ),
          ),
          SafeArea(
            child: Column(
              children: [
                Align(
                  alignment: Alignment.centerRight,
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(0, 8, 16, 0),
                    child: CircleIconButton(
                        icon: Icons.close_rounded,
                        size: 56,
                        onTap: () => Navigator.pop(context)),
                  ),
                ),
                Expanded(
                  child: ListView(
                    padding: const EdgeInsets.symmetric(horizontal: 24),
                    physics: const BouncingScrollPhysics(),
                    children: [
                      Entrance(
                        scale: true,
                        durationMs: 900,
                        child: Center(
                          child: AnimatedBuilder(
                            animation: _c,
                            builder: (_, child) => Transform.translate(
                              offset: Offset(0, sin(_c.value * 2 * pi * 2) * 6),
                              child: child,
                            ),
                            child: Container(
                              width: 120,
                              height: 120,
                              decoration: BoxDecoration(
                                shape: BoxShape.circle,
                                gradient: const LinearGradient(
                                  begin: Alignment.topLeft,
                                  end: Alignment.bottomRight,
                                  colors: [Color(0xFFFFC371), kAccentDeep],
                                ),
                                boxShadow: [
                                  BoxShadow(
                                      color: kAccent.withValues(alpha: 0.6),
                                      blurRadius: 50,
                                      spreadRadius: 6),
                                ],
                              ),
                              child: const Icon(Icons.workspace_premium_rounded,
                                  color: Colors.white, size: 70),
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(height: 26),
                      Entrance(
                        delayMs: 150,
                        child: Text(tr('Unlock your full potential'),
                            style: TextStyle(
                                color: p.text,
                                fontSize: 38,
                                height: 1.15,
                                fontWeight: FontWeight.w800)),
                      ),
                      const SizedBox(height: 22),
                      for (var i = 0; i < features.length; i++)
                        Entrance(
                          delayMs: 250 + i * 70,
                          dx: -30,
                          dy: 0,
                          child: Padding(
                            padding: const EdgeInsets.symmetric(vertical: 9),
                            child: Row(
                              children: [
                                Icon(features[i].$1,
                                    color: const Color(0xFFF5A623), size: 32),
                                const SizedBox(width: 18),
                                Expanded(
                                  child: Text(features[i].$2,
                                      style: TextStyle(
                                          color: p.text,
                                          fontSize: 18,
                                          fontWeight: FontWeight.w500)),
                                ),
                                const Icon(Icons.check_circle_rounded,
                                    color: Color(0xFF4CD964), size: 24),
                              ],
                            ),
                          ),
                        ),
                      const SizedBox(height: 26),
                      Entrance(
                        delayMs: 850,
                        scale: true,
                        child: Container(
                          padding: const EdgeInsets.all(22),
                          decoration: BoxDecoration(
                            color: kAccent.withValues(alpha: 0.1),
                            borderRadius: BorderRadius.circular(24),
                            border: Border.all(color: kAccent, width: 2.4),
                          ),
                          child: Row(
                            children: [
                              Expanded(
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Text(tr('Lifetime'),
                                        style: TextStyle(
                                            color: p.text,
                                            fontSize: 26,
                                            fontWeight: FontWeight.w700)),
                                    const SizedBox(height: 6),
                                    Container(
                                      padding: const EdgeInsets.symmetric(
                                          horizontal: 12, vertical: 3),
                                      decoration: BoxDecoration(
                                          color: kAccent,
                                          borderRadius:
                                              BorderRadius.circular(14)),
                                      child: Text(tr('Unlocked'),
                                          style: const TextStyle(
                                              color: Color(0xFF1A0E08),
                                              fontWeight: FontWeight.w700)),
                                    ),
                                  ],
                                ),
                              ),
                              Column(
                                crossAxisAlignment: CrossAxisAlignment.end,
                                children: [
                                  Text(tr('FREE'),
                                      style: TextStyle(
                                          color: p.text,
                                          fontSize: 30,
                                          fontWeight: FontWeight.w800)),
                                  Text(tr('forever'),
                                      style: TextStyle(
                                          color: p.muted, fontSize: 15)),
                                ],
                              ),
                            ],
                          ),
                        ),
                      ),
                      const SizedBox(height: 24),
                    ],
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(24, 0, 24, 16),
                  child: PrimaryButton(
                    label: tr('All features active'),
                    icon: Icons.verified_rounded,
                    onTap: () => Navigator.pop(context),
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _AuroraPainter extends CustomPainter {
  final double t;
  final bool dark;
  _AuroraPainter(this.t, this.dark);

  @override
  void paint(Canvas canvas, Size size) {
    final blobs = [
      (const Color(0xFFFF8652), 0.2, 0.15, 0.55),
      (const Color(0xFFFF4F8B), 0.85, 0.3, 0.45),
      (const Color(0xFFFFC371), 0.5, 0.75, 0.5),
    ];
    for (var i = 0; i < blobs.length; i++) {
      final b = blobs[i];
      final a = t * 2 * pi + i * 2.1;
      final c = Offset(
        size.width * (b.$2 + 0.12 * sin(a)),
        size.height * (b.$3 + 0.06 * cos(a * 1.3)),
      );
      final r = size.width * b.$4;
      canvas.drawCircle(
        c,
        r,
        Paint()
          ..shader = RadialGradient(colors: [
            b.$1.withValues(alpha: dark ? 0.22 : 0.18),
            b.$1.withValues(alpha: 0),
          ]).createShader(Rect.fromCircle(center: c, radius: r)),
      );
    }
  }

  @override
  bool shouldRepaint(covariant _AuroraPainter old) => old.t != t;
}
