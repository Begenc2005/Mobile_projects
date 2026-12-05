import 'dart:async';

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
            const SizedBox(height: 10),
            WeekStrip(selected: selected, onSelect: select),
            const SizedBox(height: 14),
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
                      : ListView.builder(
                          padding: const EdgeInsets.only(bottom: 150, top: 4),
                          physics: const BouncingScrollPhysics(
                              parent: AlwaysScrollableScrollPhysics()),
                          itemCount: list.length,
                          itemBuilder: (_, i) => Entrance(
                            key: ValueKey('${list[i].id}${D.key(selected)}'),
                            delayMs: 50 * i,
                            dy: 30,
                            child: HabitCard(habit: list[i], date: selected),
                          ),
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

// ------------------------------------------------------------------ header
class _Header extends StatelessWidget {
  final DateTime date;
  final VoidCallback onCalendar;
  final VoidCallback onToday;
  const _Header(
      {required this.date, required this.onCalendar, required this.onToday});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final s = StoreScope.of(context);
    final streak = s.perfectStreak();
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 14, 16, 4),
      child: Row(
        children: [
          Bouncy(
            onTap: onCalendar,
            child: Padding(
              padding: EdgeInsets.all(8),
              child:
                  Icon(Icons.calendar_today_rounded, color: kAccent, size: 30),
            ),
          ),
          Expanded(
            child: GestureDetector(
              onTap: onToday,
              child: AnimatedSwitcher(
                duration: const Duration(milliseconds: 350),
                transitionBuilder: (c, a) => FadeTransition(
                  opacity: a,
                  child: SlideTransition(
                    position:
                        Tween(begin: const Offset(0, -0.4), end: Offset.zero)
                            .animate(a),
                    child: c,
                  ),
                ),
                child: Column(
                  key:
                      ValueKey('${date.year}-${date.month}-${D.isToday(date)}'),
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    FittedBox(
                      fit: BoxFit.scaleDown,
                      child: Text(
                        '${monthName(date.month)} ${date.year}',
                        maxLines: 1,
                        softWrap: false,
                        textAlign: TextAlign.center,
                        style: TextStyle(
                            color: p.text,
                            fontSize: 24,
                            fontWeight: FontWeight.w700),
                      ),
                    ),
                    if (!D.isToday(date))
                      Text(tr('Tap to go to today'),
                          style: TextStyle(
                              color: kAccent.withValues(alpha: 0.85),
                              fontSize: 11,
                              fontWeight: FontWeight.w600)),
                  ],
                ),
              ),
            ),
          ),
          Bouncy(
            onTap: () => showStreakSheet(context),
            child: Padding(
              padding: const EdgeInsets.all(6),
              child: Stack(
                clipBehavior: Clip.none,
                children: [
                  const _Flame(size: 34),
                  if (streak > 0)
                    Positioned(
                      right: -6,
                      bottom: -2,
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                            horizontal: 5, vertical: 1),
                        decoration: BoxDecoration(
                          color: p.bg,
                          borderRadius: BorderRadius.circular(8),
                          border: Border.all(color: kAccent, width: 1.2),
                        ),
                        child: Text('$streak',
                            style: TextStyle(
                                color: kAccent,
                                fontSize: 10,
                                fontWeight: FontWeight.w800)),
                      ),
                    ),
                ],
              ),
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
      height: 118,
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
      padding: const EdgeInsets.symmetric(horizontal: 8),
      child: LayoutBuilder(builder: (context, c) {
        final w = c.maxWidth / 7;
        return Stack(
          children: [
            AnimatedPositioned(
              duration: const Duration(milliseconds: 520),
              curve: Curves.easeOutBack,
              left: (inWeek ? selIdx : 3) * w + (w - 58) / 2,
              top: 0,
              child: AnimatedOpacity(
                opacity: inWeek ? 1 : 0,
                duration: const Duration(milliseconds: 250),
                child: Container(
                  width: 58,
                  height: 94,
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [kAccentLight, kAccent],
                    ),
                    borderRadius: BorderRadius.circular(30),
                    boxShadow: [
                      BoxShadow(
                          color: kAccent.withValues(alpha: 0.35),
                          blurRadius: 18,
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
    final ratio = store.dayRatio(date) ?? 0;
    final perfect = !date.isAfter(D.today()) && store.isPerfectDay(date);
    return Bouncy(
      onTap: onTap,
      haptic: false,
      child: Column(
        children: [
          const SizedBox(height: 10),
          AnimatedDefaultTextStyle(
            duration: const Duration(milliseconds: 300),
            style: TextStyle(
              fontFamily: 'Poppins',
              fontFamilyFallback: kFontFallback,
              color: selected ? kOnAccent : (today ? kAccent : p.text),
              fontSize: 16,
              fontWeight: selected || today ? FontWeight.w700 : FontWeight.w500,
            ),
            child: Text(wdShort(date.weekday)),
          ),
          const SizedBox(height: 6),
          SizedBox(
            width: 50,
            height: 50,
            child: Stack(
              alignment: Alignment.center,
              children: [
                AnimatedContainer(
                  duration: const Duration(milliseconds: 300),
                  width: selected ? 44 : 48,
                  height: selected ? 44 : 48,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    color: selected
                        ? (p.dark ? const Color(0xFF0B0F16) : Colors.white)
                        : perfect
                            ? kAccent.withValues(alpha: 0.28)
                            : p.dayCircle,
                  ),
                ),
                if (!date.isAfter(D.today()) && ratio > 0)
                  Positioned.fill(
                    child: TweenAnimationBuilder<double>(
                      tween: Tween(end: ratio),
                      duration: const Duration(milliseconds: 700),
                      curve: Curves.easeOutCubic,
                      builder: (_, v, __) => CustomPaint(
                        painter: RingPainter(v, selected ? kOnAccent : kAccent,
                            Colors.transparent,
                            width: 2.6),
                      ),
                    ),
                  ),
                Text(
                  '${date.day}',
                  style: TextStyle(
                    color: selected || today ? kAccent : p.text,
                    fontSize: 19,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 6),
          SizedBox(
            height: 10,
            child: Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                for (final h in habits.take(5))
                  _Dot(
                    color: Color(h.color),
                    filled: !date.isAfter(D.today()) &&
                        store.status(h, date) == DayStatus.success &&
                        !(h.isQuit && D.isToday(date)),
                    onPill: selected,
                  ),
                if (habits.length > 5)
                  Text('+',
                      style: TextStyle(color: p.muted, fontSize: 9, height: 1)),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _Dot extends StatelessWidget {
  final Color color;
  final bool filled;
  final bool onPill;
  const _Dot({required this.color, required this.filled, required this.onPill});
  @override
  Widget build(BuildContext context) {
    return AnimatedContainer(
      duration: const Duration(milliseconds: 400),
      curve: Curves.easeOutBack,
      width: filled ? 8.5 : 7.5,
      height: filled ? 8.5 : 7.5,
      margin: const EdgeInsets.symmetric(horizontal: 1),
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        color: filled ? color : Colors.transparent,
        border: Border.all(
            color: onPill && !filled ? shade(color, -0.1) : color, width: 1.5),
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
    return Container(
      height: 112 + bottom,
      padding: EdgeInsets.only(bottom: bottom),
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            p.bg.withValues(alpha: 0),
            p.bg.withValues(alpha: Pal.glow ? 0.6 : 0.95),
            p.bg.withValues(alpha: Pal.glow ? 0.8 : 1),
          ],
          stops: const [0, 0.45, 1],
        ),
      ),
      child: Row(
        mainAxisAlignment: MainAxisAlignment.spaceAround,
        children: [
          Bouncy(
            onTap: onStats,
            child: Padding(
              padding: EdgeInsets.all(14),
              child: Icon(Icons.bar_chart_rounded, color: kAccent, size: 36),
            ),
          ),
          _Fab(onTap: onAdd),
          Bouncy(
            onTap: onSettings,
            child: Padding(
              padding: EdgeInsets.all(14),
              child: Icon(Icons.settings_rounded, color: kAccent, size: 34),
            ),
          ),
        ],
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
        width: 80,
        height: 80,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          gradient: LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [kAccentLight, kAccentDeep],
          ),
          boxShadow: [
            BoxShadow(
                color: kAccent.withValues(alpha: 0.45),
                blurRadius: 24,
                offset: const Offset(0, 8)),
          ],
        ),
        child: AnimatedRotation(
          turns: turns,
          duration: const Duration(milliseconds: 500),
          curve: Curves.easeOutBack,
          child: Icon(Icons.add_rounded, color: kOnAccent, size: 46),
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
              decoration: BoxDecoration(
                color: p.card,
                borderRadius: BorderRadius.circular(30),
              ),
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
    final (prog, rate) = s.slotStatus();
    const total = AppStore.slotDays;
    final good = rate >= AppStore.slotRate;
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
                          Text('${(rate * 100).round()}%',
                              style: TextStyle(
                                  color: good ? kAccent : p.text,
                                  fontSize: 24,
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
            Text(tr('Reach 85% completion over 7 days to unlock a new slot.'),
                textAlign: TextAlign.center,
                style: TextStyle(color: p.muted, fontSize: 15, height: 1.4)),
            const SizedBox(height: 18),
            Text(tr('Day {a} of {b}', {'a': prog, 'b': total}),
                textAlign: TextAlign.center,
                style: TextStyle(
                    color: kAccent, fontSize: 14, fontWeight: FontWeight.w700)),
            const SizedBox(height: 14),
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
