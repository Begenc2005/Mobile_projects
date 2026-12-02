import 'dart:math';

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
import 'habit_editor.dart';

class HabitDetailScreen extends StatefulWidget {
  final String habitId;
  final DateTime date;
  const HabitDetailScreen(
      {super.key, required this.habitId, required this.date});

  @override
  State<HabitDetailScreen> createState() => _HabitDetailScreenState();
}

class _HabitDetailScreenState extends State<HabitDetailScreen> {
  late DateTime week = D.weekStart(widget.date);
  late DateTime month = D.monthStart(widget.date);
  late int year = widget.date.year;
  int strengthDays = 30;

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final h = s.byId(widget.habitId);
    if (h == null) {
      return Scaffold(backgroundColor: p.scaffold);
    }
    final c = Color(h.color);
    final date = widget.date;
    final cur = s.currentStreak(h);
    final best = s.bestStreak(h);
    final today = D.today();
    final (ok7, bad7) = s.tally(h, D.add(today, -6), today);
    final (okAll, badAll) = s.tally(h, D.only(h.start), today);
    final series = s.strengthSeries(h, strengthDays);

    String statusText() {
      final st = s.status(h, date);
      if (h.isQuit) {
        return s.value(h, date) > 0 ? tr('Unsuccessful') : tr('Successful');
      }
      return switch (st) {
        DayStatus.success => tr('Completed'),
        DayStatus.skipped => tr('Skipped'),
        DayStatus.fail => tr('Missed'),
        DayStatus.future => tr('Upcoming'),
        _ => h.effTrack == TrackType.task
            ? tr('Not completed')
            : HabitCard(habit: h, date: date).subtitle(s),
      };
    }

