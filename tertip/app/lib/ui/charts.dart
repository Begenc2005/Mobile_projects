import 'dart:math';

import 'package:flutter/material.dart';

import '../core/dates.dart';
import '../core/l10n.dart';
import 'common.dart';
import 'theme.dart';

/// Plays a 0→1 animation once when first built (and again when [trigger] changes).
class Grow extends StatelessWidget {
  final Object? trigger;
  final int ms;
  final Widget Function(BuildContext, double) builder;
  const Grow({super.key, this.trigger, this.ms = 1100, required this.builder});

  @override
  Widget build(BuildContext context) {
    return TweenAnimationBuilder<double>(
      key: ValueKey(trigger),
      tween: Tween(begin: 0, end: 1),
      duration: Duration(milliseconds: ms),
      curve: Curves.easeOutCubic,
      builder: (c, v, _) => builder(c, v),
    );
  }
}

// ------------------------------------------------------------------ laurel
class LaurelStat extends StatelessWidget {
  final String label;
  final int value;
  final Color color;
  const LaurelStat(
      {super.key,
      required this.label,
      required this.value,
      required this.color});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Column(
      children: [
        Text(label,
            style: TextStyle(
                color: p.text, fontSize: 14, fontWeight: FontWeight.w700)),
        const SizedBox(height: 10),
        SizedBox(
          width: 150,
          height: 92,
          child: Grow(
            ms: 1400,
            builder: (_, t) => CustomPaint(
              painter: _LaurelPainter(color, t),
              child: Center(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    CountUp(
                      value: value,
                      style: TextStyle(
                          color: color,
                          fontSize: 34,
                          height: 1.05,
                          fontWeight: FontWeight.w800),
                    ),
                    Text(daysWord(value),
                        style: TextStyle(
                            color: p.text,
                            fontSize: 13,
                            fontWeight: FontWeight.w700)),
                  ],
                ),
              ),
            ),
          ),
        ),
      ],
    );
  }
}

class _LaurelPainter extends CustomPainter {
  final Color color;
  final double t;
  _LaurelPainter(this.color, this.t);

  @override
  void paint(Canvas canvas, Size size) {
    final leafPaint = Paint()..color = color;
    final stem = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.4
      ..strokeCap = StrokeCap.round;
    final c = Offset(size.width / 2, size.height * 0.5);
    final rx = size.width * 0.42, ry = size.height * 0.47;
    const a0 = 100 * pi / 180, a1 = 245 * pi / 180;
    Offset at(double a) => c + Offset(cos(a) * rx, sin(a) * ry);
    for (final mirror in [false, true]) {
      canvas.save();
      if (mirror) {
        canvas.translate(size.width, 0);
        canvas.scale(-1, 1);
      }
      final end = a0 + (a1 - a0) * t;
      final path = Path()..moveTo(at(a0).dx, at(a0).dy);
      for (var i = 1; i <= 24; i++) {
        final pt = at(a0 + (end - a0) * i / 24);
        path.lineTo(pt.dx, pt.dy);
      }
      canvas.drawPath(path, stem);
      const leaves = 7;
      for (var i = 0; i < leaves; i++) {
        final f = (i + 0.7) / leaves;
        final a = a0 + (a1 - a0) * f;
        if (a > end) break;
        final pt = at(a);
        final tangent = Offset(-sin(a) * rx, cos(a) * ry);
        final theta = atan2(tangent.dy, tangent.dx) + pi / 2;
        final s = 1.05 - i * 0.05;
        for (final side in [-1.0, 1.0]) {
          canvas.save();
          canvas.translate(pt.dx, pt.dy);
          canvas.rotate(theta + side * 0.7);
          canvas.scale(s, s);
          final leaf = Path()
            ..moveTo(0, 0)
            ..quadraticBezierTo(5.5, -7, 0, -15)
            ..quadraticBezierTo(-5.5, -7, 0, 0);
          canvas.drawPath(leaf, leafPaint);
          canvas.restore();
        }
      }
      // top leaf
      if (t > 0.95) {
        final pt = at(a1);
        canvas.save();
        canvas.translate(pt.dx, pt.dy);
        canvas.rotate(atan2(cos(a1) * ry, -sin(a1) * rx) + pi / 2);
        final leaf = Path()
          ..moveTo(0, 0)
          ..quadraticBezierTo(5, -7, 0, -14)
          ..quadraticBezierTo(-5, -7, 0, 0);
        canvas.drawPath(leaf, leafPaint);
        canvas.restore();
      }
      canvas.restore();
    }
  }

