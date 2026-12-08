import 'dart:async';

import 'dart:ui' show ImageFilter;

import 'package:flutter/material.dart';

import '../core/dates.dart';
import '../core/l10n.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../ui/charts.dart';
import '../ui/common.dart';
import '../ui/confetti.dart';
import '../ui/glow.dart';
import '../ui/theme.dart';
import 'habit_card.dart';
import 'habit_editor.dart';
import 'settings_screen.dart';
import 'statistics_screen.dart';
import 'streak_sheet.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});
  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  DateTime selected = D.today();
  StreamSubscription<CelebrationEvent>? _sub;
  int _dir = 0; // -1 back, 1 forward (for list transition)

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _sub ??= StoreScope.read(context).events.listen(_onEvent);
  }

  @override
  void dispose() {
    _sub?.cancel();
    super.dispose();
  }

  void _onEvent(CelebrationEvent e) {
    final s = StoreScope.read(context);
    if (e.habit != null) Glow.pulse(Color(e.habit!.color));
    if (!s.settings.celebrations) return;
    final st = celebrationKey.currentState;
    if (st == null) return;
    if (e.slotUnlocked) {
      Hx.heavy();
      st.party(tr('New habit slot unlocked! 🔓'));
      return;
    }
    if (e.perfectDay) {
      Hx.heavy();
      st.party(tr('Perfect day! 🎉'));
    } else if (e.habit != null && e.habit!.effTrack == TrackType.time) {
      final size = MediaQuery.of(context).size;
      final c = Color(e.habit!.color);
      st.burst(Offset(size.width / 2, size.height * 0.4),
          [c, kAccent, Colors.white, const Color(0xFFFFD54F)]);
    }
  }

  void select(DateTime d) {
    if (D.same(d, selected)) return;
    Hx.select();
    setState(() {
      _dir = d.isAfter(selected) ? 1 : -1;
      selected = D.only(d);
    });
  }

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final list = s.habitsFor(selected);
    final todo = <Habit>[], done = <Habit>[];
    for (final h in list) {
      final finished = h.isQuit
          ? s.value(h, selected) > 0 || s.isSkipped(h, selected)
          : s.isDone(h, selected) || s.isSkipped(h, selected);
      (finished ? done : todo).add(h);
    }
    final bottom = MediaQuery.of(context).padding.bottom;
    return Scaffold(
      backgroundColor: p.scaffold,
      body: SafeArea(
        bottom: false,
        child: Column(
          children: [
            _Header(
              date: selected,
              onCalendar: () async {
                final d = await showMonthPicker(context, selected);
                if (d != null) select(d);
              },
              onToday: () => select(D.today()),
            ),
            const SizedBox(height: 6),
            WeekStrip(selected: selected, onSelect: select),
            const SizedBox(height: 6),
            Expanded(
              child: AnimatedSwitcher(
                duration: const Duration(milliseconds: 420),
                switchInCurve: Curves.easeOutCubic,
                switchOutCurve: Curves.easeInCubic,
                transitionBuilder: (child, a) {
                  final incoming = child.key == ValueKey(D.key(selected));
                  final dx = (incoming ? 0.12 : -0.12) * _dir;
                  return FadeTransition(
                    opacity: a,
                    child: SlideTransition(
                      position: Tween(begin: Offset(dx, 0), end: Offset.zero)
                          .animate(a),
                      child: child,
                    ),
                  );
                },
                child: KeyedSubtree(
                  key: ValueKey(D.key(selected)),
                  child: list.isEmpty
                      ? _Empty(hasHabits: s.active.isNotEmpty)
                      : ListView(
                          padding:
                              EdgeInsets.only(bottom: 120 + bottom, top: 6),
                          physics: const BouncingScrollPhysics(
                              parent: AlwaysScrollableScrollPhysics()),
                          children: [
                            Entrance(
                              key: ValueKey('sum${D.key(selected)}'),
                              child: _SummaryCard(date: selected, list: list),
                            ),
                            if (todo.isNotEmpty)
                              _SectionHeader(
                                  title: tr('To do'), count: todo.length),
                            for (var i = 0; i < todo.length; i++)
                              Entrance(
                                key: ValueKey(
                                    't${todo[i].id}${D.key(selected)}'),
                                delayMs: 40 * i + 60,
                                dy: 26,
                                child:
                                    HabitCard(habit: todo[i], date: selected),
                              ),
                            if (done.isNotEmpty)
                              _SectionHeader(
                                  title: tr('Done'), count: done.length),
                            for (var i = 0; i < done.length; i++)
                              Entrance(
                                key: ValueKey(
                                    'd${done[i].id}${D.key(selected)}'),
                                delayMs: 40 * i + 60,
                                dy: 26,
                                child:
                                    HabitCard(habit: done[i], date: selected),
                              ),
                          ],
                        ),
                ),
              ),
            ),
          ],
        ),
      ),
      extendBody: true,
      bottomNavigationBar: _BottomBar(
        onStats: () =>
            Navigator.of(context).push(slideUpRoute(const StatisticsScreen())),
        onSettings: () =>
            Navigator.of(context).push(slideUpRoute(const SettingsScreen())),
        onAdd: () => StoreScope.read(context).canAddHabit
            ? showHabitTypeSheet(context)
            : showSlotsSheet(context),
      ),
    );
  }
}