    Widget section(String title, Widget child,
        {Widget? trailing, int delay = 0}) {
      return Entrance(
        delayMs: delay,
        child: Container(
          margin: const EdgeInsets.fromLTRB(16, 0, 16, 16),
          padding: const EdgeInsets.fromLTRB(18, 18, 18, 18),
          decoration: BoxDecoration(
            color: p.card,
            borderRadius: BorderRadius.circular(28),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(title,
                        textAlign: trailing == null
                            ? TextAlign.center
                            : TextAlign.start,
                        style: TextStyle(
                            color: p.text,
                            fontSize: 17,
                            fontWeight: FontWeight.w700)),
                  ),
                  if (trailing != null) trailing,
                ],
              ),
              const SizedBox(height: 16),
              child,
            ],
          ),
        ),
      );
    }

    // Weekly values chart
    final weekDays = List.generate(7, (i) => D.add(week, i));
    final weekVals = weekDays.map((d) {
      final v = s.value(h, d);
      if (h.isQuit) return v > 0 ? 1.0 : 0.0;
      return v.toDouble();
    }).toList();
    final isTime = !h.isQuit && h.effTrack == TrackType.time;
    String chartTitle = h.isQuit
        ? tr('Slips')
        : switch (h.effTrack) {
            TrackType.time => tr('Total time tracked'),
            TrackType.amount => tr('Total amount tracked'),
            TrackType.task => tr('Completions'),
          };

    return Scaffold(
      backgroundColor: p.scaffold,
      body: CustomScrollView(
        physics: const BouncingScrollPhysics(),
        slivers: [
          SliverToBoxAdapter(
            child: Container(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [p.tint(c, 0.32), p.tint(c, 0.12)],
                ),
              ),
              child: SafeArea(
                bottom: false,
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(16, 8, 16, 26),
                  child: Column(
                    children: [
                      Row(
                        children: [
                          CircleIconButton(
                            icon: Icons.close_rounded,
                            bg: Colors.black.withValues(alpha: 0.18),
                            onTap: () => Navigator.pop(context),
                          ),
                          const Spacer(),
                          CircleIconButton(
                            icon: Icons.edit_rounded,
                            bg: Colors.black.withValues(alpha: 0.18),
                            onTap: () => Navigator.of(context)
                                .push(slideUpRoute(HabitEditor(habit: h))),
                          ),
                          const SizedBox(width: 10),
                          CircleIconButton(
                            icon: Icons.more_vert_rounded,
                            bg: Colors.black.withValues(alpha: 0.18),
                            onTap: () async {
                              await showHabitMenu(context, h, date);
                              if (context.mounted && s.byId(h.id) == null) {
                                Navigator.pop(context);
                              }
                            },
                          ),
                        ],
                      ),
                      const SizedBox(height: 6),
                      Hero(
                        tag: 'avatar_${h.id}',
                        child: HabitAvatar(habit: h, size: 104),
                      ),
                      const SizedBox(height: 14),
                      Text(h.name,
                          textAlign: TextAlign.center,
                          style: TextStyle(
                              color: p.text,
                              fontSize: 28,
                              fontWeight: FontWeight.w700)),
                      const SizedBox(height: 2),
                      AnimatedSwitcher(
                        duration: const Duration(milliseconds: 250),
                        child: Text(
                          '${D.isToday(date) ? tr('Today') : fmtDate(date)} · ${statusText()}',
                          key: ValueKey(statusText()),
                          style: TextStyle(
                              color: p.muted,
                              fontSize: 15,
                              fontWeight: FontWeight.w500),
                        ),
                      ),
                      const SizedBox(height: 16),
                      DefaultTextStyle.merge(
                        style: TextStyle(color: c),
                        child:
                            HabitActionButton(habit: h, date: date, size: 66),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ),
          SliverToBoxAdapter(
            child: Container(
              color: p.scaffold,
              padding: const EdgeInsets.symmetric(vertical: 22),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceEvenly,
                children: [
                  LaurelStat(label: tr('Current Streak'), value: cur, color: c),
                  LaurelStat(label: tr('Best Streak'), value: best, color: c),
                ],
              ),
            ),
          ),
          SliverList(
            delegate: SliverChildListDelegate([
              section(
                tr('Habit strength'),
                Column(
                  children: [
                    ProgressLine(
                        label: tr('Strength'), value: s.strength(h), color: c),
                    ProgressLine(
                        label: tr('Last 7 days'),
                        value: ok7 + bad7 == 0 ? 0 : ok7 / (ok7 + bad7),
                        color: c),
                    ProgressLine(
                        label: tr('All time'),
                        value:
                            okAll + badAll == 0 ? 0 : okAll / (okAll + badAll),
                        color: c),
                    const SizedBox(height: 16),
                    LineChart(
                      key: ValueKey(strengthDays),
                      values: series,
                      color: c,
                      yLabels: [tr('Strong'), tr('Medium'), tr('Weak')],
                      xLabels: [
                        _short(D.add(today, -(strengthDays - 1))),
                        _short(D.add(today, -(strengthDays ~/ 2))),
                        _short(today),
                      ],
                    ),
                    const SizedBox(height: 12),
                    _Segmented(
                      color: c,
                      value: strengthDays,
                      items: const [30, 90, 365],
                      label: (v) =>
                          v == 365 ? tr('1 year') : tr('{n} days', {'n': v}),
                      onChanged: (v) => setState(() => strengthDays = v),
                    ),
                  ],
                ),
                delay: 60,
              ),
              section(
                tr('Activity per weekday'),
                WeekdayBars(
                  values: s.weekdayActivity([h], D.only(h.start), today),
                  color: c,
                ),
                delay: 120,
              ),
              section(
                chartTitle,
                Column(
                  children: [
                    _RangeNav(
                      label: '${fmtDate(week)} - ${fmtDate(D.add(week, 6))}',
                      onPrev: () => setState(() => week = D.add(week, -7)),
                      onNext: () => setState(() => week = D.add(week, 7)),
                    ),
                    const SizedBox(height: 18),
                    BarChart(
                      values: weekVals,
                      labels: weekDays
                          .map((d) => '${two(d.day)} ${monthShort(d.month)}')
                          .toList(),
                      color: c,
                      target: h.isQuit || h.effTrack == TrackType.task
                          ? null
                          : h.effTarget.toDouble(),
                      integer: !isTime,
                      fmt: (v) =>
                          isTime ? fmtHours(v.round()) : v.round().toString(),
                    ),
                  ],
                ),
                delay: 180,
              ),
              section(
                tr('History'),
                Column(
                  children: [
                    _RangeNav(
                      label: '${monthName(month.month)} ${month.year}',
                      onPrev: () => setState(
                          () => month = DateTime(month.year, month.month - 1)),
                      onNext: () => setState(
                          () => month = DateTime(month.year, month.month + 1)),
                    ),
                    const SizedBox(height: 16),
                    AnimatedSwitcher(
                      duration: const Duration(milliseconds: 300),
                      child: MonthGrid(
                        key: ValueKey(month),
                        month: month,
                        cell: (d) => _HistoryCell(habit: h, date: d),
                      ),
                    ),
                    const SizedBox(height: 6),
                    Text(tr('Tap a day to change it'),
                        style: TextStyle(color: p.muted, fontSize: 12)),
                  ],
                ),
                delay: 240,
              ),
              section(
                tr('Heatmap'),
                Column(
                  children: [
                    _RangeNav(
                      label: '$year',
                      onPrev: () => setState(() => year--),
                      onNext: () => setState(() => year++),
                    ),
                    const SizedBox(height: 14),
                    Heatmap(
                      key: ValueKey(year),
                      year: year,
                      color: c,
                      ratio: (d) {
                        final st = s.status(h, d);
                        if (st == DayStatus.success) {
                          return h.isQuit ? 1 : max(0.35, s.progress(h, d));
                        }
                        if (st == DayStatus.pending || st == DayStatus.fail) {
                          return h.isQuit ? 0 : s.progress(h, d) * 0.6;
                        }
                        return null;
                      },
                    ),
                  ],
                ),
                delay: 300,
              ),
              section(tr('Details'), _details(context, s, h, p), delay: 340),
              SizedBox(height: 30 + MediaQuery.of(context).padding.bottom),
            ]),
          ),
        ],
      ),
    );
  }

  String _short(DateTime d) => '${d.day} ${monthShort(d.month)}';

  Widget _details(BuildContext context, AppStore s, Habit h, Pal p) {
    String repeat;
    switch (h.repeat) {
      case RepeatType.weekDays:
        final days = D
            .weekOrder()
            .where((w) => h.weekDays[w - 1])
            .map(wdShort)
            .join(', ');
        repeat = h.everyWeeks == 1
            ? days
            : '$days · ${tr('Every {n} weeks', {'n': h.everyWeeks})}';
        break;
      case RepeatType.everyFewDays:
        repeat = tr('Every {n} days', {'n': h.everyDays});
        break;
      case RepeatType.weekly:
        repeat = tr('{n} times per week', {'n': h.timesPerWeek});
        break;
      case RepeatType.monthly:
        repeat = (h.monthDays.toList()..sort()).join(', ');
        break;
      case RepeatType.perPeriod:
        repeat = '${tr('{n} days', {
              'n': h.periodTimes
            })} ${tr('in every {n} days', {'n': h.periodDays})}';
        break;
    }
    var totalValue = 0;
    s.records[h.id]?.forEach((_, v) => totalValue += v);
    final rows = <(IconData, String, String)>[
      (Icons.flag_rounded, tr('Type'), h.isQuit ? tr('Quit') : tr('Build')),
      (Icons.repeat_rounded, tr('Repeat'), repeat),
      if (!h.isQuit && h.effTrack == TrackType.amount)
        (Icons.functions_rounded, tr('Total'), '$totalValue ${h.unit}'),
      if (!h.isQuit && h.effTrack == TrackType.time)
        (Icons.timer_rounded, tr('Total'), fmtDurationShort(totalValue)),
      (Icons.play_circle_rounded, tr('Start at'), fmtDate(h.start)),
      (
        Icons.stop_circle_rounded,
        tr('End at'),
        h.end == null ? tr('Never') : fmtDate(h.end!)
      ),
      (
        Icons.notifications_rounded,
        tr('Reminders'),
        h.reminders.isEmpty ? '—' : h.reminders.map((e) => e.label).join(', ')
      ),
    ];
    return Column(
      children: [
        for (final r in rows)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 7),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Icon(r.$1, color: Color(h.color), size: 22),
                const SizedBox(width: 12),
                Text(r.$2, style: TextStyle(color: p.muted, fontSize: 15)),
                const SizedBox(width: 12),
                Expanded(
                  child: Text(r.$3,
                      textAlign: TextAlign.end,
                      style: TextStyle(
                          color: p.text,
                          fontSize: 15,
                          fontWeight: FontWeight.w600)),
                ),
              ],
            ),
          ),
      ],
    );
  }
}

