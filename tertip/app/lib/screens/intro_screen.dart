import 'dart:math';

import 'package:flutter/material.dart';

import '../core/l10n.dart';
import '../core/store.dart';
import '../ui/avatar.dart';
import '../ui/common.dart';
import '../ui/theme.dart';
import '../ui/water_balloon.dart';
import 'settings_screen.dart' show showAvatarSheet;

/// First-run introduction.
class IntroScreen extends StatefulWidget {
  final VoidCallback onDone;
  const IntroScreen({super.key, required this.onDone});

  @override
  State<IntroScreen> createState() => _IntroScreenState();
}

class _IntroScreenState extends State<IntroScreen>
    with TickerProviderStateMixin {
  final _pc = PageController();
  double _page = 0;
  late final AnimationController _loop =
      AnimationController(vsync: this, duration: const Duration(seconds: 6))
        ..repeat();
  late final _name = TextEditingController(
      text: StoreScope.read(context).settings.profileName);
  static const _count = 4;

  @override
  void initState() {
    super.initState();
    _pc.addListener(() => setState(() => _page = _pc.page ?? 0));
  }

  @override
  void dispose() {
    _pc.dispose();
    _loop.dispose();
    _name.dispose();
    super.dispose();
  }

  void _next() {
    Hx.light();
    final i = _page.round();
    if (i < _count - 1) {
      _pc.animateToPage(i + 1,
          duration: const Duration(milliseconds: 650),
          curve: Curves.easeOutCubic);
    } else {
      final s = StoreScope.read(context);
      s.updateSettings((x) {
        x.profileName = _name.text.trim();
        x.onboarded = true;
      });
      Hx.heavy();
      widget.onDone();
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final last = _page.round() == _count - 1;
    return Scaffold(
      backgroundColor: Colors.transparent,
      resizeToAvoidBottomInset: true,
      body: SafeArea(
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 8, 12, 0),
              child: Row(
                children: [
                  Text('Tertip',
                      style: TextStyle(
                          color: p.text,
                          fontSize: 18,
                          fontWeight: FontWeight.w800,
                          letterSpacing: 0.5)),
                  const Spacer(),
                  AnimatedOpacity(
                    opacity: last ? 0 : 1,
                    duration: const Duration(milliseconds: 250),
                    child: TextButton(
                      onPressed: last
                          ? null
                          : () => _pc.animateToPage(_count - 1,
                              duration: const Duration(milliseconds: 800),
                              curve: Curves.easeInOutCubic),
                      child: Text(tr('Skip'),
                          style: TextStyle(
                              color: p.muted,
                              fontSize: 15,
                              fontWeight: FontWeight.w600)),
                    ),
                  ),
                ],
              ),
            ),
            Expanded(
              child: PageView(
                controller: _pc,
                physics: const BouncingScrollPhysics(),
                children: [
                  _page0(p),
                  _page1(p),
                  _page2(p),
                  _page3(p),
                ],
              ),
            ),
            // dots
            Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                for (var i = 0; i < _count; i++)
                  Builder(builder: (_) {
                    final d = (1 - (_page - i).abs()).clamp(0.0, 1.0);
                    return Container(
                      width: 8 + 22 * d,
                      height: 8,
                      margin: const EdgeInsets.symmetric(horizontal: 4),
                      decoration: BoxDecoration(
                        color: Color.lerp(p.card2, kAccent, d),
                        borderRadius: BorderRadius.circular(4),
                      ),
                    );
                  }),
              ],
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(24, 22, 24, 16),
              child: PrimaryButton(
                label: last ? tr("Let's begin") : tr('Continue'),
                icon: last
                    ? Icons.rocket_launch_rounded
                    : Icons.arrow_forward_rounded,
                onTap: _next,
              ),
            ),
          ],
        ),
      ),
    );
  }

  /// Parallax/fade helper for page [i].
  Widget _layer(int i, double depth, Widget child) {
    final d = (_page - i);
    return Opacity(
      opacity: (1 - d.abs() * 1.4).clamp(0.0, 1.0),
      child: Transform.translate(
        offset: Offset(-d * depth, 0),
        child: Transform.scale(scale: 1 - d.abs() * 0.12, child: child),
      ),
    );
  }

  Widget _texts(int i, Pal p, String title, String body) => _layer(
        i,
        120,
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 30),
          child: Column(
            children: [
              Text(title,
                  textAlign: TextAlign.center,
                  style: TextStyle(
                      color: p.text,
                      fontSize: 30,
                      height: 1.15,
                      letterSpacing: -0.8,
                      fontWeight: FontWeight.w800)),
              const SizedBox(height: 12),
              Text(body,
                  textAlign: TextAlign.center,
                  style:
                      TextStyle(color: p.muted, fontSize: 15.5, height: 1.45)),
            ],
          ),
        ),
      );

  // ------------------------------------------------------------ welcome
  Widget _page0(Pal p) {
    return Column(
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        _layer(
          0,
          260,
          SizedBox(
            width: 250,
            height: 250,
            child: AnimatedBuilder(
              animation: _loop,
              builder: (_, __) {
                final t = _loop.value * 2 * pi;
                return Stack(
                  alignment: Alignment.center,
                  children: [
                    for (var r = 0; r < 3; r++)
                      Transform.rotate(
                        angle: t * (r.isEven ? 1 : -1) * (0.5 + r * 0.25),
                        child: Container(
                          width: 150.0 + r * 45,
                          height: 150.0 + r * 45,
                          decoration: BoxDecoration(
                            shape: BoxShape.circle,
                            border: Border.all(
                                color:
                                    kAccent.withValues(alpha: 0.32 - r * 0.09),
                                width: 1.4),
                          ),
                          child: Align(
                            alignment: Alignment.topCenter,
                            child: Container(
                              width: 9 - r * 2.0,
                              height: 9 - r * 2.0,
                              decoration: BoxDecoration(
                                  shape: BoxShape.circle,
                                  color: kAccent,
                                  boxShadow: [
                                    BoxShadow(color: kAccent, blurRadius: 8)
                                  ]),
                            ),
                          ),
                        ),
                      ),
                    Transform.scale(
                      scale: 1 + 0.04 * sin(t * 2),
                      child: Container(
                        width: 118,
                        height: 118,
                        decoration: BoxDecoration(
                          borderRadius: BorderRadius.circular(36),
                          gradient: LinearGradient(
                            begin: Alignment.topLeft,
                            end: Alignment.bottomRight,
                            colors: [kAccentLight, kAccentDeep],
                          ),
                          boxShadow: [
                            BoxShadow(
                                color: kAccent.withValues(alpha: 0.55),
                                blurRadius: 40 + 12 * sin(t),
                                spreadRadius: 2),
                          ],
                        ),
                        child: const Icon(Icons.local_fire_department_rounded,
                            color: Colors.white, size: 74),
                      ),
                    ),
                  ],
                );
              },
            ),
          ),
        ),
        const SizedBox(height: 36),
        _texts(0, p, tr('Welcome to Tertip'),
            tr('Build discipline, one day at a time. Small steps, every day.')),
      ],
    );
  }

  // ------------------------------------------------------- build & quit
  Widget _page1(Pal p) {
    Widget card(int k, IconData icon, Color c, String title, bool check) {
      return AnimatedBuilder(
        animation: _loop,
        builder: (_, __) {
          final t = (_loop.value * 2 + k * 0.35) % 1.0;
          final on = check && t > 0.45;
          return Transform.translate(
            offset: Offset(0, sin((_loop.value + k * 0.3) * 2 * pi) * 4),
            child: Container(
              width: 270,
              margin: const EdgeInsets.symmetric(vertical: 7),
              padding: const EdgeInsets.all(10),
              decoration: p.glass(radius: 22, tint: c, tintAlpha: 0.14),
              child: Row(
                children: [
                  Container(
                    width: 44,
                    height: 44,
                    decoration: BoxDecoration(
                        color: c, borderRadius: BorderRadius.circular(14)),
                    child: Icon(icon, color: Colors.white),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Text(title,
                        style: TextStyle(
                            color: p.text,
                            fontSize: 15.5,
                            fontWeight: FontWeight.w700)),
                  ),
                  AnimatedContainer(
                    duration: const Duration(milliseconds: 350),
                    curve: Curves.easeOutBack,
                    width: 34,
                    height: 34,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      color: on ? c : Colors.transparent,
                      border: Border.all(color: c, width: 2.4),
                    ),
                    child: Icon(Icons.check_rounded,
                        size: 20,
                        color: on ? Colors.white : c.withValues(alpha: 0.5)),
                  ),
                ],
              ),
            ),
          );
        },
      );
    }

    return Column(
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        _layer(
            1,
            300,
            card(0, Icons.menu_book_rounded, const Color(0xFF3E91FF),
                tr('Reading book'), true)),
        _layer(
            1,
            380,
            card(1, Icons.self_improvement_rounded, const Color(0xFF1FCFA0),
                tr('Meditation'), true)),
        _layer(
            1,
            460,
            card(2, Icons.smoke_free_rounded, const Color(0xFFFF5A5A),
                tr('No smoking'), true)),
        const SizedBox(height: 34),
        _texts(1, p, tr('Build good habits, quit bad ones'),
            tr('Track tasks, amounts or time. Reminders and widgets keep you on track.')),
      ],
    );
  }

  // ------------------------------------------------------------ progress
  Widget _page2(Pal p) {
    return Column(
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        _layer(
          2,
          260,
          AnimatedBuilder(
            animation: _loop,
            builder: (_, __) {
              final v =
                  (sin(_loop.value * 2 * pi - pi / 2) + 1) / 2 * 0.9 + 0.08;
              return Row(
                mainAxisAlignment: MainAxisAlignment.center,
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  WaterBalloon(
                      value: v, size: 130, label: '${(v * 100).round()}%'),
                  const SizedBox(width: 18),
                  Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Icon(Icons.local_fire_department_rounded,
                          color: kAccent, size: 46 + 6 * v),
                      Text('${(v * 30).round()}',
                          style: TextStyle(
                              color: kAccent,
                              fontSize: 30,
                              fontWeight: FontWeight.w800)),
                      Text(tr('day streak'),
                          style: TextStyle(color: p.muted, fontSize: 12.5)),
                      const SizedBox(height: 30),
                    ],
                  ),
                ],
              );
            },
          ),
        ),
        const SizedBox(height: 34),
        _texts(2, p, tr('Watch your progress grow'),
            tr('Fill the balloon every day, keep the streak alive and unlock new habit slots.')),
      ],
    );
  }

  // ------------------------------------------------------------ profile
  Widget _page3(Pal p) {
    final s = StoreScope.of(context);
    return SingleChildScrollView(
      padding: const EdgeInsets.symmetric(horizontal: 28),
      child: Column(
        children: [
          const SizedBox(height: 20),
          _layer(
            3,
            200,
            Bouncy(
              onTap: () => showAvatarSheet(context),
              child: Stack(
                clipBehavior: Clip.none,
                children: [
                  const ProfileAvatar(size: 120),
                  Positioned(
                    right: -2,
                    bottom: -2,
                    child: Container(
                      width: 40,
                      height: 40,
                      decoration: BoxDecoration(
                        color: p.dark ? const Color(0xFF1C2230) : Colors.white,
                        shape: BoxShape.circle,
                        border: Border.all(color: p.stroke),
                      ),
                      child: Icon(Icons.photo_camera_rounded,
                          color: kAccent, size: 20),
                    ),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 26),
          _texts(3, p, tr('Make it yours'),
              tr('Add your name, a photo and your favourite color.')),
          const SizedBox(height: 22),
          _layer(
            3,
            160,
            Container(
              height: 58,
              padding: const EdgeInsets.symmetric(horizontal: 18),
              decoration: p.glass(radius: 18),
              alignment: Alignment.center,
              child: TextField(
                controller: _name,
                textCapitalization: TextCapitalization.words,
                style: TextStyle(
                    color: p.text, fontSize: 18, fontWeight: FontWeight.w600),
                decoration: InputDecoration(
                  border: InputBorder.none,
                  hintText: tr('Your name'),
                  hintStyle: TextStyle(color: p.muted),
                  icon: Icon(Icons.person_rounded, color: p.muted),
                ),
              ),
            ),
          ),
          const SizedBox(height: 18),
          _layer(
            3,
            220,
            Wrap(
              spacing: 10,
              runSpacing: 10,
              alignment: WrapAlignment.center,
              children: [
                for (final c in kAccentChoices)
                  Bouncy(
                    onTap: () => s.updateSettings((x) => x.accent = c),
                    child: AnimatedContainer(
                      duration: const Duration(milliseconds: 300),
                      curve: Curves.easeOutBack,
                      width: 38,
                      height: 38,
                      padding: EdgeInsets.all(s.settings.accent == c ? 3 : 0),
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        border: Border.all(
                            color: s.settings.accent == c
                                ? p.text
                                : Colors.transparent,
                            width: 2),
                      ),
                      child: Container(
                        decoration: BoxDecoration(
                            shape: BoxShape.circle, color: Color(c)),
                      ),
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(height: 20),
        ],
      ),
    );
  }
}