class _SectionHeader extends StatelessWidget {
  final String title;
  final int count;
  const _SectionHeader({required this.title, required this.count});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(24, 18, 24, 6),
      child: Row(
        children: [
          Text(title.toUpperCase(),
              style: TextStyle(
                  color: p.muted,
                  fontSize: 12,
                  letterSpacing: 1.4,
                  fontWeight: FontWeight.w700)),
          const SizedBox(width: 8),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 1),
            decoration: BoxDecoration(
              color: p.card2,
              borderRadius: BorderRadius.circular(8),
            ),
            child: Text('$count',
                style: TextStyle(
                    color: p.muted, fontSize: 11, fontWeight: FontWeight.w700)),
          ),
          const SizedBox(width: 10),
          Expanded(child: Container(height: 1, color: p.stroke)),
        ],
      ),
    );
  }
}

/// Hero card: today's progress ring, streak and slots.
class _SummaryCard extends StatelessWidget {
  final DateTime date;
  final List<Habit> list;
  const _SummaryCard({required this.date, required this.list});

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final build = list.where((h) => !h.isQuit).toList();
    final total = build.length;
    final done = build.where((h) => s.isDone(h, date)).length;
    final ratio = total == 0 ? 1.0 : done / total;
    final future = date.isAfter(D.today());
    final streak = s.perfectStreak();
    final String headline;
    final String sub;
    if (future) {
      headline = tr('{n} habits planned', {'n': list.length});
      sub = tr('Get ready for this day');
    } else if (total > 0 && done == total) {
      headline = tr('All done! 🎉');
      sub = tr('Every habit done for today!');
    } else {
      headline = tr('{a} of {b} done', {'a': done, 'b': total});
      sub = done == 0
          ? tr("Let's start the day")
          : tr("Keep going, you're on track");
    }
    return Padding(
      padding: const EdgeInsets.fromLTRB(18, 4, 18, 4),
      child: Bouncy(
        scale: 0.98,
        onTap: () =>
            Navigator.of(context).push(slideUpRoute(const StatisticsScreen())),
        child: Container(
          padding: const EdgeInsets.all(16),
          decoration:
              p.glass(radius: 28, tint: kAccent, tintAlpha: 0.12).copyWith(
                    gradient: LinearGradient(
                      begin: Alignment.topLeft,
                      end: Alignment.bottomRight,
                      colors: [
                        kAccent.withValues(alpha: p.dark ? 0.20 : 0.14),
                        kAccent.withValues(alpha: 0.02),
                      ],
                    ),
                  ),
          child: Row(
            children: [
              SizedBox(
                width: 76,
                height: 76,
                child: TweenAnimationBuilder<double>(
                  tween: Tween(end: future ? 0 : ratio),
                  duration: const Duration(milliseconds: 900),
                  curve: Curves.easeOutCubic,
                  builder: (_, v, __) => CustomPaint(
                    painter: RingPainter(
                        v, kAccent, kAccent.withValues(alpha: 0.16),
                        width: 8),
                    child: Center(
                      child: Text(
                        future ? '—' : '${(v * 100).round()}%',
                        style: TextStyle(
                            color: p.text,
                            fontSize: 18,
                            fontWeight: FontWeight.w800,
                            letterSpacing: -0.5),
                      ),
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 16),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(headline,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                            color: p.text,
                            fontSize: 18,
                            fontWeight: FontWeight.w700,
                            letterSpacing: -0.3)),
                    const SizedBox(height: 2),
                    Text(sub,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(color: p.muted, fontSize: 13)),
                    const SizedBox(height: 10),
                    Wrap(
                      spacing: 8,
                      runSpacing: 6,
                      children: [
                        _Chip(
                            icon: Icons.local_fire_department_rounded,
                            text: '$streak ${daysWord(streak)}'),
                        _Chip(
                            icon: Icons.grid_view_rounded,
                            text:
                                '${s.active.length}/${s.settings.habitSlots}'),
                      ],
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _Chip extends StatelessWidget {
  final IconData icon;
  final String text;
  const _Chip({required this.icon, required this.text});
  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4),
      decoration: BoxDecoration(
        color: p.card2,
        borderRadius: BorderRadius.circular(10),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 14, color: kAccent),
          const SizedBox(width: 4),
          Text(text,
              style: TextStyle(
                  color: p.text, fontSize: 12, fontWeight: FontWeight.w700)),
        ],
      ),
    );
  }
}

// ------------------------------------------------------------------ header
class _Header extends StatelessWidget {
  final DateTime date;
  final VoidCallback onCalendar;
  final VoidCallback onToday;
  const _Header(
      {required this.date, required this.onCalendar, required this.onToday});

  String _greeting() {
    final h = DateTime.now().hour;
    if (h < 12) return tr('Good morning');
    if (h < 18) return tr('Good afternoon');
    return tr('Good evening');
  }

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final s = StoreScope.of(context);
    final streak = s.perfectStreak();
    final name = s.settings.profileName.trim();
    final isToday = D.isToday(date);
    return Padding(
      padding: const EdgeInsets.fromLTRB(22, 12, 16, 4),
      child: Row(
        children: [
          Expanded(
            child: GestureDetector(
              onTap: onToday,
              child: AnimatedSwitcher(
                duration: const Duration(milliseconds: 350),
                transitionBuilder: (c, a) => FadeTransition(
                  opacity: a,
                  child: SlideTransition(
                    position:
                        Tween(begin: const Offset(0, -0.3), end: Offset.zero)
                            .animate(a),
                    child: c,
                  ),
                ),
                child: Column(
                  key: ValueKey(D.key(date)),
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      isToday
                          ? (name.isEmpty
                              ? _greeting()
                              : '${_greeting()}, $name')
                          : tr('Tap to go to today'),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                          color: isToday ? p.muted : kAccent,
                          fontSize: 13.5,
                          fontWeight: FontWeight.w600),
                    ),
                    FittedBox(
                      fit: BoxFit.scaleDown,
                      alignment: Alignment.centerLeft,
                      child: Text(
                        isToday
                            ? '${tr('Today')}, ${date.day} ${monthName(date.month)}'
                            : '${wdShort(date.weekday)}, ${date.day} ${monthName(date.month)}',
                        maxLines: 1,
                        style: TextStyle(
                            color: p.text,
                            fontSize: 26,
                            height: 1.2,
                            letterSpacing: -0.6,
                            fontWeight: FontWeight.w800),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
          const SizedBox(width: 10),
          Bouncy(
            onTap: () => showStreakSheet(context),
            child: Container(
              height: 46,
              padding: const EdgeInsets.symmetric(horizontal: 12),
              decoration: p.glass(radius: 23, tint: kAccent, tintAlpha: 0.12),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const _Flame(size: 24),
                  const SizedBox(width: 4),
                  Text('$streak',
                      style: TextStyle(
                          color: kAccent,
                          fontSize: 16,
                          fontWeight: FontWeight.w800)),
                ],
              ),
            ),
          ),
          const SizedBox(width: 8),
          Bouncy(
            onTap: onCalendar,
            child: Container(
              width: 46,
              height: 46,
              decoration: p.glass(radius: 23),
              child:
                  Icon(Icons.calendar_month_rounded, color: p.text, size: 22),
            ),
          ),
        ],
      ),
    );
  }
}

class _Flame extends StatefulWidget {
  final double size;
  const _Flame({this.size = 34});
  @override
  State<_Flame> createState() => _FlameState();
}

class _FlameState extends State<_Flame> with SingleTickerProviderStateMixin {
  late final AnimationController _c = AnimationController(
      vsync: this, duration: const Duration(milliseconds: 1600))
    ..repeat(reverse: true);
  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _c,
      builder: (_, child) => Transform.scale(
        scaleY: 1 + 0.07 * Curves.easeInOut.transform(_c.value),
        alignment: Alignment.bottomCenter,
        child: child,
      ),
      child: Icon(Icons.local_fire_department_rounded,
          color: kAccent, size: widget.size),
    );
  }
}

// -------------------------------------------------------------- week strip
class WeekStrip extends StatefulWidget {
  final DateTime selected;
  final ValueChanged<DateTime> onSelect;
  const WeekStrip({super.key, required this.selected, required this.onSelect});

  @override
  State<WeekStrip> createState() => _WeekStripState();
}

class _WeekStripState extends State<WeekStrip> {
  static const _base = 5000;
  late final PageController _pc =
      PageController(initialPage: _pageOf(widget.selected));
  late DateTime _anchor = D.weekStart(D.today());
  bool _programmatic = false;

  int _pageOf(DateTime d) {
    _anchor = D.weekStart(D.today());
    return _base + (D.between(_anchor, D.weekStart(d)) / 7).round();
  }

  DateTime _weekOf(int page) => D.add(_anchor, (page - _base) * 7);

  @override
  void didUpdateWidget(covariant WeekStrip old) {
    super.didUpdateWidget(old);
    final target = _pageOf(widget.selected);
    if (_pc.hasClients && (_pc.page?.round() ?? target) != target) {
      _programmatic = true;
      _pc
          .animateToPage(target,
              duration: const Duration(milliseconds: 450),
              curve: Curves.easeOutCubic)
          .whenComplete(() => _programmatic = false);
    }
  }

  @override
  void dispose() {
    _pc.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 90,
      child: PageView.builder(
        controller: _pc,
        physics: const BouncingScrollPhysics(),
        onPageChanged: (pg) {
          if (_programmatic) return;
          final ws = _weekOf(pg);
          final cur = widget.selected;
          final idx = D.between(D.weekStart(cur), cur);
          widget.onSelect(D.add(ws, idx));
        },
        itemBuilder: (_, pg) => _WeekRow(
            start: _weekOf(pg),
            selected: widget.selected,
            onSelect: widget.onSelect),
      ),
    );
  }
}

class _WeekRow extends StatelessWidget {
  final DateTime start;
  final DateTime selected;
  final ValueChanged<DateTime> onSelect;
  const _WeekRow(
      {required this.start, required this.selected, required this.onSelect});

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final selIdx = D.between(start, selected);
    final inWeek = selIdx >= 0 && selIdx < 7;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 12),
      child: LayoutBuilder(builder: (context, c) {
        final w = c.maxWidth / 7;
        const cw = 44.0;
        return Stack(
          children: [
            AnimatedPositioned(
              duration: const Duration(milliseconds: 480),
              curve: Curves.easeOutBack,
              left: (inWeek ? selIdx : 3) * w + (w - cw) / 2,
              top: 6,
              child: AnimatedOpacity(
                opacity: inWeek ? 1 : 0,
                duration: const Duration(milliseconds: 250),
                child: Container(
                  width: cw,
                  height: 74,
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [kAccentLight, kAccentDeep],
                    ),
                    borderRadius: BorderRadius.circular(16),
                    boxShadow: [
                      BoxShadow(
                          color: kAccent.withValues(alpha: 0.4),
                          blurRadius: 16,
                          offset: const Offset(0, 6)),
                    ],
                  ),
                ),
              ),
            ),
            Row(
              children: [
                for (var i = 0; i < 7; i++)
                  SizedBox(
                    width: w,
                    child: _DayCell(
                      date: D.add(start, i),
                      selected: inWeek && i == selIdx,
                      store: s,
                      pal: p,
                      onTap: () => onSelect(D.add(start, i)),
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

class _DayCell extends StatelessWidget {
  final DateTime date;
  final bool selected;
  final AppStore store;
  final Pal pal;
  final VoidCallback onTap;
  const _DayCell(
      {required this.date,
      required this.selected,
      required this.store,
      required this.pal,
      required this.onTap});

  @override
  Widget build(BuildContext context) {
    final p = pal;
    final habits = store.habitsFor(date);
    final today = D.isToday(date);
    final past = !date.isAfter(D.today());
    final ratio = past ? (store.dayRatio(date) ?? 0) : 0.0;
    final perfect = past && store.isPerfectDay(date);
    final fg = selected ? kOnAccent : (today ? kAccent : p.text);
    return Bouncy(
      onTap: onTap,
      haptic: false,
      child: SizedBox(
        height: 88,
        child: Column(
          children: [
            const SizedBox(height: 6),
            AnimatedContainer(
              duration: const Duration(milliseconds: 300),
              width: 44,
              height: 74,
              decoration: selected
                  ? null
                  : BoxDecoration(
                      color: perfect ? kAccent.withValues(alpha: 0.14) : p.card,
                      borderRadius: BorderRadius.circular(16),
                      border: Border.all(
                          color:
                              today ? kAccent.withValues(alpha: 0.6) : p.stroke,
                          width: today ? 1.4 : 1),
                    ),
              child: Column(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  Text(wdShort(date.weekday),
                      style: TextStyle(
                          color: selected
                              ? kOnAccent.withValues(alpha: 0.8)
                              : p.muted,
                          fontSize: 11.5,
                          fontWeight: FontWeight.w600)),
                  const SizedBox(height: 2),
                  Text('${date.day}',
                      style: TextStyle(
                          color: fg,
                          fontSize: 18,
                          height: 1.15,
                          fontWeight: FontWeight.w800)),
                  const SizedBox(height: 5),
                  if (perfect && !selected)
                    Icon(Icons.local_fire_department_rounded,
                        size: 12, color: kAccent)
                  else
                    SizedBox(
                      width: 26,
                      height: 4,
                      child: ClipRRect(
                        borderRadius: BorderRadius.circular(2),
                        child: Stack(
                          children: [
                            Container(
                                color: selected
                                    ? kOnAccent.withValues(alpha: 0.25)
                                    : (habits.isEmpty
                                        ? Colors.transparent
                                        : p.card2)),
                            FractionallySizedBox(
                              widthFactor: ratio.clamp(0.0, 1.0),
                              child: Container(
                                  color: selected ? kOnAccent : kAccent),
                            ),
                          ],
                        ),
                      ),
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

// ------------------------------------------------------------- bottom bar
class _BottomBar extends StatelessWidget {
  final VoidCallback onStats;
  final VoidCallback onSettings;
  final VoidCallback onAdd;
  const _BottomBar(
      {required this.onStats, required this.onSettings, required this.onAdd});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final bottom = MediaQuery.of(context).padding.bottom;
    return Padding(
      padding: EdgeInsets.fromLTRB(48, 0, 48, 14 + bottom),
      child: SizedBox(
        height: 72,
        child: ClipRRect(
          borderRadius: BorderRadius.circular(36),
          child: BackdropFilter(
            filter: ImageFilter.blur(sigmaX: 22, sigmaY: 22),
            child: Container(
              decoration: BoxDecoration(
                color: p.dark
                    ? const Color(0xB3121821)
                    : Colors.white.withValues(alpha: 0.78),
                borderRadius: BorderRadius.circular(36),
                border: Border.all(color: p.stroke),
              ),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceEvenly,
                children: [
                  Bouncy(
                    onTap: onStats,
                    child: Padding(
                      padding: const EdgeInsets.all(12),
                      child:
                          Icon(Icons.insights_rounded, color: p.text, size: 28),
                    ),
                  ),
                  _Fab(onTap: onAdd),
                  Bouncy(
                    onTap: onSettings,
                    child: Padding(
                      padding: const EdgeInsets.all(12),
                      child: Icon(Icons.tune_rounded, color: p.text, size: 28),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _Fab extends StatefulWidget {
  final VoidCallback onTap;
  const _Fab({required this.onTap});
  @override
  State<_Fab> createState() => _FabState();
}

class _FabState extends State<_Fab> {
  double turns = 0;
  @override
  Widget build(BuildContext context) {
    return Bouncy(
      scale: 0.85,
      onTap: () {
        setState(() => turns += 0.25);
        widget.onTap();
      },
      child: Container(
        width: 56,
        height: 56,
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(20),
          gradient: LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [kAccentLight, kAccentDeep],
          ),
          boxShadow: [
            BoxShadow(
                color: kAccent.withValues(alpha: 0.5),
                blurRadius: 18,
                offset: const Offset(0, 6)),
          ],
        ),
        child: AnimatedRotation(
          turns: turns,
          duration: const Duration(milliseconds: 500),
          curve: Curves.easeOutBack,
          child: Icon(Icons.add_rounded, color: kOnAccent, size: 34),
        ),
      ),
    );
  }
}

// ------------------------------------------------------------ empty state
class _Empty extends StatefulWidget {
  final bool hasHabits;
  const _Empty({required this.hasHabits});
  @override
  State<_Empty> createState() => _EmptyState();
}

class _EmptyState extends State<_Empty> with SingleTickerProviderStateMixin {
  late final AnimationController _c =
      AnimationController(vsync: this, duration: const Duration(seconds: 3))
        ..repeat(reverse: true);
  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Center(
      child: Padding(
        padding: const EdgeInsets.only(bottom: 120, left: 40, right: 40),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            AnimatedBuilder(
              animation: _c,
              builder: (_, child) => Transform.translate(
                offset: Offset(0, -10 * Curves.easeInOut.transform(_c.value)),
                child: child,
              ),
              child: Container(
                width: 120,
                height: 120,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: kAccent.withValues(alpha: 0.12),
                ),
                alignment: Alignment.center,
                child: Text(widget.hasHabits ? '🌤️' : '🌱',
                    style: const TextStyle(fontSize: 56)),
              ),
            ),
            const SizedBox(height: 22),
            Text(
              widget.hasHabits ? tr('Free day!') : tr('Start your journey'),
              style: TextStyle(
                  color: p.text, fontSize: 22, fontWeight: FontWeight.w700),
            ),
            const SizedBox(height: 8),
            Text(
              widget.hasHabits
                  ? tr('No habits are scheduled for this day.')
                  : tr('Tap the + button to create your first habit.'),
              textAlign: TextAlign.center,
              style: TextStyle(color: p.muted, fontSize: 15),
            ),
          ],
        ),
      ),
    );
  }
}

// --------------------------------------------------------- type sheet
Future<void> showHabitTypeSheet(BuildContext context) async {
  final kind = await showAppSheet<HabitKind>(context, (ctx) {
    final p = Pal.of(ctx);
    Widget tile(
        int i, HabitKind k, IconData icon, Color c, String title, String sub) {
      return Entrance(
        delayMs: 80 + i * 90,
        dy: 40,
        child: Padding(
          padding: const EdgeInsets.only(bottom: 14),
          child: Bouncy(
            scale: 0.96,
            onTap: () => Navigator.pop(ctx, k),
            child: Container(
              padding: const EdgeInsets.all(20),
              decoration: p.glass(radius: 30),
              child: Row(
                children: [
                  Container(
                    width: 100,
                    height: 100,
                    decoration: BoxDecoration(
                      color: p.bg,
                      borderRadius: BorderRadius.circular(28),
                    ),
                    child: Icon(icon, color: c, size: 60),
                  ),
                  const SizedBox(width: 22),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(title,
                            style: TextStyle(
                                color: p.text,
                                fontSize: 26,
                                fontWeight: FontWeight.w600)),
                        const SizedBox(height: 4),
                        Text(sub,
                            style: TextStyle(
                                color: p.muted, fontSize: 16, height: 1.35)),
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

    return SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(22, 0, 22, 12),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const SheetHandle(),
            Text(
                tr('Slots: {a}/{b}', {
                  'a': StoreScope.of(ctx).active.length,
                  'b': StoreScope.of(ctx).settings.habitSlots
                }),
                style: TextStyle(
                    color: kAccent, fontSize: 13, fontWeight: FontWeight.w700)),
            const SizedBox(height: 4),
            Text(tr('What type of a habit?'),
                style: TextStyle(
                    color: p.text, fontSize: 30, fontWeight: FontWeight.w700)),
            const SizedBox(height: 22),
            tile(
                0,
                HabitKind.build,
                Icons.eco_rounded,
                const Color(0xFF8BC34A),
                tr('Build'),
                tr('Build a good habit, like flossing, reading, or exercising')),
            tile(
                1,
                HabitKind.quit,
                Icons.smoke_free_rounded,
                const Color(0xFFFF4F6D),
                tr('Quit'),
                tr('Quit a bad habit, like smoking, drinking, or eating junk food')),
          ],
        ),
      ),
    );
  });
  if (kind != null && context.mounted) {
    Navigator.of(context).push(slideUpRoute(HabitEditor(kind: kind)));
  }
}

// --------------------------------------------------------- month picker
Future<DateTime?> showMonthPicker(BuildContext context, DateTime initial) {
  return showAppDialog<DateTime>(
      context, (ctx) => _MonthPicker(initial: initial));
}

class _MonthPicker extends StatefulWidget {
  final DateTime initial;
  const _MonthPicker({required this.initial});
  @override
  State<_MonthPicker> createState() => _MonthPickerState();
}

class _MonthPickerState extends State<_MonthPicker> {
  late DateTime month = D.monthStart(widget.initial);
  late DateTime sel = widget.initial;
  int dir = 1;

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final s = StoreScope.of(context);
    return DialogCard(
      padding: const EdgeInsets.fromLTRB(16, 22, 16, 14),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Row(
            children: [
              IconButton(
                onPressed: () => setState(() {
                  dir = -1;
                  month = DateTime(month.year, month.month - 1);
                }),
                icon:
                    Icon(Icons.chevron_left_rounded, color: p.muted, size: 32),
              ),
              Expanded(
                child: AnimatedSwitcher(
                  duration: const Duration(milliseconds: 250),
                  child: Row(
                    key: ValueKey(month),
                    mainAxisAlignment: MainAxisAlignment.spaceEvenly,
                    children: [
                      Text(monthName(month.month),
                          style: TextStyle(
                              color: p.text,
                              fontSize: 22,
                              fontWeight: FontWeight.w700)),
                      Text('${month.year}',
                          style: TextStyle(
                              color: p.text,
                              fontSize: 22,
                              fontWeight: FontWeight.w700)),
                    ],
                  ),
                ),
              ),
              IconButton(
                onPressed: () => setState(() {
                  dir = 1;
                  month = DateTime(month.year, month.month + 1);
                }),
                icon:
                    Icon(Icons.chevron_right_rounded, color: p.muted, size: 32),
              ),
            ],
          ),
          const SizedBox(height: 14),
          AnimatedSwitcher(
            duration: const Duration(milliseconds: 320),
            transitionBuilder: (c, a) => FadeTransition(
              opacity: a,
              child: SlideTransition(
                position: Tween(
                        begin: Offset(
                            0.15 * dir * (c.key == ValueKey(month) ? 1 : -1),
                            0),
                        end: Offset.zero)
                    .animate(a),
                child: c,
              ),
            ),
            child: MonthGrid(
              key: ValueKey(month),
              month: month,
              rowHeight: 58,
              cell: (d) {
                final isSel = D.same(d, sel);
                final hs = s.habitsFor(d);
                return Bouncy(
                  onTap: () => setState(() => sel = d),
                  child: AnimatedContainer(
                    duration: const Duration(milliseconds: 250),
                    margin: const EdgeInsets.all(3),
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(14),
                      border: Border.all(
                          color: isSel ? kAccent : Colors.transparent,
                          width: 2),
                      color: isSel ? kAccent.withValues(alpha: 0.1) : null,
                    ),
                    child: Column(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Text('${d.day}',
                            style: TextStyle(
                                color: isSel || D.isToday(d) ? kAccent : p.text,
                                fontSize: 19,
                                fontWeight: FontWeight.w700)),
                        Row(
                          mainAxisAlignment: MainAxisAlignment.center,
                          children: [
                            for (final h in hs.take(4))
                              Container(
                                width: 6,
                                height: 6,
                                margin: const EdgeInsets.all(1),
                                decoration: BoxDecoration(
                                  shape: BoxShape.circle,
                                  color: !d.isAfter(D.today()) &&
                                          s.status(h, d) == DayStatus.success &&
                                          !(h.isQuit && D.isToday(d))
                                      ? Color(h.color)
                                      : null,
                                  border: Border.all(
                                      color: Color(h.color), width: 1.2),
                                ),
                              ),
                          ],
                        ),
                      ],
                    ),
                  ),
                );
              },
            ),
          ),
          const SizedBox(height: 8),
          Row(
            mainAxisAlignment: MainAxisAlignment.end,
            children: [
              TextButton(
                onPressed: () => Navigator.pop(context, D.today()),
                child: Text(tr('TODAY'),
                    style: TextStyle(
                        color: kAccent,
                        fontWeight: FontWeight.w700,
                        fontSize: 16)),
              ),
              const Spacer(),
              TextButton(
                onPressed: () => Navigator.pop(context),
                child: Text(tr('CANCEL'),
                    style: TextStyle(
                        color: kAccent,
                        fontWeight: FontWeight.w600,
                        fontSize: 18)),
              ),
              TextButton(
                onPressed: () => Navigator.pop(context, sel),
                child: Text(tr('OK'),
                    style: TextStyle(
                        color: kAccent,
                        fontWeight: FontWeight.w700,
                        fontSize: 18)),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

// ------------------------------------------------------------ habit slots
Future<void> showSlotsSheet(BuildContext context) {
  return showAppSheet<void>(context, (ctx) {
    final s = StoreScope.of(ctx);
    final p = Pal.of(ctx);
    final prog = s.slotProgress();
    const total = AppStore.slotDays;
    return SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(24, 0, 24, 20),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const SheetHandle(),
            Center(
              child: SizedBox(
                width: 140,
                height: 140,
                child: TweenAnimationBuilder<double>(
                  tween: Tween(begin: 0, end: prog / total),
                  duration: const Duration(milliseconds: 1200),
                  curve: Curves.easeOutCubic,
                  builder: (_, v, __) => CustomPaint(
                    painter: RingPainter(
                        v, kAccent, kAccent.withValues(alpha: 0.15),
                        width: 10),
                    child: Center(
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Icon(Icons.lock_rounded, color: kAccent, size: 34),
                          const SizedBox(height: 4),
                          Text('$prog/$total',
                              style: TextStyle(
                                  color: p.text,
                                  fontSize: 22,
                                  fontWeight: FontWeight.w800)),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
            ),
            const SizedBox(height: 18),
            Text(tr('All {n} slots are in use', {'n': s.settings.habitSlots}),
                textAlign: TextAlign.center,
                style: TextStyle(
                    color: p.text, fontSize: 22, fontWeight: FontWeight.w700)),
            const SizedBox(height: 8),
            Text(
                tr('Complete all your habits 7 days in a row to unlock a new slot.'),
                textAlign: TextAlign.center,
                style: TextStyle(color: p.muted, fontSize: 15, height: 1.4)),
            const SizedBox(height: 18),
            Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                for (var i = 0; i < total; i++)
                  Entrance(
                    delayMs: 60 * i,
                    scale: true,
                    child: Container(
                      width: 34,
                      height: 34,
                      margin: const EdgeInsets.symmetric(horizontal: 4),
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        color: i < prog ? kAccent : p.card2,
                      ),
                      child: Icon(
                          i < prog
                              ? Icons.local_fire_department_rounded
                              : Icons.circle_outlined,
                          size: 18,
                          color: i < prog
                              ? kOnAccent
                              : p.muted.withValues(alpha: 0.5)),
                    ),
                  ),
              ],
            ),
            const SizedBox(height: 22),
            PrimaryButton(label: tr('Got it'), onTap: () => Navigator.pop(ctx)),
          ],
        ),
      ),
    );
  });
}