class _HistoryCell extends StatelessWidget {
  final Habit habit;
  final DateTime date;
  const _HistoryCell({required this.habit, required this.date});

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final c = Color(habit.color);
    final st = s.status(habit, date);
    final today = D.isToday(date);
    final isFuture = date.isAfter(D.today());
    Color? fill;
    Color border = Colors.transparent;
    Color text = p.text;
    switch (st) {
      case DayStatus.success:
        fill = c;
        text = onColor(c);
        break;
      case DayStatus.fail:
        fill = const Color(0xFFFF5A5A).withValues(alpha: 0.12);
        border = const Color(0xFFFF5A5A).withValues(alpha: 0.5);
        break;
      case DayStatus.skipped:
        border = p.muted;
        text = p.muted;
        break;
      case DayStatus.pending:
      case DayStatus.future:
        border = c.withValues(alpha: 0.6);
        break;
      case DayStatus.none:
        text = p.muted.withValues(alpha: 0.7);
    }
    if (today) border = p.text;
    final progress = !habit.isQuit && st != DayStatus.success && !isFuture
        ? s.progress(habit, date)
        : 0.0;
    return Center(
      child: Bouncy(
        onTap: isFuture || !s.isActive(habit, date)
            ? null
            : () async {
                if (habit.isQuit || habit.effTrack == TrackType.task) {
                  s.primaryAction(habit, date);
                } else {
                  final v = await showValueDialog(
                      context, habit, s.stored(habit, date));
                  if (v != null) s.setValue(habit, date, v);
                }
              },
        onLongPress: isFuture ? null : () => s.toggleSkip(habit, date),
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 350),
          curve: Curves.easeOutBack,
          width: 40,
          height: 40,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: fill,
            border: Border.all(color: border, width: today ? 2 : 1.6),
          ),
          child: CustomPaint(
            painter: progress > 0
                ? RingPainter(progress, c, Colors.transparent, width: 2.6)
                : null,
            child: Center(
              child: Text('${date.day}',
                  style: TextStyle(
                      color: text, fontSize: 14, fontWeight: FontWeight.w600)),
            ),
          ),
        ),
      ),
    );
  }
}

