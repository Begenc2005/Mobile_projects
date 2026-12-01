import 'package:flutter/material.dart';

import '../core/dates.dart';
import '../core/l10n.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../ui/common.dart';
import '../ui/confetti.dart';
import '../ui/pickers.dart';
import '../ui/theme.dart';
import 'habit_detail.dart';
import 'habit_editor.dart';

class HabitAvatar extends StatelessWidget {
  final Habit habit;
  final double size;
  final IconData? overlay;
  const HabitAvatar(
      {super.key, required this.habit, this.size = 72, this.overlay});

  @override
  Widget build(BuildContext context) {
    final c = Color(habit.color);
    final fg = onColor(c);
    Widget inner;
    if (overlay != null) {
      inner =
          Icon(overlay, key: ValueKey(overlay), color: fg, size: size * 0.46);
    } else if (habit.emoji.isNotEmpty) {
      inner = Text(habit.emoji,
          key: ValueKey(habit.emoji), style: TextStyle(fontSize: size * 0.44));
    } else {
      inner = Text(habit.initial,
          key: ValueKey(habit.initial),
          style: TextStyle(
              color: const Color(0xFF05080C),
              fontSize: size * 0.5,
              fontWeight: FontWeight.w800));
    }
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        gradient: RadialGradient(
          center: const Alignment(-0.4, -0.5),
          radius: 1.1,
          colors: [shade(c, 0.07), c, shade(c, -0.06)],
        ),
        boxShadow: [
          BoxShadow(
              color: c.withValues(alpha: 0.35),
              blurRadius: 18,
              offset: const Offset(0, 4)),
        ],
      ),
      alignment: Alignment.center,
      child: AnimatedSwitcher(
        duration: const Duration(milliseconds: 450),
        switchInCurve: Curves.elasticOut,
        transitionBuilder: (c, a) => ScaleTransition(
            scale: a,
            child: RotationTransition(
                turns: Tween(begin: -0.15, end: 0.0).animate(a), child: c)),
        child: inner,
      ),
    );
  }
}

/// The circular action button on the right of each card.
class HabitActionButton extends StatelessWidget {
  final Habit habit;
  final DateTime date;
  final double size;
  const HabitActionButton(
      {super.key, required this.habit, required this.date, this.size = 52});

