import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../core/dates.dart';
import '../core/l10n.dart';
import '../core/models.dart';
import 'common.dart';
import 'theme.dart';

// ------------------------------------------------------------ wheel picker
class Wheel extends StatefulWidget {
  final int count;
  final int initial;
  final String Function(int) label;
  final ValueChanged<int> onChanged;
  final bool loop;
  final double itemExtent;
  final double fontSize;
  final FixedExtentScrollController? controller;
  const Wheel({
    super.key,
    required this.count,
    required this.initial,
    required this.label,
    required this.onChanged,
    this.loop = false,
    this.itemExtent = 64,
    this.fontSize = 34,
    this.controller,
  });

  @override
  State<Wheel> createState() => _WheelState();
}

class _WheelState extends State<Wheel> {
  late final FixedExtentScrollController _c = widget.controller ??
      FixedExtentScrollController(initialItem: widget.initial);
  late int _sel = widget.initial;

  @override
  void dispose() {
    if (widget.controller == null) _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    Widget item(int i) {
      final sel = i == _sel;
      return Center(
        child: AnimatedDefaultTextStyle(
          duration: const Duration(milliseconds: 180),
          style: TextStyle(
            fontFamily: 'Poppins',
            fontFamilyFallback: kFontFallback,
            color: sel ? p.text : p.muted,
            fontSize: widget.fontSize,
            fontWeight: sel ? FontWeight.w500 : FontWeight.w400,
          ),
          child: Text(widget.label(i)),
        ),
      );
    }

    return ShaderMask(
      shaderCallback: (r) => const LinearGradient(
        begin: Alignment.topCenter,
        end: Alignment.bottomCenter,
        colors: [
          Colors.transparent,
          Colors.white,
          Colors.white,
          Colors.transparent
        ],
        stops: [0, 0.28, 0.72, 1],
      ).createShader(r),
      blendMode: BlendMode.dstIn,
      child: Stack(
        alignment: Alignment.center,
        children: [
          Container(
            height: widget.itemExtent * 0.98,
            decoration: BoxDecoration(
              color: p.card2,
              borderRadius: BorderRadius.circular(16),
            ),
          ),
          ListWheelScrollView.useDelegate(
            controller: _c,
            itemExtent: widget.itemExtent,
            diameterRatio: 2.4,
            perspective: 0.002,
            squeeze: 1.0,
            physics: const FixedExtentScrollPhysics(),
            overAndUnderCenterOpacity: 0.55,
            onSelectedItemChanged: (i) {
              final v = i % widget.count;
              setState(() => _sel = v);
              HapticFeedback.selectionClick();
              widget.onChanged(v);
            },
            childDelegate: widget.loop
                ? ListWheelChildLoopingListDelegate(
                    children: List.generate(widget.count, item))
                : ListWheelChildBuilderDelegate(
                    childCount: widget.count, builder: (_, i) => item(i)),
          ),
        ],
      ),
    );
  }
}

// ----------------------------------------------------------- amount sheet
Future<(int, String)?> showAmountSheet(
    BuildContext context, int value, String unit) {
  return showAppSheet<(int, String)>(context, (ctx) {
    return _AmountSheet(value: value, unit: unit);
  });
}

class _AmountSheet extends StatefulWidget {
  final int value;
  final String unit;
  const _AmountSheet({required this.value, required this.unit});
  @override
  State<_AmountSheet> createState() => _AmountSheetState();
}

class _AmountSheetState extends State<_AmountSheet> {
  late int v = widget.value.clamp(1, 9999);
  late final unitCtl = TextEditingController(text: widget.unit);
  late final numCtl = TextEditingController(text: '$v');
  bool typing = false;

