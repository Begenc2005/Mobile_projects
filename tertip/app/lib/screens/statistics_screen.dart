import 'package:flutter/material.dart';

import '../core/dates.dart';
import '../core/l10n.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../ui/charts.dart';
import '../ui/common.dart';
import '../ui/pickers.dart';
import '../ui/theme.dart';
import 'habit_card.dart';
import 'habit_detail.dart';

enum _Period { week, month, year, all }

class StatisticsScreen extends StatefulWidget {
  const StatisticsScreen({super.key});
  @override
  State<StatisticsScreen> createState() => _StatisticsScreenState();
}

class _StatisticsScreenState extends State<StatisticsScreen> {
  _Period period = _Period.week;
  int year = DateTime.now().year;

  String _periodLabel(_Period p) => switch (p) {
        _Period.week => tr('This Week'),
        _Period.month => tr('This Month'),
        _Period.year => tr('This Year'),
        _Period.all => tr('All Time'),
      };

  (DateTime, DateTime) _range(AppStore s) {
    final t = D.today();
    return switch (period) {
      _Period.week => (D.weekStart(t), D.add(D.weekStart(t), 6)),
      _Period.month => (
          D.monthStart(t),
          DateTime(t.year, t.month, D.daysInMonth(t.year, t.month))
        ),
      _Period.year => (DateTime(t.year, 1, 1), DateTime(t.year, 12, 31)),
      _Period.all => (s.firstDay, t),
    };
  }

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final today = D.today();
    final (from, to) = _range(s);
    final habits = s.active;

    var completions = 0, fails = 0;
    for (final h in habits) {
      final (ok, bad) =
          s.tally(h, from.isBefore(h.start) ? D.only(h.start) : from, to);
      completions += ok;
      fails += bad;
    }
    final unfinished = s
        .habitsFor(today)
        .where((h) => s.status(h, today) == DayStatus.pending)
        .length;
    final rate =
        completions + fails == 0 ? 0.0 : completions / (completions + fails);

    // Buckets for charts
    final buckets = <(DateTime, DateTime, String)>[];
    if (period == _Period.week) {
      for (var i = 0; i < 7; i++) {
        final d = D.add(from, i);
        buckets.add((d, d, wdShort(d.weekday)));
      }
    } else if (period == _Period.month) {
      for (var d = from; !d.isAfter(to); d = D.add(d, 1)) {
        buckets.add((d, d, d.day % 5 == 1 ? '${d.day}' : ''));
      }
    } else if (period == _Period.year) {
      for (var m = 1; m <= 12; m++) {
        final a = DateTime(from.year, m, 1);
        buckets.add((
          a,
          DateTime(from.year, m, D.daysInMonth(from.year, m)),
          monthShort(m).substring(0, 1)
        ));
      }
    } else {
      // last 12 months
      for (var i = 11; i >= 0; i--) {
        final a = DateTime(today.year, today.month - i, 1);
        buckets.add((
          a,
          DateTime(a.year, a.month, D.daysInMonth(a.year, a.month)),
          monthShort(a.month).substring(0, 1)
        ));
      }
    }
    final timeHabits =
        habits.where((h) => !h.isQuit && h.effTrack == TrackType.time).toList();
    final amountHabits = habits
        .where((h) => !h.isQuit && h.effTrack == TrackType.amount)
        .toList();
    List<double> sumFor(List<Habit> hs) => buckets.map((b) {
          var t = 0;
          for (final h in hs) {
            for (final d in D.range(b.$1, b.$2.isAfter(today) ? today : b.$2)) {
              t += s.value(h, d);
            }
          }
          return t.toDouble();
        }).toList();
    final timeVals = sumFor(timeHabits);
    final amountVals = sumFor(amountHabits);
    final completionVals = buckets.map((b) {
      var t = 0;
      for (final h in habits) {
        for (final d in D.range(b.$1, b.$2.isAfter(today) ? today : b.$2)) {
          if (s.status(h, d) == DayStatus.success && !h.isQuit) t++;
        }
      }
      return t.toDouble();
    }).toList();

    // completion trend: last 30 days daily ratio
    final trend = <double>[];
    for (var i = 29; i >= 0; i--) {
      trend.add(s.dayRatio(D.add(today, -i)) ?? 0);
    }