  @override
  Widget build(BuildContext context) {
    final store = StoreScope.of(context);
    final c = Color(habit.color);
    final done = store.isDone(habit, date);
    final running = store.isRunning(habit, date);
    final future = date.isAfter(D.today());
    IconData icon;
    bool filled;
    if (habit.isQuit) {
      final failed = store.value(habit, date) > 0;
      icon = failed ? Icons.close_rounded : Icons.check_rounded;
      filled = failed;
    } else {
      switch (habit.effTrack) {
        case TrackType.task:
          icon = Icons.check_rounded;
          filled = done;
          break;
        case TrackType.amount:
          icon = done ? Icons.check_rounded : Icons.add_rounded;
          filled = done;
          break;
        case TrackType.time:
          icon = running ? Icons.pause_rounded : Icons.play_arrow_rounded;
          filled = done && !running;
          if (filled) icon = Icons.check_rounded;
          break;
      }
    }
    return Opacity(
      opacity: future ? 0.4 : 1,
      child: Bouncy(
        scale: 0.8,
        onTap: future
            ? () => toast(context, tr("You can't complete future days yet"),
                icon: Icons.schedule_rounded)
            : () {
                final wasDone = store.isDone(habit, date);
                store.primaryAction(habit, date);
                final nowDone = store.isDone(habit, date);
                if (!habit.isQuit && !wasDone && nowDone) {
                  Hx.heavy();
                  if (store.settings.celebrations) {
                    final box = context.findRenderObject() as RenderBox?;
                    if (box != null) {
                      final center =
                          box.localToGlobal(box.size.center(Offset.zero));
                      Celebration.of(context)?.burst(
                          center,
                          [
                            c,
                            shade(c, 0.2),
                            kAccent,
                            Colors.white,
                            const Color(0xFFFFD54F)
                          ],
                          count: 46,
                          power: 0.8);
                    }
                  }
                }
              },
        onLongPress: future || habit.effTrack == TrackType.task
            ? null
            : () async {
                final v = await showValueDialog(
                    context, habit, store.stored(habit, date));
                if (v != null) store.setValue(habit, date, v);
              },
        child: SizedBox(
          width: size,
          height: size,
          child: Stack(
            alignment: Alignment.center,
            children: [
              if (running) const Positioned.fill(child: _Pulse()),
              AnimatedContainer(
                duration: const Duration(milliseconds: 350),
                curve: Curves.easeOutBack,
                width: size,
                height: size,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: filled ? c : Colors.transparent,
                  border: Border.all(color: c, width: 3.4),
                  boxShadow: filled
                      ? [
                          BoxShadow(
                              color: c.withValues(alpha: 0.5), blurRadius: 14)
                        ]
                      : null,
                ),
                child: AnimatedSwitcher(
                  duration: const Duration(milliseconds: 350),
                  transitionBuilder: (w, a) => ScaleTransition(
                      scale:
                          CurvedAnimation(parent: a, curve: Curves.easeOutBack),
                      child: w),
                  child: Icon(icon,
                      key: ValueKey('$icon$filled'),
                      color: filled ? const Color(0xFF05080C) : c,
                      size: size * 0.6),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _Pulse extends StatefulWidget {
  const _Pulse();
  @override
  State<_Pulse> createState() => _PulseState();
}

class _PulseState extends State<_Pulse> with SingleTickerProviderStateMixin {
  late final AnimationController _c = AnimationController(
      vsync: this, duration: const Duration(milliseconds: 1400))
    ..repeat();
  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final color = DefaultTextStyle.of(context).style.color ?? kAccent;
    return AnimatedBuilder(
      animation: _c,
      builder: (_, __) => Transform.scale(
        scale: 1 + _c.value * 0.55,
        child: Opacity(
          opacity: (1 - _c.value) * 0.45,
          child: Container(
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              border: Border.all(color: color, width: 3),
            ),
          ),
        ),
      ),
    );
  }
}

class HabitCard extends StatelessWidget {
  final Habit habit;
  final DateTime date;
  const HabitCard({super.key, required this.habit, required this.date});

  String subtitle(AppStore s) {
    final v = s.value(habit, date);
    if (s.isSkipped(habit, date)) return tr('Skipped');
    if (habit.isQuit) {
      if (v > 0) return tr('Unsuccessful');
      final st = s.currentStreak(habit);
      return st > 0 ? tr('Clean for {n} days', {'n': st}) : tr('Successful');
    }
    switch (habit.effTrack) {
      case TrackType.task:
        return s.isDone(habit, date) ? tr('Completed') : tr('Not completed');
      case TrackType.amount:
        final unit = habit.unit.isEmpty ? tr('times') : habit.unit;
        return '$v/${habit.target} $unit';
      case TrackType.time:
        return '${fmtClock(v)}/${fmtClock(habit.target, forceHours: true)}';
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final c = Color(habit.color);
    final done = s.isDone(habit, date);
    final failedQuit = habit.isQuit && s.value(habit, date) > 0;
    final skipped = s.isSkipped(habit, date);
    final dim = (done && !habit.isQuit) || failedQuit || skipped;
    final progress = habit.isQuit ? 0.0 : s.progress(habit, date);
    final streak = s.currentStreak(habit);
    final running = s.isRunning(habit, date);

    IconData? overlay;
    if (failedQuit) overlay = Icons.thumb_down_alt_rounded;
    if (done && !habit.isQuit && habit.effTrack != TrackType.task) {
      overlay = Icons.emoji_events_rounded;
    }
    if (done && !habit.isQuit && habit.effTrack == TrackType.task) {
      overlay = Icons.thumb_up_alt_rounded;
    }
    if (skipped) overlay = Icons.fast_forward_rounded;

    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 8),
      child: Bouncy(
        scale: 0.97,
        haptic: false,
        onTap: () => Navigator.of(context)
            .push(fadeRoute(HabitDetailScreen(habitId: habit.id, date: date))),
        onLongPress: () => showHabitMenu(context, habit, date),
        child: AnimatedOpacity(
          duration: const Duration(milliseconds: 400),
          opacity: dim ? 0.62 : 1,
          child: Container(
            height: 112,
            decoration: BoxDecoration(
              color: dim ? p.card : p.tint(c, 0.2),
              borderRadius: BorderRadius.circular(56),
              boxShadow: running
                  ? [
                      BoxShadow(
                          color: c.withValues(alpha: 0.35), blurRadius: 26)
                    ]
                  : null,
            ),
            clipBehavior: Clip.antiAlias,
            child: Stack(
              children: [
                // animated progress fill
                Positioned.fill(
                  child: TweenAnimationBuilder<double>(
                    tween: Tween(end: progress),
                    duration: const Duration(milliseconds: 700),
                    curve: Curves.easeOutCubic,
                    builder: (_, v, __) => FractionallySizedBox(
                      alignment: Alignment.centerLeft,
                      widthFactor: v,
                      child: DecoratedBox(
                        decoration: BoxDecoration(
                          gradient: LinearGradient(colors: [
                            c.withValues(alpha: dim ? 0.06 : 0.10),
                            c.withValues(alpha: dim ? 0.10 : 0.22),
                          ]),
                        ),
                      ),
                    ),
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(12, 12, 22, 12),
                  child: Row(
                    children: [
                      Hero(
                        tag: 'avatar_${habit.id}',
                        child: HabitAvatar(
                            habit: habit, size: 86, overlay: overlay),
                      ),
                      const SizedBox(width: 20),
                      Expanded(
                        child: Column(
                          mainAxisAlignment: MainAxisAlignment.center,
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              habit.name,
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                color: p.text,
                                fontSize: 20,
                                height: 1.15,
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                            const SizedBox(height: 3),
                            Row(
                              children: [
                                Flexible(
                                  child: AnimatedSwitcher(
                                    duration: const Duration(milliseconds: 250),
                                    transitionBuilder: (w, a) => FadeTransition(
                                      opacity: a,
                                      child: SlideTransition(
                                        position: Tween(
                                                begin: const Offset(0, 0.4),
                                                end: Offset.zero)
                                            .animate(a),
                                        child: w,
                                      ),
                                    ),
                                    child: Text(
                                      subtitle(s),
                                      key: ValueKey(
                                          running ? 'run' : subtitle(s)),
                                      maxLines: 1,
                                      overflow: TextOverflow.ellipsis,
                                      style: TextStyle(
                                        color: failedQuit ||
                                                (done &&
                                                    habit.effTrack ==
                                                        TrackType.task)
                                            ? c
                                            : p.muted,
                                        fontSize: 17,
                                        fontWeight: FontWeight.w500,
                                        fontFeatures: const [
                                          FontFeature.tabularFigures()
                                        ],
                                      ),
                                    ),
                                  ),
                                ),
                                if (streak > 1 && !habit.isQuit) ...[
                                  const SizedBox(width: 8),
                                  _StreakChip(streak: streak, color: c),
                                ],
                              ],
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(width: 10),
                      DefaultTextStyle.merge(
                        style: TextStyle(color: c),
                        child: HabitActionButton(habit: habit, date: date),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _StreakChip extends StatelessWidget {
  final int streak;
  final Color color;
  const _StreakChip({required this.streak, required this.color});
  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
      decoration: BoxDecoration(
        color: kAccent.withValues(alpha: 0.16),
        borderRadius: BorderRadius.circular(10),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          const Icon(Icons.local_fire_department_rounded,
              size: 14, color: kAccent),
          Text('$streak',
              style: const TextStyle(
                  color: kAccent, fontSize: 12, fontWeight: FontWeight.w800)),
        ],
      ),
    );
  }
}

/// Long-press menu for a habit on a given day.
Future<void> showHabitMenu(BuildContext context, Habit h, DateTime d) async {
  final s = StoreScope.read(context);
  final opts = <SheetOption<String>>[
    SheetOption('edit', tr('Edit habit'), icon: Icons.edit_rounded),
    if (!h.isQuit && h.effTrack != TrackType.task)
      SheetOption('value', tr('Set value'), icon: Icons.tune_rounded),
    SheetOption('skip', s.isSkipped(h, d) ? tr('Unskip day') : tr('Skip day'),
        icon: Icons.fast_forward_rounded,
        subtitle: tr("Skipped days don't break your streak")),
    SheetOption('reset', tr('Reset day'), icon: Icons.restart_alt_rounded),
    SheetOption('reorder', tr('Reorder habits'), icon: Icons.swap_vert_rounded),
    SheetOption('archive', tr('Archive'), icon: Icons.archive_rounded),
    SheetOption('delete', tr('Delete'),
        icon: Icons.delete_rounded, color: const Color(0xFFFF5A5A)),
  ];
  final r =
      await showOptionsSheet<String>(context, title: h.name, options: opts);
  if (!context.mounted || r == null) return;
  switch (r) {
    case 'edit':
      Navigator.of(context).push(slideUpRoute(HabitEditor(habit: h)));
      break;
    case 'value':
      final v = await showValueDialog(context, h, s.stored(h, d));
      if (v != null) s.setValue(h, d, v);
      break;
    case 'skip':
      s.toggleSkip(h, d);
      break;
    case 'reset':
      s.resetDay(h, d);
      break;
    case 'reorder':
      await showReorderSheet(context);
      break;
    case 'archive':
      s.setArchived(h.id, true);
      toast(context, tr('Habit archived'), icon: Icons.archive_rounded);
      break;
    case 'delete':
      final ok = await confirm(context, tr('Delete habit?'),
          tr('All history of this habit will be removed forever.'),
          yes: tr('Delete'),
          no: tr('Cancel'),
          yesColor: const Color(0xFFFF5A5A));
      if (ok) s.deleteHabit(h.id);
      break;
  }
}

Future<void> showReorderSheet(BuildContext context) {
  return showAppSheet<void>(context, (ctx) {
    return StatefulBuilder(builder: (ctx, setState) {
      final s = StoreScope.of(ctx);
      final p = Pal.of(ctx);
      final list = s.active;
      return SizedBox(
        height: MediaQuery.of(ctx).size.height * 0.75,
        child: Column(
          children: [
            const SheetHandle(),
            Text(tr('Reorder habits'),
                style: TextStyle(
                    color: p.text, fontSize: 26, fontWeight: FontWeight.w600)),
            const SizedBox(height: 6),
            Text(tr('Drag to change the order'),
                style: TextStyle(color: p.muted, fontSize: 14)),
            const SizedBox(height: 12),
            Expanded(
              child: ReorderableListView.builder(
                padding: const EdgeInsets.fromLTRB(18, 0, 18, 24),
                itemCount: list.length,
                proxyDecorator: (child, i, a) => AnimatedBuilder(
                  animation: a,
                  builder: (_, c) => Transform.scale(
                    scale: 1 + 0.04 * Curves.easeOut.transform(a.value),
                    child: Material(
                        color: Colors.transparent,
                        elevation: 12 * a.value,
                        shadowColor: Colors.black54,
                        borderRadius: BorderRadius.circular(24),
                        child: c),
                  ),
                  child: child,
                ),
                onReorder: (a, b) {
                  s.reorder(list, a, b);
                  setState(() {});
                },
                itemBuilder: (_, i) {
                  final h = list[i];
                  return Padding(
                    key: ValueKey(h.id),
                    padding: const EdgeInsets.only(bottom: 10),
                    child: Container(
                      padding: const EdgeInsets.all(10),
                      decoration: BoxDecoration(
                        color: p.tint(Color(h.color), 0.18),
                        borderRadius: BorderRadius.circular(24),
                      ),
                      child: Row(
                        children: [
                          HabitAvatar(habit: h, size: 46),
                          const SizedBox(width: 14),
                          Expanded(
                            child: Text(h.name,
                                style: TextStyle(
                                    color: p.text,
                                    fontSize: 17,
                                    fontWeight: FontWeight.w600)),
                          ),
                          ReorderableDragStartListener(
                            index: i,
                            child: Padding(
                              padding: const EdgeInsets.all(8),
                              child: Icon(Icons.drag_indicator_rounded,
                                  color: p.muted),
                            ),
                          ),
                        ],
                      ),
                    ),
                  );
                },
              ),
            ),
          ],
        ),
      );
    });
  });
}
