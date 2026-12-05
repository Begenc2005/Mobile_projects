import 'package:flutter/material.dart';

import '../core/l10n.dart';
import '../core/store.dart';
import '../ui/common.dart';
import '../ui/glow.dart';
import '../ui/theme.dart';

const glowStyles = ['aurora', 'orbs', 'pulse'];
const glowPalettes = [
  'accent',
  'habits',
  'sunset',
  'ocean',
  'forest',
  'neon',
  'royal'
];

String glowStyleLabel(String s) => switch (s) {
      'orbs' => tr('Orbs'),
      'pulse' => tr('Pulse'),
      _ => tr('Aurora'),
    };

String glowPaletteLabel(String s) => switch (s) {
      'habits' => tr('Habit colors'),
      'sunset' => tr('Sunset'),
      'ocean' => tr('Ocean'),
      'forest' => tr('Forest'),
      'neon' => tr('Neon'),
      'royal' => tr('Royal'),
      _ => tr('Accent'),
    };

/// Small rounded live preview of the glow with the given settings.
class GlowPreview extends StatelessWidget {
  final String style;
  final String palette;
  final double height;
  final double radius;
  final Widget? child;
  const GlowPreview({
    super.key,
    required this.style,
    required this.palette,
    this.height = 90,
    this.radius = 20,
    this.child,
  });

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final st = s.settings;
    return ClipRRect(
      borderRadius: BorderRadius.circular(radius),
      child: SizedBox(
        height: height,
        child: Stack(
          fit: StackFit.expand,
          children: [
            ColoredBox(color: p.bg),
            LiveGlow(
              style: style,
              colors: Glow.colorsFor(s, palette),
              intensity: (st.glowIntensity + 0.25).clamp(0.0, 1.0),
              speed: st.glowSpeed * 1.6,
              dark: p.dark,
              react: false,
              preview: true,
            ),
            if (child != null) child!,
          ],
        ),
      ),
    );
  }
}

/// Settings card: switch + inline preview + customize button.
class GlowSettingsCard extends StatelessWidget {
  const GlowSettingsCard({super.key});

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final st = s.settings;
    return Container(
      margin: const EdgeInsets.fromLTRB(16, 0, 16, 16),
      padding: const EdgeInsets.fromLTRB(20, 14, 16, 14),
      decoration:
          BoxDecoration(color: p.card, borderRadius: BorderRadius.circular(22)),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Icon(Icons.auto_awesome_rounded,
                  color: p.text.withValues(alpha: 0.75), size: 26),
              const SizedBox(width: 18),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(tr('Live background'),
                        style: TextStyle(
                            color: p.text,
                            fontSize: 17,
                            fontWeight: FontWeight.w500)),
                    Text(tr('Softly glowing, animated accent light'),
                        style: TextStyle(color: p.muted, fontSize: 12.5)),
                  ],
                ),
              ),
              GlowSwitch(
                value: st.glow,
                onChanged: (v) => s.updateSettings((x) => x.glow = v),
              ),
            ],
          ),
          AnimatedSize(
            duration: const Duration(milliseconds: 380),
            curve: Curves.easeOutCubic,
            child: !st.glow
                ? const SizedBox(width: double.infinity)
                : Padding(
                    padding: const EdgeInsets.only(top: 14),
                    child: Bouncy(
                      scale: 0.97,
                      onTap: () => showGlowSheet(context),
                      child: GlowPreview(
                        style: st.glowStyle,
                        palette: st.glowPalette,
                        height: 96,
                        child: Padding(
                          padding: const EdgeInsets.symmetric(horizontal: 16),
                          child: Row(
                            children: [
                              Expanded(
                                child: Column(
                                  mainAxisAlignment: MainAxisAlignment.center,
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Text(glowStyleLabel(st.glowStyle),
                                        style: TextStyle(
                                            color: p.text,
                                            fontSize: 18,
                                            fontWeight: FontWeight.w700)),
                                    Text(glowPaletteLabel(st.glowPalette),
                                        style: TextStyle(
                                            color:
                                                p.text.withValues(alpha: 0.7),
                                            fontSize: 13)),
                                  ],
                                ),
                              ),
                              Container(
                                padding: const EdgeInsets.symmetric(
                                    horizontal: 14, vertical: 8),
                                decoration: BoxDecoration(
                                  color: p.bg.withValues(alpha: 0.55),
                                  borderRadius: BorderRadius.circular(16),
                                ),
                                child: Row(
                                  mainAxisSize: MainAxisSize.min,
                                  children: [
                                    Icon(Icons.tune_rounded,
                                        color: kAccent, size: 18),
                                    const SizedBox(width: 6),
                                    Text(tr('Customize'),
                                        style: TextStyle(
                                            color: kAccent,
                                            fontWeight: FontWeight.w700,
                                            fontSize: 14)),
                                  ],
                                ),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ),
                  ),
          ),
        ],
      ),
    );
  }
}

