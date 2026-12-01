import 'dart:math';

import 'package:flutter/material.dart';

import '../core/dates.dart';
import '../core/l10n.dart';
import '../core/store.dart';
import '../ui/common.dart';
import '../ui/theme.dart';

const _quotes = [
  'We are what we repeatedly do. Excellence, then, is not an act, but a habit.',
  'Small daily improvements are the key to staggering long-term results.',
  'Motivation gets you going, but discipline keeps you growing.',
  'Success is the sum of small efforts, repeated day in and day out.',
  "Don't break the chain.",
  'The secret of your future is hidden in your daily routine.',
];

Future<void> showStreakSheet(BuildContext context) {
  return showAppSheet<void>(context, (ctx) => const _StreakSheet());
}

class _StreakSheet extends StatelessWidget {
  const _StreakSheet();

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final streak = s.perfectStreak();
    final best = s.bestPerfectStreak();
    final ws = D.weekStart(D.today());
    final quote = _quotes[D.today().day % _quotes.length];
    return SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(22, 0, 22, 22),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const SheetHandle(),
            const SizedBox(height: 6),
            const _BigFlame(),
            const SizedBox(height: 4),
            CountUp(
              value: streak,
              style: const TextStyle(
                  color: kAccent,
                  fontSize: 64,
                  height: 1,
                  fontWeight: FontWeight.w800),
            ),
            Text(tr('day streak'),
                style: TextStyle(
                    color: p.text, fontSize: 22, fontWeight: FontWeight.w700)),
            const SizedBox(height: 4),
            Text(tr('Best: {n} days', {'n': best}),
                style: TextStyle(color: p.muted, fontSize: 15)),
            const SizedBox(height: 22),
            Container(
              padding: const EdgeInsets.symmetric(vertical: 16, horizontal: 8),
              decoration: BoxDecoration(
                  color: p.card, borderRadius: BorderRadius.circular(24)),
              child: Row(
                children: [
                  for (var i = 0; i < 7; i++)
                    Expanded(
                      child: Builder(builder: (_) {
                        final d = D.add(ws, i);
                        final future = d.isAfter(D.today());
                        final perfect = !future && s.isPerfectDay(d);
                        final ratio = future ? null : s.dayRatio(d);
                        return Entrance(
                          delayMs: 200 + i * 70,
                          scale: true,
                          child: Column(
                            children: [
                              Text(wdShort(d.weekday),
                                  style: TextStyle(
                                      color: D.isToday(d) ? kAccent : p.muted,
                                      fontSize: 12,
                                      fontWeight: FontWeight.w700)),
                              const SizedBox(height: 8),
                              Container(
                                width: 38,
                                height: 38,
                                decoration: BoxDecoration(
                                  shape: BoxShape.circle,
                                  color: perfect
                                      ? kAccent
                                      : (ratio ?? 0) > 0
                                          ? kAccent.withValues(alpha: 0.2)
                                          : p.card2,
                                ),
                                child: Icon(
                                  perfect
                                      ? Icons.local_fire_department_rounded
                                      : future
                                          ? Icons.more_horiz_rounded
                                          : Icons.close_rounded,
                                  size: 22,
                                  color: perfect
                                      ? const Color(0xFF1A0E08)
                                      : p.muted.withValues(alpha: 0.6),
                                ),
                              ),
                            ],
                          ),
                        );
                      }),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 18),
            Text('“${tr(quote)}”',
                textAlign: TextAlign.center,
                style: TextStyle(
                    color: p.muted,
                    fontSize: 15,
                    height: 1.4,
                    fontStyle: FontStyle.italic)),
            const SizedBox(height: 18),
            PrimaryButton(
                label: tr("Let's go!"), onTap: () => Navigator.pop(context)),
          ],
        ),
      ),
    );
  }
}

class _BigFlame extends StatefulWidget {
  const _BigFlame();
  @override
  State<_BigFlame> createState() => _BigFlameState();
}

class _BigFlameState extends State<_BigFlame>
    with SingleTickerProviderStateMixin {
  late final AnimationController _c = AnimationController(
      vsync: this, duration: const Duration(milliseconds: 1800))
    ..repeat();

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: 140,
      height: 140,
      child: AnimatedBuilder(
        animation: _c,
        builder: (_, __) {
          final t = _c.value * 2 * pi;
          return Stack(
            alignment: Alignment.center,
            children: [
              Container(
                width: 110 + sin(t) * 8,
                height: 110 + sin(t) * 8,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  boxShadow: [
                    BoxShadow(
                        color: kAccent.withValues(alpha: 0.35 + 0.15 * sin(t)),
                        blurRadius: 50,
                        spreadRadius: 6),
                  ],
                ),
              ),
              Transform(
                alignment: Alignment.bottomCenter,
                transform: Matrix4.identity()
                  ..scaleByDouble(
                      1 + 0.04 * sin(t * 2), 1 + 0.08 * sin(t * 1.5), 1, 1)
                  ..rotateZ(0.05 * sin(t)),
                child: ShaderMask(
                  shaderCallback: (r) => const LinearGradient(
                    begin: Alignment.bottomCenter,
                    end: Alignment.topCenter,
                    colors: [Color(0xFFFF4E2B), kAccent, Color(0xFFFFD45C)],
                  ).createShader(r),
                  child: const Icon(Icons.local_fire_department_rounded,
                      size: 120, color: Colors.white),
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}