class _RangeNav extends StatelessWidget {
  final String label;
  final VoidCallback onPrev;
  final VoidCallback onNext;
  const _RangeNav(
      {required this.label, required this.onPrev, required this.onNext});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Container(
      height: 50,
      decoration: BoxDecoration(
        color: p.card2,
        borderRadius: BorderRadius.circular(16),
      ),
      child: Row(
        children: [
          Bouncy(
            onTap: onPrev,
            child: SizedBox(
                width: 50,
                height: 50,
                child:
                    Icon(Icons.chevron_left_rounded, color: p.text, size: 30)),
          ),
          Expanded(
            child: AnimatedSwitcher(
              duration: const Duration(milliseconds: 250),
              transitionBuilder: (c, a) => FadeTransition(
                  opacity: a,
                  child: ScaleTransition(
                      scale: Tween(begin: 0.9, end: 1.0).animate(a), child: c)),
              child: Text(label,
                  key: ValueKey(label),
                  textAlign: TextAlign.center,
                  style: TextStyle(
                      color: p.text,
                      fontSize: 15,
                      fontWeight: FontWeight.w700)),
            ),
          ),
          Bouncy(
            onTap: onNext,
            child: SizedBox(
                width: 50,
                height: 50,
                child:
                    Icon(Icons.chevron_right_rounded, color: p.text, size: 30)),
          ),
        ],
      ),
    );
  }
}

class _Segmented<T> extends StatelessWidget {
  final T value;
  final List<T> items;
  final String Function(T) label;
  final ValueChanged<T> onChanged;
  final Color color;
  const _Segmented(
      {super.key,
      required this.value,
      required this.items,
      required this.label,
      required this.onChanged,
      required this.color});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final idx = items.indexOf(value);
    return Container(
      height: 44,
      decoration: BoxDecoration(
          color: p.card2, borderRadius: BorderRadius.circular(14)),
      child: LayoutBuilder(builder: (context, c) {
        final w = c.maxWidth / items.length;
        return Stack(
          children: [
            AnimatedPositioned(
              duration: const Duration(milliseconds: 350),
              curve: Curves.easeOutBack,
              left: idx * w + 3,
              top: 3,
              bottom: 3,
              width: w - 6,
              child: Container(
                decoration: BoxDecoration(
                  color: color,
                  borderRadius: BorderRadius.circular(11),
                ),
              ),
            ),
            Row(
              children: [
                for (final it in items)
                  Expanded(
                    child: Bouncy(
                      onTap: () => onChanged(it),
                      child: Center(
                        child: Text(label(it),
                            style: TextStyle(
                                color: it == value ? onColor(color) : p.muted,
                                fontWeight: FontWeight.w700,
                                fontSize: 13)),
                      ),
                    ),
                  ),
              ],
            ),
          ],
        );
      }),
    );
  }
}

class Segmented<T> extends _Segmented<T> {
  const Segmented(
      {super.key,
      required super.value,
      required super.items,
      required super.label,
      required super.onChanged,
      required super.color});
}