    Widget card(String title, Widget child, {int delay = 0}) => Entrance(
          delayMs: delay,
          child: Container(
            margin: const EdgeInsets.fromLTRB(16, 0, 16, 16),
            padding: const EdgeInsets.all(18),
            decoration: BoxDecoration(
                color: p.card, borderRadius: BorderRadius.circular(28)),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(title,
                    textAlign: TextAlign.center,
                    style: TextStyle(
                        color: p.text,
                        fontSize: 17,
                        fontWeight: FontWeight.w700)),
                const SizedBox(height: 16),
                child,
              ],
            ),
          ),
        );

    Widget number(String label, Widget value) => Expanded(
          child: Column(
            children: [
              value,
              const SizedBox(height: 4),
              Text(label,
                  textAlign: TextAlign.center,
                  style: TextStyle(
                      color: p.muted,
                      fontSize: 12,
                      fontWeight: FontWeight.w600)),
            ],
          ),
        );
    final numStyle = const TextStyle(
        color: kAccent, fontSize: 34, fontWeight: FontWeight.w800);

    return Scaffold(
      backgroundColor: p.scaffold,
      body: SafeArea(
        bottom: false,
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
              child: Row(
                children: [
                  const SizedBox(width: 56),
                  Expanded(
                    child: Text(tr('Statistics'),
                        textAlign: TextAlign.center,
                        style: TextStyle(
                            color: p.text,
                            fontSize: 22,
                            fontWeight: FontWeight.w700)),
                  ),
                  CircleIconButton(
                      icon: Icons.close_rounded,
                      size: 56,
                      onTap: () => Navigator.pop(context)),
                ],
              ),
            ),
            Expanded(
              child: ListView(
                physics: const BouncingScrollPhysics(),
                padding: EdgeInsets.only(
                    bottom: 24 + MediaQuery.of(context).padding.bottom),
                children: [
                  const SizedBox(height: 10),
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceEvenly,
                    children: [
                      LaurelStat(
                          label: tr('Current Streak'),
                          value: s.perfectStreak(),
                          color: kAccent),
                      LaurelStat(
                          label: tr('Best Streak'),
                          value: s.bestPerfectStreak(),
                          color: kAccent),
                    ],
                  ),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(16, 4, 16, 6),
                    child: Text(
                        tr('Streaks count perfect days — all habits done'),
                        textAlign: TextAlign.center,
                        style: TextStyle(color: p.muted, fontSize: 12)),
                  ),
                  Divider(
                      color: p.divider, indent: 24, endIndent: 24, height: 30),
                  Entrance(
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 12),
                      child: Row(
                        children: [
                          number(tr('Completions'),
                              CountUp(value: completions, style: numStyle)),
                          number(tr('Unfinished habits'),
                              CountUp(value: unfinished, style: numStyle)),
                          number(
                              tr('Completion rate'),
                              CountUp(
                                  value: rate * 100,
                                  suffix: '%',
                                  style: numStyle)),
                        ],
                      ),
                    ),
                  ),
                  const SizedBox(height: 18),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
                    child: TileButton(
                      height: 54,
                      color: p.card,
                      onTap: () async {
                        final r = await showOptionsSheet<_Period>(context,
                            title: tr('Period'),
                            selected: period,
                            options: [
                              for (final v in _Period.values)
                                SheetOption(v, _periodLabel(v)),
                            ]);
                        if (r != null) setState(() => period = r);
                      },
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          const Icon(Icons.keyboard_arrow_down_rounded,
                              color: kAccent),
                          const SizedBox(width: 8),
                          Text(_periodLabel(period),
                              style: TextStyle(
                                  color: p.text,
                                  fontSize: 16,
                                  fontWeight: FontWeight.w700)),
                        ],
                      ),
                    ),
                  ),
                  card(
                    tr('Activity per weekday'),
                    WeekdayBars(
                        values: s.weekdayActivity(habits, from, to),
                        color: kAccent),
                    delay: 60,
                  ),
                  card(
                    tr('Completions'),
                    BarChart(
                      values: completionVals,
                      labels: buckets.map((b) => b.$3).toList(),
                      color: kAccent,
                      fmt: (v) => v.round().toString(),
                    ),
                    delay: 100,
                  ),
                  if (timeHabits.isNotEmpty)
                    card(
                      tr('Total time tracked'),
                      BarChart(
                        values: timeVals,
                        labels: buckets.map((b) => b.$3).toList(),
                        color: const Color(0xFF4FC3F7),
                        integer: false,
                        fmt: (v) => fmtHours(v.round()),
                      ),
                      delay: 140,
                    ),
                  if (amountHabits.isNotEmpty)
                    card(
                      tr('Total amount tracked'),
                      BarChart(
                        values: amountVals,
                        labels: buckets.map((b) => b.$3).toList(),
                        color: const Color(0xFFFF6FAE),
                        fmt: (v) => v.round().toString(),
                      ),
                      delay: 180,
                    ),
                  card(
                    tr('Completion trend (30 days)'),
                    LineChart(
                      values: trend,
                      color: kAccent,
                      yLabels: const ['100%', '50%', '0%'],
                      xLabels: [
                        '${D.add(today, -29).day} ${monthShort(D.add(today, -29).month)}',
                        '${D.add(today, -15).day} ${monthShort(D.add(today, -15).month)}',
                        tr('Today'),
                      ],
                    ),
                    delay: 220,
                  ),
                  card(
                    tr('Heatmap'),
                    Column(
                      children: [
                        Row(
                          children: [
                            IconButton(
                                onPressed: () => setState(() => year--),
                                icon: Icon(Icons.chevron_left_rounded,
                                    color: p.text)),
                            Expanded(
                              child: Text('$year',
                                  textAlign: TextAlign.center,
                                  style: TextStyle(
                                      color: p.text,
                                      fontWeight: FontWeight.w700,
                                      fontSize: 16)),
                            ),
                            IconButton(
                                onPressed: () => setState(() => year++),
                                icon: Icon(Icons.chevron_right_rounded,
                                    color: p.text)),
                          ],
                        ),
                        const SizedBox(height: 8),
                        Heatmap(
                          key: ValueKey(year),
                          year: year,
                          color: kAccent,
                          ratio: s.dayRatio,
                        ),
                      ],
                    ),
                    delay: 260,
                  ),
                  if (habits.isNotEmpty)
                    card(
                      tr('Habits overview'),
                      Column(
                        children: [
                          for (final h in habits)
                            _HabitRow(habit: h, from: from, to: to),
                        ],
                      ),
                      delay: 300,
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

class _HabitRow extends StatelessWidget {
  final Habit habit;
  final DateTime from, to;
  const _HabitRow({required this.habit, required this.from, required this.to});

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final c = Color(habit.color);
    final (ok, bad) = s.tally(
        habit, from.isBefore(habit.start) ? D.only(habit.start) : from, to);
    final rate = ok + bad == 0 ? 0.0 : ok / (ok + bad);
    return Bouncy(
      scale: 0.97,
      onTap: () => Navigator.of(context).push(
          fadeRoute(HabitDetailScreen(habitId: habit.id, date: D.today()))),
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 8),
        child: Row(
          children: [
            HabitAvatar(habit: habit, size: 44),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(habit.name,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(
                                color: p.text,
                                fontWeight: FontWeight.w600,
                                fontSize: 15)),
                      ),
                      const Icon(Icons.local_fire_department_rounded,
                          color: kAccent, size: 16),
                      Text(' ${s.currentStreak(habit)}',
                          style: const TextStyle(
                              color: kAccent,
                              fontWeight: FontWeight.w800,
                              fontSize: 13)),
                    ],
                  ),
                  const SizedBox(height: 6),
                  ClipRRect(
                    borderRadius: BorderRadius.circular(6),
                    child: Container(
                      height: 7,
                      color: c.withValues(alpha: 0.15),
                      child: Grow(
                        builder: (_, t) => FractionallySizedBox(
                          alignment: Alignment.centerLeft,
                          widthFactor: rate * t,
                          child: Container(color: c),
                        ),
                      ),
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: 12),
            SizedBox(
              width: 46,
              child: Text('${(rate * 100).round()}%',
                  textAlign: TextAlign.end,
                  style: TextStyle(
                      color: c, fontWeight: FontWeight.w800, fontSize: 14)),
            ),
          ],
        ),
      ),
    );
  }
}