  @override
  void dispose() {
    unitCtl.dispose();
    numCtl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(22, 0, 22, 22),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const SheetHandle(),
          Center(
            child: Text(tr('Amount'),
                style: TextStyle(
                    color: p.muted, fontSize: 20, fontWeight: FontWeight.w700)),
          ),
          const SizedBox(height: 18),
          SizedBox(
            height: 230,
            child: AnimatedSwitcher(
              duration: const Duration(milliseconds: 300),
              child: typing
                  ? Center(
                      key: const ValueKey('t'),
                      child: SizedBox(
                        width: 200,
                        child: TextField(
                          controller: numCtl,
                          autofocus: true,
                          keyboardType: TextInputType.number,
                          inputFormatters: [
                            FilteringTextInputFormatter.digitsOnly,
                            LengthLimitingTextInputFormatter(6),
                          ],
                          textAlign: TextAlign.center,
                          style: TextStyle(
                              color: p.text,
                              fontSize: 48,
                              fontWeight: FontWeight.w600),
                          decoration: InputDecoration(
                            border: InputBorder.none,
                            hintText: '1',
                            hintStyle: TextStyle(color: p.faint),
                          ),
                          onChanged: (s) => v = max(1, int.tryParse(s) ?? 1),
                        ),
                      ),
                    )
                  : Wheel(
                      key: const ValueKey('w'),
                      count: 999,
                      initial: min(v, 999) - 1,
                      label: (i) => '${i + 1}',
                      onChanged: (i) => v = i + 1,
                    ),
            ),
          ),
          const SizedBox(height: 18),
          Padding(
            padding: const EdgeInsets.only(left: 4, bottom: 8),
            child: Text(tr('Unit'),
                style: TextStyle(
                    color: p.muted, fontSize: 14, fontWeight: FontWeight.w600)),
          ),
          SizedBox(
            height: 36,
            child: ListView(
              scrollDirection: Axis.horizontal,
              children: [
                for (final u in [
                  tr('times'),
                  tr('glasses'),
                  tr('pages'),
                  tr('steps'),
                  'km',
                  'ml',
                ])
                  Padding(
                    padding: const EdgeInsets.only(right: 8),
                    child: Bouncy(
                      onTap: () => setState(() {
                        unitCtl.text = u == tr('times') ? '' : u;
                      }),
                      child: AnimatedContainer(
                        duration: const Duration(milliseconds: 200),
                        padding: const EdgeInsets.symmetric(horizontal: 14),
                        alignment: Alignment.center,
                        decoration: BoxDecoration(
                          color: (unitCtl.text.trim() == u ||
                                  (u == tr('times') &&
                                      unitCtl.text.trim().isEmpty))
                              ? kAccent.withValues(alpha: 0.25)
                              : p.card,
                          borderRadius: BorderRadius.circular(18),
                        ),
                        child: Text(u,
                            style: TextStyle(
                                color: p.text,
                                fontSize: 14,
                                fontWeight: FontWeight.w600)),
                      ),
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Bouncy(
                onTap: () => setState(() {
                  typing = !typing;
                  numCtl.text = '$v';
                }),
                child: AnimatedContainer(
                  duration: const Duration(milliseconds: 250),
                  width: 62,
                  height: 62,
                  decoration: BoxDecoration(
                    color: typing ? kAccent : p.card,
                    borderRadius: BorderRadius.circular(16),
                  ),
                  child: Icon(typing ? Icons.tune_rounded : Icons.edit_rounded,
                      color: typing ? Colors.black : p.muted),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Container(
                  height: 62,
                  decoration: BoxDecoration(
                    color: p.dark ? const Color(0xFF02030A) : p.card2,
                    borderRadius: BorderRadius.circular(16),
                    border: Border.all(color: p.faint, width: 1.4),
                  ),
                  alignment: Alignment.center,
                  child: TextField(
                    controller: unitCtl,
                    onChanged: (_) => setState(() {}),
                    inputFormatters: [
                      FilteringTextInputFormatter.deny(RegExp(r'^[0-9]')),
                      LengthLimitingTextInputFormatter(16),
                    ],
                    textAlign: TextAlign.center,
                    style: TextStyle(
                        color: p.text,
                        fontSize: 22,
                        fontWeight: FontWeight.w500),
                    decoration: InputDecoration(
                      border: InputBorder.none,
                      hintText: tr('times'),
                      hintStyle: TextStyle(color: p.muted),
                    ),
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 18),
          PrimaryButton(
            label: tr('Select'),
            onTap: () {
              var unit = unitCtl.text.trim();
              final n = int.tryParse(unit);
              var value = v;
              if (n != null) {
                value = n.clamp(1, 999999);
                unit = '';
              }
              if (unit == tr('times') || unit == tr('time')) unit = '';
              Navigator.pop(context, (value, unit));
            },
          ),
        ],
      ),
    );
  }
}

// ------------------------------------------------------------- time sheet
Future<int?> showTimeSheet(BuildContext context, int seconds) {
  return showAppSheet<int>(context, (ctx) => _TimeSheet(seconds: seconds));
}

class _TimeSheet extends StatefulWidget {
  final int seconds;
  const _TimeSheet({required this.seconds});
  @override
  State<_TimeSheet> createState() => _TimeSheetState();
}

class _TimeSheetState extends State<_TimeSheet> {
  late int h = widget.seconds ~/ 3600;
  late int m = (widget.seconds % 3600) ~/ 60;
  late int s = widget.seconds % 60;
  late final hc = FixedExtentScrollController(initialItem: h);
  late final mc = FixedExtentScrollController(initialItem: m);
  late final sc = FixedExtentScrollController(initialItem: s);

  static const presets = [60, 900, 1800, 2700, 3600, 5400, 7200, 10800, 14400];

  @override
  void dispose() {
    hc.dispose();
    mc.dispose();
    sc.dispose();
    super.dispose();
  }

  String _label(int sec) {
    final hh = sec ~/ 3600, mm = (sec % 3600) ~/ 60;
    if (hh > 0 && mm > 0) return '${hh}h ${mm}m';
    if (hh > 0) return '${hh}h';
    return '${mm}m';
  }

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final cur = h * 3600 + m * 60 + s;
    return Padding(
      padding: const EdgeInsets.fromLTRB(22, 0, 22, 22),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const SheetHandle(),
          GridView.count(
            crossAxisCount: 3,
            shrinkWrap: true,
            physics: const NeverScrollableScrollPhysics(),
            mainAxisSpacing: 12,
            crossAxisSpacing: 12,
            childAspectRatio: 1.6,
            children: [
              for (var i = 0; i < presets.length; i++)
                Entrance(
                  delayMs: 30 * i,
                  scale: true,
                  child: Bouncy(
                    onTap: () => Navigator.pop(context, presets[i]),
                    child: AnimatedContainer(
                      duration: const Duration(milliseconds: 250),
                      decoration: BoxDecoration(
                        color: cur == presets[i]
                            ? kAccent.withValues(alpha: 0.2)
                            : p.card,
                        borderRadius: BorderRadius.circular(16),
                        border: Border.all(
                            color: cur == presets[i]
                                ? kAccent
                                : Colors.transparent,
                            width: 1.5),
                      ),
                      alignment: Alignment.center,
                      child: Text(_label(presets[i]),
                          style: TextStyle(
                              color: p.text,
                              fontSize: 21,
                              fontWeight: FontWeight.w600)),
                    ),
                  ),
                ),
            ],
          ),
          const SizedBox(height: 22),
          Center(
            child: Text(tr('or'),
                style: TextStyle(
                    color: p.muted, fontSize: 20, fontWeight: FontWeight.w700)),
          ),
          const SizedBox(height: 10),
          SizedBox(
            height: 210,
            child: Row(
              children: [
                Expanded(
                  child: Wheel(
                    controller: hc,
                    count: 100,
                    initial: h,
                    loop: true,
                    label: (i) => two(i),
                    onChanged: (i) => setState(() => h = i),
                  ),
                ),
                const SizedBox(width: 18),
                Expanded(
                  child: Wheel(
                    controller: mc,
                    count: 60,
                    initial: m,
                    loop: true,
                    label: (i) => two(i),
                    onChanged: (i) => setState(() => m = i),
                  ),
                ),
                const SizedBox(width: 18),
                Expanded(
                  child: Wheel(
                    controller: sc,
                    count: 60,
                    initial: s,
                    loop: true,
                    label: (i) => two(i),
                    onChanged: (i) => setState(() => s = i),
                  ),
                ),
              ],
            ),
          ),
          Row(
            children: [
              for (final l in [tr('hours'), tr('min'), tr('sec')])
                Expanded(
                  child: Center(
                    child:
                        Text(l, style: TextStyle(color: p.muted, fontSize: 13)),
                  ),
                ),
            ],
          ),
          const SizedBox(height: 16),
          PrimaryButton(
            label: tr('Select'),
            onTap: () => Navigator.pop(context, max(1, cur)),
          ),
        ],
      ),
    );
  }
}

// ----------------------------------------------------------- color dialog
Future<int?> showColorDialog(BuildContext context, int color) {
  return showAppDialog<int>(context, (ctx) => _ColorDialog(color: color));
}

class _ColorDialog extends StatefulWidget {
  final int color;
  const _ColorDialog({required this.color});
  @override
  State<_ColorDialog> createState() => _ColorDialogState();
}

class _ColorDialogState extends State<_ColorDialog> {
  late double hue = HSVColor.fromColor(Color(widget.color)).hue;
  late double val =
      HSVColor.fromColor(Color(widget.color)).value.clamp(0.25, 1.0);
  late int selected = widget.color;

  Color get custom => HSVColor.fromAHSV(1, hue, 0.85, val).toColor();

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return DialogCard(
      padding: const EdgeInsets.fromLTRB(22, 26, 22, 22),
      child: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(tr('Select color'),
                style: TextStyle(
                    color: p.text, fontSize: 26, fontWeight: FontWeight.w600)),
            const SizedBox(height: 18),
            GridView.count(
              crossAxisCount: 6,
              shrinkWrap: true,
              physics: const NeverScrollableScrollPhysics(),
              mainAxisSpacing: 10,
              crossAxisSpacing: 10,
              children: [
                for (var i = 0; i < kHabitColors.length; i++)
                  Entrance(
                    delayMs: 15 * i,
                    scale: true,
                    durationMs: 420,
                    child: Bouncy(
                      onTap: () => Navigator.pop(context, kHabitColors[i]),
                      child: AnimatedContainer(
                        duration: const Duration(milliseconds: 250),
                        decoration: BoxDecoration(
                          color: Color(kHabitColors[i]),
                          borderRadius: BorderRadius.circular(14),
                          boxShadow: selected == kHabitColors[i]
                              ? [
                                  BoxShadow(
                                      color: Color(kHabitColors[i])
                                          .withValues(alpha: 0.6),
                                      blurRadius: 12)
                                ]
                              : null,
                        ),
                        child: AnimatedScale(
                          scale: selected == kHabitColors[i] ? 1 : 0,
                          duration: const Duration(milliseconds: 400),
                          curve: Curves.elasticOut,
                          child: Icon(Icons.check_rounded,
                              color: onColor(Color(kHabitColors[i])), size: 28),
                        ),
                      ),
                    ),
                  ),
              ],
            ),
            const SizedBox(height: 26),
            Text(tr('Custom color'),
                style: TextStyle(
                    color: p.text, fontSize: 26, fontWeight: FontWeight.w600)),
            const SizedBox(height: 12),
            AspectRatio(
              aspectRatio: 1,
              child: LayoutBuilder(builder: (context, c) {
                final size = c.maxWidth;
                const ringW = 14.0;
                final r = size / 2 - ringW;
                final a = hue * pi / 180;
                final thumb =
                    Offset(size / 2 + cos(a) * r, size / 2 + sin(a) * r);
                void update(Offset local) {
                  final d = local - Offset(size / 2, size / 2);
                  var deg = atan2(d.dy, d.dx) * 180 / pi;
                  if (deg < 0) deg += 360;
                  setState(() => hue = deg);
                }

                return GestureDetector(
                  onPanStart: (d) => update(d.localPosition),
                  onPanUpdate: (d) => update(d.localPosition),
                  onTapDown: (d) => update(d.localPosition),
                  child: Stack(
                    children: [
                      Positioned.fill(
                        child: CustomPaint(painter: _HueRingPainter(ringW)),
                      ),
                      Positioned(
                        left: thumb.dx - 24,
                        top: thumb.dy - 24,
                        child: Container(
                          width: 48,
                          height: 48,
                          decoration: BoxDecoration(
                            color: custom,
                            shape: BoxShape.circle,
                            border: Border.all(
                                color: const Color(0xFF8A8F99), width: 4),
                            boxShadow: [
                              BoxShadow(
                                  color: custom.withValues(alpha: 0.6),
                                  blurRadius: 14)
                            ],
                          ),
                        ),
                      ),
                      Center(
                        child: Column(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            AnimatedContainer(
                              duration: const Duration(milliseconds: 150),
                              width: size * 0.26,
                              height: size * 0.26,
                              decoration: BoxDecoration(
                                color: custom,
                                shape: BoxShape.circle,
                                boxShadow: [
                                  BoxShadow(
                                      color: custom.withValues(alpha: 0.5),
                                      blurRadius: 30,
                                      spreadRadius: 4)
                                ],
                              ),
                              child: Icon(Icons.palette_rounded,
                                  color: onColor(custom), size: 34),
                            ),
                            const SizedBox(height: 18),
                            SizedBox(
                              width: size * 0.5,
                              child: SliderTheme(
                                data: SliderThemeData(
                                  trackHeight: 14,
                                  activeTrackColor: custom,
                                  inactiveTrackColor:
                                      custom.withValues(alpha: 0.25),
                                  thumbColor: custom,
                                  overlayColor: custom.withValues(alpha: 0.2),
                                ),
                                child: Slider(
                                  value: val,
                                  min: 0.25,
                                  max: 1,
                                  onChanged: (v) => setState(() => val = v),
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                );
              }),
            ),
            const SizedBox(height: 12),
            PrimaryButton(
              label: tr('Select custom color'),
              color: custom,
              onTap: () => Navigator.pop(context, custom.toARGB32()),
            ),
          ],
        ),
      ),
    );
  }
}

class _HueRingPainter extends CustomPainter {
  final double w;
  _HueRingPainter(this.w);
  @override
  void paint(Canvas canvas, Size size) {
    final rect = Rect.fromCircle(
        center: size.center(Offset.zero), radius: size.width / 2 - w);
    final colors = [
      for (var i = 0; i <= 12; i++)
        HSVColor.fromAHSV(1, (i * 30) % 360, 0.9, 0.85).toColor()
    ];
    canvas.drawCircle(
      rect.center,
      rect.width / 2,
      Paint()
        ..shader = SweepGradient(colors: colors).createShader(rect)
        ..style = PaintingStyle.stroke
        ..strokeWidth = w,
    );
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

// ----------------------------------------------------------- emoji dialog
const kEmojis = [
  '📚', '💧', '🏃', '💪', '🧘', '🛌', '🍎', '🥗', '🚭', '🍺', //
  '📵', '🎮', '💊', '🦷', '🧠', '✍️', '🎸', '🎨', '💻', '🌅', //
  '🚶', '🚴', '🏊', '🧹', '💰', '🙏', '❤️', '😊', '☕', '🌱', //
  '📖', '🎯', '⏰', '🔥', '⭐', '🏋️', '🍫', '🧴', '👨‍👩‍👧', '📞', //
];

Future<String?> showEmojiDialog(BuildContext context, String emoji) {
  final ctl = TextEditingController(text: emoji);
  return showAppDialog<String>(context, (ctx) {
    final p = Pal.of(ctx);
    return DialogCard(
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(tr('Enter emoji'),
              style: TextStyle(
                  color: p.text, fontSize: 26, fontWeight: FontWeight.w600)),
          const SizedBox(height: 16),
          Container(
            height: 64,
            decoration: BoxDecoration(
              color: p.dark ? const Color(0xFF02030A) : p.card2,
              borderRadius: BorderRadius.circular(16),
              border: Border.all(color: kAccent, width: 1.4),
            ),
            alignment: Alignment.center,
            child: TextField(
              controller: ctl,
              autofocus: false,
              textAlign: TextAlign.center,
              style: const TextStyle(fontSize: 30),
              cursorColor: kAccent,
              decoration: const InputDecoration(border: InputBorder.none),
              onChanged: (s) {
                final ch = s.characters;
                if (ch.length > 1) {
                  ctl.text = ch.last;
                  ctl.selection =
                      TextSelection.collapsed(offset: ctl.text.length);
                }
              },
            ),
          ),
          const SizedBox(height: 14),
          SizedBox(
            height: 190,
            child: GridView.count(
              crossAxisCount: 6,
              mainAxisSpacing: 6,
              crossAxisSpacing: 6,
              children: [
                for (var i = 0; i < kEmojis.length; i++)
                  Entrance(
                    delayMs: 10 * i,
                    scale: true,
                    durationMs: 380,
                    child: Bouncy(
                      onTap: () => Navigator.pop(ctx, kEmojis[i]),
                      child: Container(
                        decoration: BoxDecoration(
                          color: p.card2,
                          borderRadius: BorderRadius.circular(12),
                        ),
                        alignment: Alignment.center,
                        child: Text(kEmojis[i],
                            style: const TextStyle(fontSize: 24)),
                      ),
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(height: 14),
          Row(
            children: [
              Expanded(
                child: TileButton(
                  height: 58,
                  color: p.card2,
                  onTap: () => Navigator.pop(ctx, ''),
                  child: Text(tr('Remove'),
                      style: TextStyle(
                          color: p.text,
                          fontSize: 17,
                          fontWeight: FontWeight.w600)),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                flex: 2,
                child: PrimaryButton(
                  height: 58,
                  label: tr('Set emoji'),
                  onTap: () => Navigator.pop(ctx, ctl.text.trim()),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  });
}

// --------------------------------------------------------- option sheet
class SheetOption<T> {
  final T value;
  final String label;
  final String? subtitle;
  final IconData? icon;
  final Color? color;
  const SheetOption(this.value, this.label,
      {this.subtitle, this.icon, this.color});
}

Future<T?> showOptionsSheet<T>(BuildContext context,
    {required String title,
    required List<SheetOption<T>> options,
    T? selected}) {
  return showAppSheet<T>(context, (ctx) {
    final p = Pal.of(ctx);
    return SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(22, 0, 22, 18),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const SheetHandle(),
            Center(
              child: Text(title,
                  style: TextStyle(
                      color: p.text,
                      fontSize: 30,
                      fontWeight: FontWeight.w600)),
            ),
            const SizedBox(height: 18),
            Flexible(
              child: SingleChildScrollView(
                child: Column(
                  children: [
                    for (var i = 0; i < options.length; i++)
                      Entrance(
                        delayMs: 40 * i,
                        child: Padding(
                          padding: const EdgeInsets.only(bottom: 12),
                          child: Bouncy(
                            scale: 0.97,
                            onTap: () => Navigator.pop(ctx, options[i].value),
                            child: AnimatedContainer(
                              duration: const Duration(milliseconds: 250),
                              padding: const EdgeInsets.symmetric(
                                  horizontal: 22, vertical: 20),
                              decoration: BoxDecoration(
                                color: p.card,
                                borderRadius: BorderRadius.circular(24),
                                border: Border.all(
                                  color: selected == options[i].value
                                      ? kAccent
                                      : Colors.transparent,
                                  width: 1.6,
                                ),
                              ),
                              child: Row(
                                children: [
                                  if (options[i].icon != null) ...[
                                    Icon(options[i].icon,
                                        color: options[i].color ?? p.text),
                                    const SizedBox(width: 14),
                                  ],
                                  Expanded(
                                    child: Column(
                                      crossAxisAlignment:
                                          CrossAxisAlignment.start,
                                      children: [
                                        Text(options[i].label,
                                            style: TextStyle(
                                                color:
                                                    options[i].color ?? p.text,
                                                fontSize: 20,
                                                fontWeight: FontWeight.w600)),
                                        if (options[i].subtitle != null)
                                          Text(options[i].subtitle!,
                                              style: TextStyle(
                                                  color: p.muted,
                                                  fontSize: 13)),
                                      ],
                                    ),
                                  ),
                                  if (selected == options[i].value)
                                    Icon(Icons.check_circle_rounded,
                                        color: kAccent),
                                ],
                              ),
                            ),
                          ),
                        ),
                      ),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  });
}

// ------------------------------------------------------- date/time pickers
Widget _pickerTheme(BuildContext context, Widget? child) {
  final p = Pal.of(context);
  return Theme(
    data: Theme.of(context).copyWith(
      colorScheme: Theme.of(context).colorScheme.copyWith(
            primary: kAccent,
            onPrimary: Colors.black,
            surface: p.dark ? const Color(0xFF0C1118) : Colors.white,
            onSurface: p.text,
          ),
      datePickerTheme: DatePickerThemeData(
        backgroundColor: p.dark ? const Color(0xFF0C1118) : Colors.white,
        surfaceTintColor: Colors.transparent,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(28)),
      ),
      timePickerTheme: TimePickerThemeData(
        backgroundColor: p.dark ? const Color(0xFF0C1118) : Colors.white,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(28)),
      ),
      textButtonTheme: TextButtonThemeData(
        style: TextButton.styleFrom(
            foregroundColor: kAccent,
            textStyle: const TextStyle(
                fontFamily: 'Poppins',
                fontFamilyFallback: kFontFallback,
                fontWeight: FontWeight.w700,
                fontSize: 16)),
      ),
    ),
    child: child!,
  );
}

Future<DateTime?> pickDate(BuildContext context, DateTime initial,
    {DateTime? first, DateTime? last}) {
  return showDatePicker(
    context: context,
    initialDate: initial,
    firstDate: first ?? DateTime(2000),
    lastDate: last ?? DateTime(2100),
    builder: _pickerTheme,
  );
}

Future<TimeOfDay?> pickTime(BuildContext context, TimeOfDay initial) {
  return showTimePicker(
    context: context,
    initialTime: initial,
    builder: (ctx, child) => MediaQuery(
      data: MediaQuery.of(ctx).copyWith(alwaysUse24HourFormat: true),
      child: _pickerTheme(ctx, child),
    ),
  );
}

// ---------------------------------------------------------- value dialog
/// Lets the user type an exact value for a day (amount or time habits).
Future<int?> showValueDialog(BuildContext context, Habit h, int current) {
  if (h.effTrack == TrackType.time) {
    return showTimeSheet(context, current <= 0 ? 60 : current);
  }
  final ctl = TextEditingController(text: '$current');
  return showAppDialog<int>(context, (ctx) {
    final p = Pal.of(ctx);
    final c = Color(h.color);
    return DialogCard(
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(h.name,
              style: TextStyle(
                  color: p.text, fontSize: 22, fontWeight: FontWeight.w700)),
          const SizedBox(height: 16),
          Container(
            height: 76,
            decoration: BoxDecoration(
              color: p.card2,
              borderRadius: BorderRadius.circular(18),
              border: Border.all(color: c, width: 1.5),
            ),
            alignment: Alignment.center,
            child: TextField(
              controller: ctl,
              autofocus: true,
              keyboardType: TextInputType.number,
              textAlign: TextAlign.center,
              inputFormatters: [FilteringTextInputFormatter.digitsOnly],
              style: TextStyle(
                  color: p.text, fontSize: 36, fontWeight: FontWeight.w600),
              decoration: InputDecoration(
                border: InputBorder.none,
                suffixText: h.unit.isEmpty ? tr('times') : h.unit,
                suffixStyle: TextStyle(color: p.muted, fontSize: 16),
              ),
            ),
          ),
          const SizedBox(height: 18),
          PrimaryButton(
            label: tr('Save'),
            color: c,
            onTap: () => Navigator.pop(ctx, int.tryParse(ctl.text) ?? 0),
          ),
        ],
      ),
    );
  });
}