Future<void> showGlowSheet(BuildContext context) {
  return showAppSheet<void>(context, (ctx) => const _GlowSheet());
}

class _GlowSheet extends StatelessWidget {
  const _GlowSheet();

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final st = s.settings;

    Widget label(String t, [String? value]) => Padding(
          padding: const EdgeInsets.fromLTRB(4, 20, 4, 10),
          child: Row(
            children: [
              Expanded(
                child: Text(t,
                    style: TextStyle(
                        color: p.muted,
                        fontSize: 15,
                        fontWeight: FontWeight.w600)),
              ),
              if (value != null)
                Text(value,
                    style: TextStyle(
                        color: kAccent,
                        fontSize: 14,
                        fontWeight: FontWeight.w700)),
            ],
          ),
        );

    String level(double v, List<String> names) =>
        names[(v * (names.length - 1)).round().clamp(0, names.length - 1)];

    return SafeArea(
      top: false,
      child: SizedBox(
        height: MediaQuery.of(context).size.height * 0.86,
        child: Column(
          children: [
            const SheetHandle(),
            Text(tr('Live background'),
                style: TextStyle(
                    color: p.text, fontSize: 26, fontWeight: FontWeight.w700)),
            const SizedBox(height: 14),
            Expanded(
              child: ListView(
                padding: const EdgeInsets.fromLTRB(20, 0, 20, 24),
                physics: const BouncingScrollPhysics(),
                children: [
                  // big preview with a sample card to judge readability
                  GlowPreview(
                    style: st.glowStyle,
                    palette: st.glowPalette,
                    height: 170,
                    radius: 26,
                    child: Center(
                      child: Container(
                        margin: const EdgeInsets.symmetric(horizontal: 26),
                        padding: const EdgeInsets.all(10),
                        decoration: BoxDecoration(
                          color: p.tint(const Color(0xFF2196F3), 0.2),
                          borderRadius: BorderRadius.circular(34),
                        ),
                        child: Row(
                          children: [
                            Container(
                              width: 46,
                              height: 46,
                              decoration: const BoxDecoration(
                                  shape: BoxShape.circle,
                                  color: Color(0xFF2196F3)),
                              alignment: Alignment.center,
                              child: const Text('R',
                                  style: TextStyle(
                                      color: Color(0xFF05080C),
                                      fontSize: 22,
                                      fontWeight: FontWeight.w800)),
                            ),
                            const SizedBox(width: 14),
                            Expanded(
                              child: Column(
                                mainAxisSize: MainAxisSize.min,
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(tr('Reading book'),
                                      style: TextStyle(
                                          color: p.text,
                                          fontSize: 16,
                                          fontWeight: FontWeight.w700)),
                                  Text('12:40/01:00:00',
                                      style: TextStyle(
                                          color: p.muted, fontSize: 13)),
                                ],
                              ),
                            ),
                            Container(
                              width: 36,
                              height: 36,
                              decoration: BoxDecoration(
                                shape: BoxShape.circle,
                                border: Border.all(
                                    color: const Color(0xFF2196F3), width: 2.6),
                              ),
                              child: const Icon(Icons.play_arrow_rounded,
                                  color: Color(0xFF2196F3), size: 22),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ),
                  label(tr('Style')),
                  Row(
                    children: [
                      for (var i = 0; i < glowStyles.length; i++) ...[
                        if (i > 0) const SizedBox(width: 10),
                        Expanded(
                          child: Bouncy(
                            onTap: () => s.updateSettings(
                                (x) => x.glowStyle = glowStyles[i]),
                            child: AnimatedContainer(
                              duration: const Duration(milliseconds: 250),
                              padding: const EdgeInsets.all(4),
                              decoration: BoxDecoration(
                                borderRadius: BorderRadius.circular(20),
                                border: Border.all(
                                  color: st.glowStyle == glowStyles[i]
                                      ? kAccent
                                      : Colors.transparent,
                                  width: 2,
                                ),
                              ),
                              child: Column(
                                children: [
                                  GlowPreview(
                                    style: glowStyles[i],
                                    palette: st.glowPalette,
                                    height: 78,
                                    radius: 16,
                                  ),
                                  const SizedBox(height: 8),
                                  Text(glowStyleLabel(glowStyles[i]),
                                      style: TextStyle(
                                          color: st.glowStyle == glowStyles[i]
                                              ? kAccent
                                              : p.text,
                                          fontWeight: FontWeight.w700,
                                          fontSize: 14)),
                                  const SizedBox(height: 4),
                                ],
                              ),
                            ),
                          ),
                        ),
                      ],
                    ],
                  ),
                  label(tr('Colors'), glowPaletteLabel(st.glowPalette)),
                  SizedBox(
                    height: 58,
                    child: ListView.separated(
                      scrollDirection: Axis.horizontal,
                      physics: const BouncingScrollPhysics(),
                      itemCount: glowPalettes.length,
                      separatorBuilder: (_, __) => const SizedBox(width: 12),
                      itemBuilder: (_, i) {
                        final key = glowPalettes[i];
                        final cols = Glow.colorsFor(s, key);
                        final sel = st.glowPalette == key;
                        return Bouncy(
                          onTap: () =>
                              s.updateSettings((x) => x.glowPalette = key),
                          child: AnimatedContainer(
                            duration: const Duration(milliseconds: 300),
                            curve: Curves.easeOutBack,
                            width: 54,
                            height: 54,
                            padding: EdgeInsets.all(sel ? 4 : 0),
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              border: Border.all(
                                  color: sel ? p.text : Colors.transparent,
                                  width: 2.5),
                            ),
                            child: Container(
                              decoration: BoxDecoration(
                                shape: BoxShape.circle,
                                gradient: SweepGradient(
                                    colors: [...cols, cols.first]),
                                boxShadow: [
                                  BoxShadow(
                                      color: cols.first.withValues(alpha: 0.45),
                                      blurRadius: 12),
                                ],
                              ),
                              child: key == 'habits'
                                  ? const Icon(Icons.auto_awesome_rounded,
                                      color: Colors.white, size: 20)
                                  : null,
                            ),
                          ),
                        );
                      },
                    ),
                  ),
                  label(
                      tr('Intensity'),
                      level(st.glowIntensity, [
                        tr('Subtle'),
                        tr('Soft'),
                        tr('Balanced'),
                        tr('Bright'),
                        tr('Vivid')
                      ])),
                  _Slider(
                    value: st.glowIntensity,
                    min: 0,
                    max: 1,
                    onChanged: (v) =>
                        s.updateSettings((x) => x.glowIntensity = v),
                  ),
                  label(
                      tr('Speed'),
                      level((st.glowSpeed - 0.4) / 1.6, [
                        tr('Calm'),
                        tr('Relaxed'),
                        tr('Normal'),
                        tr('Lively'),
                        tr('Fast')
                      ])),
                  _Slider(
                    value: st.glowSpeed,
                    min: 0.4,
                    max: 2.0,
                    onChanged: (v) => s.updateSettings((x) => x.glowSpeed = v),
                  ),
                  const SizedBox(height: 16),
                  Container(
                    padding: const EdgeInsets.fromLTRB(18, 12, 14, 12),
                    decoration: BoxDecoration(
                        color: p.card, borderRadius: BorderRadius.circular(20)),
                    child: Row(
                      children: [
                        Icon(Icons.flare_rounded, color: kAccent),
                        const SizedBox(width: 14),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(tr('Glow on completion'),
                                  style: TextStyle(
                                      color: p.text,
                                      fontSize: 16,
                                      fontWeight: FontWeight.w600)),
                              Text(tr('The background flares in the habit\'s color'),
                                  style: TextStyle(
                                      color: p.muted, fontSize: 12.5)),
                            ],
                          ),
                        ),
                        GlowSwitch(
                          value: st.glowReact,
                          onChanged: (v) {
                            s.updateSettings((x) => x.glowReact = v);
                            if (v) Glow.pulse(kAccent);
                          },
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 18),
                  Row(
                    children: [
                      Expanded(
                        child: TileButton(
                          height: 56,
                          color: p.card,
                          onTap: () {
                            Glow.pulse(Glow.colorsFor(s, st.glowPalette).first);
                            Hx.medium();
                          },
                          child: Row(
                            mainAxisAlignment: MainAxisAlignment.center,
                            children: [
                              Icon(Icons.bolt_rounded, color: kAccent),
                              const SizedBox(width: 8),
                              Flexible(
                                  child: FittedBox(
                                      fit: BoxFit.scaleDown,
                                      child: Text(tr('Try the flare'),
                                          style: TextStyle(
                                              color: p.text,
                                              fontWeight: FontWeight.w700,
                                              fontSize: 15)))),
                            ],
                          ),
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: TileButton(
                          height: 56,
                          color: p.card,
                          onTap: () => s.updateSettings((x) {
                            x.glowStyle = 'aurora';
                            x.glowPalette = 'accent';
                            x.glowIntensity = 0.55;
                            x.glowSpeed = 1.0;
                            x.glowReact = true;
                          }),
                          child: Row(
                            mainAxisAlignment: MainAxisAlignment.center,
                            children: [
                              Icon(Icons.restart_alt_rounded, color: p.muted),
                              const SizedBox(width: 8),
                              Flexible(
                                  child: FittedBox(
                                      fit: BoxFit.scaleDown,
                                      child: Text(tr('Reset'),
                                          style: TextStyle(
                                              color: p.text,
                                              fontWeight: FontWeight.w700,
                                              fontSize: 15)))),
                            ],
                          ),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _Slider extends StatelessWidget {
  final double value, min, max;
  final ValueChanged<double> onChanged;
  const _Slider(
      {required this.value,
      required this.min,
      required this.max,
      required this.onChanged});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 4),
      decoration:
          BoxDecoration(color: p.card, borderRadius: BorderRadius.circular(18)),
      child: SliderTheme(
        data: SliderThemeData(
          trackHeight: 8,
          activeTrackColor: kAccent,
          inactiveTrackColor: kAccent.withValues(alpha: 0.18),
          thumbColor: Colors.white,
          overlayColor: kAccent.withValues(alpha: 0.15),
          thumbShape:
              const RoundSliderThumbShape(enabledThumbRadius: 11, elevation: 4),
        ),
        child: Slider(
            value: value.clamp(min, max),
            min: min,
            max: max,
            onChanged: onChanged),
      ),
    );
  }
}

/// Same look as the switches on the settings screen.
class GlowSwitch extends StatelessWidget {
  final bool value;
  final ValueChanged<bool> onChanged;
  const GlowSwitch({super.key, required this.value, required this.onChanged});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return GestureDetector(
      onTap: () {
        Hx.select();
        onChanged(!value);
      },
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 300),
        width: 56,
        height: 32,
        padding: const EdgeInsets.all(3),
        decoration: BoxDecoration(
          color: value ? kAccent : p.card2,
          borderRadius: BorderRadius.circular(20),
        ),
        child: AnimatedAlign(
          duration: const Duration(milliseconds: 350),
          curve: Curves.easeOutBack,
          alignment: value ? Alignment.centerRight : Alignment.centerLeft,
          child: Container(
            width: 26,
            height: 26,
            decoration: BoxDecoration(
              color: value ? Colors.white : p.muted,
              shape: BoxShape.circle,
            ),
          ),
        ),
      ),
    );
  }
}