  @override
  bool shouldRepaint(covariant _LaurelPainter old) =>
      old.t != t || old.color != color;
}

// ------------------------------------------------------------ progress row
class ProgressLine extends StatelessWidget {
  final String label;
  final double value;
  final Color color;
  const ProgressLine(
      {super.key,
      required this.label,
      required this.value,
      required this.color});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 7),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(label,
                    style: TextStyle(
                        color: p.muted,
                        fontSize: 13,
                        fontWeight: FontWeight.w600)),
              ),
              CountUp(
                  value: value * 100,
                  suffix: '%',
                  style: TextStyle(
                      color: color, fontSize: 14, fontWeight: FontWeight.w800)),
            ],
          ),
          const SizedBox(height: 6),
          ClipRRect(
            borderRadius: BorderRadius.circular(8),
            child: Container(
              height: 9,
              color: color.withValues(alpha: 0.15),
              child: Grow(
                trigger: value,
                builder: (_, t) => FractionallySizedBox(
                  alignment: Alignment.centerLeft,
                  widthFactor: (value * t).clamp(0.0, 1.0),
                  child: Container(
                    decoration: BoxDecoration(
                      gradient: LinearGradient(
                          colors: [shade(color, -0.08), shade(color, 0.08)]),
                      borderRadius: BorderRadius.circular(8),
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

// -------------------------------------------------------------- line chart
class LineChart extends StatelessWidget {
  final List<double> values; // 0..1
  final Color color;
  final List<String> yLabels; // top -> bottom
  final List<String> xLabels;
  final double height;
  const LineChart({
    super.key,
    required this.values,
    required this.color,
    this.yLabels = const [],
    this.xLabels = const [],
    this.height = 190,
  });

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final labelStyle =
        TextStyle(color: p.muted, fontSize: 11, fontWeight: FontWeight.w600);
    return SizedBox(
      height: height,
      child: Column(
        children: [
          Expanded(
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                if (yLabels.isNotEmpty)
                  Padding(
                    padding: const EdgeInsets.only(right: 8),
                    child: Column(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: yLabels
                          .map((e) => Text(e, style: labelStyle))
                          .toList(),
                    ),
                  ),
                Expanded(
                  child: Grow(
                    trigger: values.length,
                    ms: 1500,
                    builder: (_, t) => CustomPaint(
                      painter: _LinePainter(values, color, t, p.divider),
                    ),
                  ),
                ),
              ],
            ),
          ),
          if (xLabels.isNotEmpty) ...[
            const SizedBox(height: 6),
            Padding(
              padding: EdgeInsets.only(left: yLabels.isEmpty ? 0 : 52),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children:
                    xLabels.map((e) => Text(e, style: labelStyle)).toList(),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _LinePainter extends CustomPainter {
  final List<double> v;
  final Color color;
  final double t;
  final Color grid;
  _LinePainter(this.v, this.color, this.t, this.grid);

  @override
  void paint(Canvas canvas, Size size) {
    final gp = Paint()
      ..color = grid
      ..strokeWidth = 1;
    for (var i = 0; i < 3; i++) {
      final y = size.height * (i / 2);
      _dash(canvas, Offset(0, y), Offset(size.width, y), gp);
    }
    if (v.length < 2) return;
    final pts = <Offset>[];
    for (var i = 0; i < v.length; i++) {
      final x = size.width * i / (v.length - 1);
      final y = size.height - 4 - (size.height - 8) * v[i].clamp(0.0, 1.0);
      pts.add(Offset(x, y));
    }
    final path = Path()..moveTo(pts.first.dx, pts.first.dy);
    for (var i = 1; i < pts.length; i++) {
      final a = pts[i - 1], b = pts[i];
      final mx = (a.dx + b.dx) / 2;
      path.cubicTo(mx, a.dy, mx, b.dy, b.dx, b.dy);
    }
    canvas.save();
    canvas.clipRect(Rect.fromLTWH(0, -10, size.width * t, size.height + 20));
    final fill = Path.from(path)
      ..lineTo(size.width, size.height)
      ..lineTo(0, size.height)
      ..close();
    canvas.drawPath(
      fill,
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [color.withValues(alpha: 0.38), color.withValues(alpha: 0.0)],
        ).createShader(Offset.zero & size),
    );
    canvas.drawPath(
      path,
      Paint()
        ..color = color
        ..style = PaintingStyle.stroke
        ..strokeWidth = 3
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round,
    );
    canvas.restore();
    // glowing head
    final idx = ((pts.length - 1) * t).round().clamp(0, pts.length - 1);
    final head = pts[idx];
    canvas.drawCircle(head, 9, Paint()..color = color.withValues(alpha: 0.25));
    canvas.drawCircle(head, 5, Paint()..color = color);
  }

  void _dash(Canvas c, Offset a, Offset b, Paint p) {
    const d = 5.0, g = 5.0;
    var x = a.dx;
    while (x < b.dx) {
      c.drawLine(Offset(x, a.dy), Offset(min(x + d, b.dx), a.dy), p);
      x += d + g;
    }
  }

  @override
  bool shouldRepaint(covariant _LinePainter old) =>
      old.t != t || old.v != v || old.color != color;
}

// --------------------------------------------------------- weekday bars
class WeekdayBars extends StatelessWidget {
  final List<double> values; // index 0 = Monday
  final Color color;
  const WeekdayBars({super.key, required this.values, required this.color});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final order = D.weekOrder();
    return SizedBox(
      height: 170,
      child: Grow(
        trigger: values.join(','),
        builder: (_, t) => Row(
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            for (var k = 0; k < 7; k++)
              Expanded(
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.end,
                  children: [
                    Expanded(
                      child: Container(
                        width: 22,
                        decoration: BoxDecoration(
                          color: color.withValues(alpha: 0.16),
                          borderRadius: BorderRadius.circular(12),
                        ),
                        alignment: Alignment.bottomCenter,
                        child: FractionallySizedBox(
                          heightFactor: max(
                              0.06,
                              values[order[k] - 1] *
                                  Curves.easeOutBack.transform(
                                      ((t * 1.4) - k * 0.06).clamp(0.0, 1.0))),
                          child: Container(
                            decoration: BoxDecoration(
                              gradient: LinearGradient(
                                begin: Alignment.bottomCenter,
                                end: Alignment.topCenter,
                                colors: [color, shade(color, 0.12)],
                              ),
                              borderRadius: BorderRadius.circular(12),
                              boxShadow: [
                                BoxShadow(
                                    color: color.withValues(alpha: 0.35),
                                    blurRadius: 10)
                              ],
                            ),
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(height: 10),
                    Text(wdShort(order[k]),
                        style: TextStyle(
                            color: p.muted,
                            fontSize: 12,
                            fontWeight: FontWeight.w600)),
                  ],
                ),
              ),
          ],
        ),
      ),
    );
  }
}

// --------------------------------------------------------------- bar chart
class BarChart extends StatelessWidget {
  final List<double> values;
  final List<String> labels;
  final Color color;
  final double? target;
  final String Function(double) fmt;
  final double height;
  final bool integer;
  const BarChart({
    super.key,
    required this.values,
    required this.labels,
    required this.color,
    required this.fmt,
    this.target,
    this.height = 210,
    this.integer = true,
  });

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    var maxV = values.isEmpty ? 1.0 : values.reduce(max);
    if (target != null) maxV = max(maxV, target!);
    if (maxV <= 0) maxV = 1;
    if (integer) maxV = ((maxV / 4).ceil() * 4).toDouble();
    final style =
        TextStyle(color: p.muted, fontSize: 10.5, fontWeight: FontWeight.w600);
    final dense = values.length > 12;
    return SizedBox(
      height: height,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Expanded(
            child: Column(
              children: [
                Expanded(
                  child: LayoutBuilder(builder: (context, c) {
                    return Stack(
                      children: [
                        if (target != null)
                          Positioned(
                            left: 0,
                            right: 0,
                            bottom: c.maxHeight * (target! / maxV),
                            child: CustomPaint(
                              size: Size(c.maxWidth, 1),
                              painter: _DashPainter(const Color(0xFFE5B83A)
                                  .withValues(alpha: 0.7)),
                            ),
                          ),
                        Grow(
                          trigger: values.join(','),
                          builder: (_, t) => Row(
                            crossAxisAlignment: CrossAxisAlignment.end,
                            children: [
                              for (var i = 0; i < values.length; i++)
                                Expanded(
                                  child: Center(
                                    child: Container(
                                      width: dense ? 5 : 8,
                                      height: max(
                                          values[i] > 0 ? 6.0 : 2.0,
                                          c.maxHeight *
                                              (values[i] / maxV) *
                                              Curves.easeOutCubic.transform(
                                                  ((t * 1.3) - i * 0.02)
                                                      .clamp(0.0, 1.0))),
                                      decoration: BoxDecoration(
                                        color: values[i] > 0
                                            ? color
                                            : p.faint.withValues(alpha: 0.4),
                                        borderRadius: BorderRadius.circular(6),
                                      ),
                                    ),
                                  ),
                                ),
                            ],
                          ),
                        ),
                      ],
                    );
                  }),
                ),
                const SizedBox(height: 8),
                Row(
                  children: [
                    for (var i = 0; i < labels.length; i++)
                      Expanded(
                        child: Text(
                          labels[i],
                          textAlign: TextAlign.center,
                          maxLines: 1,
                          overflow: TextOverflow.visible,
                          softWrap: false,
                          style: style,
                        ),
                      ),
                  ],
                ),
              ],
            ),
          ),
          const SizedBox(width: 8),
          Padding(
            padding: const EdgeInsets.only(bottom: 22),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              crossAxisAlignment: CrossAxisAlignment.end,
              children: [
                for (var i = 4; i >= 0; i--)
                  Text(fmt(maxV * i / 4), style: style),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _DashPainter extends CustomPainter {
  final Color color;
  _DashPainter(this.color);
  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..color = color
      ..strokeWidth = 1.4;
    var x = 0.0;
    while (x < size.width) {
      canvas.drawLine(Offset(x, 0), Offset(x + 6, 0), p);
      x += 11;
    }
  }

  @override
  bool shouldRepaint(covariant _DashPainter oldDelegate) => false;
}

// ----------------------------------------------------------------- heatmap
class Heatmap extends StatelessWidget {
  final int year;
  final double? Function(DateTime) ratio;
  final Color color;
  const Heatmap(
      {super.key,
      required this.year,
      required this.ratio,
      required this.color});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final first = D.weekStart(DateTime(year, 1, 1));
    final last = DateTime(year, 12, 31);
    final weeks = (D.between(first, last) ~/ 7) + 1;
    const cell = 13.0, gap = 3.0;
    final today = D.today();
    final cols = <Widget>[];
    int? lastMonth;
    final monthLabels = <Widget>[];
    for (var w = 0; w < weeks; w++) {
      final weekFirst = D.add(first, w * 7);
      final cells = <Widget>[];
      for (var r = 0; r < 7; r++) {
        final d = D.add(weekFirst, r);
        Color c;
        if (d.year != year || d.isAfter(today)) {
          c = p.card2.withValues(alpha: d.year != year ? 0 : 0.6);
        } else {
          final v = ratio(d);
          c = v == null || v <= 0
              ? p.card2
              : Color.lerp(color.withValues(alpha: 0.25), color, v)!;
        }
        cells.add(Container(
          width: cell,
          height: cell,
          margin: const EdgeInsets.all(gap / 2),
          decoration: BoxDecoration(
            color: c,
            borderRadius: BorderRadius.circular(3.5),
            border:
                D.same(d, today) ? Border.all(color: p.text, width: 1.4) : null,
          ),
        ));
      }
      final m = D.add(weekFirst, 6).month;
      final yy = D.add(weekFirst, 6).year;
      if (m != lastMonth && yy == year) {
        monthLabels.add(SizedBox(
          width: cell + gap,
          child: OverflowBox(
            maxWidth: 60,
            alignment: Alignment.centerLeft,
            child: Text(monthShort(m),
                style: TextStyle(
                    color: p.muted,
                    fontSize: 10.5,
                    fontWeight: FontWeight.w600)),
          ),
        ));
        lastMonth = m;
      } else {
        monthLabels.add(const SizedBox(width: cell + gap));
      }
      cols.add(Entrance(
          delayMs: w * 8,
          dy: 0,
          dx: 0,
          durationMs: 300,
          child: Column(children: cells)));
    }
    final ctrl = ScrollController(
        initialScrollOffset: year == today.year
            ? max(0, (D.between(first, today) ~/ 7) * (cell + gap) - 200)
            : 0);
    return SingleChildScrollView(
      controller: ctrl,
      scrollDirection: Axis.horizontal,
      physics: const BouncingScrollPhysics(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(height: 16, child: Row(children: monthLabels)),
          const SizedBox(height: 4),
          Row(children: cols),
        ],
      ),
    );
  }
}

// ------------------------------------------------------------ month grid
class MonthGrid extends StatelessWidget {
  final DateTime month;
  final Widget Function(DateTime day) cell;
  final double rowHeight;
  const MonthGrid(
      {super.key,
      required this.month,
      required this.cell,
      this.rowHeight = 52});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final first = DateTime(month.year, month.month, 1);
    final start = D.weekStart(first);
    final days = D.daysInMonth(month.year, month.month);
    final lead = D.between(start, first);
    final rows = ((lead + days) / 7).ceil();
    final order = D.weekOrder();
    return Column(
      children: [
        Row(
          children: [
            for (final w in order)
              Expanded(
                child: Center(
                  child: Text(wdLetter(w),
                      style: TextStyle(
                          color: p.muted,
                          fontSize: 14,
                          fontWeight: FontWeight.w600)),
                ),
              ),
          ],
        ),
        const SizedBox(height: 8),
        for (var r = 0; r < rows; r++)
          SizedBox(
            height: rowHeight,
            child: Row(
              children: [
                for (var c = 0; c < 7; c++)
                  Expanded(
                    child: Builder(builder: (_) {
                      final d = D.add(start, r * 7 + c);
                      if (d.month != month.month) return const SizedBox();
                      return cell(d);
                    }),
                  ),
              ],
            ),
          ),
      ],
    );
  }
}

/// Ring progress painter used around day bubbles.
class RingPainter extends CustomPainter {
  final double value;
  final Color color;
  final Color track;
  final double width;
  RingPainter(this.value, this.color, this.track, {this.width = 3});

  @override
  void paint(Canvas canvas, Size size) {
    final r = Rect.fromLTWH(
        width / 2, width / 2, size.width - width, size.height - width);
    if (track.a > 0) {
      canvas.drawArc(
          r,
          0,
          2 * pi,
          false,
          Paint()
            ..color = track
            ..style = PaintingStyle.stroke
            ..strokeWidth = width);
    }
    if (value <= 0) return;
    canvas.drawArc(
        r,
        -pi / 2,
        2 * pi * value.clamp(0.0, 1.0),
        false,
        Paint()
          ..color = color
          ..style = PaintingStyle.stroke
          ..strokeCap = StrokeCap.round
          ..strokeWidth = width);
  }

  @override
  bool shouldRepaint(covariant RingPainter old) =>
      old.value != value || old.color != color || old.track != track;
}
