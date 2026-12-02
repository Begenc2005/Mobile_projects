import 'dart:math';

import 'package:flutter/material.dart';

import '../core/dates.dart';
import '../core/l10n.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../ui/common.dart';
import '../ui/pickers.dart';
import '../ui/theme.dart';

class HabitEditor extends StatefulWidget {
  final Habit? habit;
  final HabitKind kind;
  const HabitEditor({super.key, this.habit, this.kind = HabitKind.build});

  @override
  State<HabitEditor> createState() => _HabitEditorState();
}

class _HabitEditorState extends State<HabitEditor>
    with SingleTickerProviderStateMixin {
  late final Habit h = widget.habit?.copy() ??
      Habit(
        id: newId(),
        name: '',
        kind: widget.kind,
        color: widget.kind == HabitKind.quit ? 0xFFE53935 : 0xFF2196F3,
        start: D.today(),
        target: 1,
      );
  late final nameCtl = TextEditingController(text: h.name);
  late final AnimationController _shake = AnimationController(
      vsync: this, duration: const Duration(milliseconds: 500));
  final _focus = FocusNode();
  bool get isNew => widget.habit == null;

  @override
  void initState() {
    super.initState();
    if (isNew) {
      Future.delayed(const Duration(milliseconds: 600), () {
        if (mounted) _focus.requestFocus();
      });
    }
  }

  @override
  void dispose() {
    nameCtl.dispose();
    _shake.dispose();
    _focus.dispose();
    super.dispose();
  }

  Color get color => Color(h.color);

  void _setTrack(TrackType t) {
    setState(() {
      h.track = t;
      if (t == TrackType.task) h.target = 1;
      if (t == TrackType.amount && h.target < 2) h.target = 3;
      if (t == TrackType.time && h.target < 60) h.target = 900;
    });
  }

  void _save() {
    final name = nameCtl.text.trim();
    if (name.isEmpty) {
      Hx.heavy();
      _shake.forward(from: 0);
      _focus.requestFocus();
      return;
    }
    if (h.repeat == RepeatType.weekDays && !h.weekDays.contains(true)) {
      toast(context, tr('Select at least one day'), icon: Icons.info_rounded);
      return;
    }
    if (h.repeat == RepeatType.monthly && h.monthDays.isEmpty) {
      toast(context, tr('Select at least one day'), icon: Icons.info_rounded);
      return;
    }
    h.name = name;
    final s = StoreScope.read(context);
    if (isNew) {
      s.addHabit(h);
    } else {
      s.updateHabit(h);
    }
    Hx.medium();
    Navigator.pop(context, true);
  }

  String _repeatLabel(RepeatType r) => switch (r) {
        RepeatType.weekDays => tr('Selected week days'),
        RepeatType.everyFewDays => tr('Every few days'),
        RepeatType.weekly => tr('Weekly'),
        RepeatType.monthly => tr('Monthly'),
        RepeatType.perPeriod => tr('Multiple days per period'),
      };

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    final bottom = MediaQuery.of(context).padding.bottom;
    return Scaffold(
      backgroundColor: p.scaffold,
      body: SafeArea(
        bottom: false,
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(24, 10, 14, 0),
              child: Row(
                children: [
                  Expanded(
                    child: Text(
                      h.isQuit ? tr('Quit habit') : tr('Habit'),
                      style: TextStyle(
                          color: p.text,
                          fontSize: 22,
                          fontWeight: FontWeight.w700),
                    ),
                  ),
                  CircleIconButton(
                    icon: Icons.close_rounded,
                    size: 56,
                    onTap: () => Navigator.pop(context),
                  ),
                ],
              ),
            ),
            Expanded(
              child: ListView(
                padding: EdgeInsets.fromLTRB(0, 8, 0, 130 + bottom),
                physics: const BouncingScrollPhysics(),
                children: [
                  _nameField(p),
                  Divider(color: p.divider, height: 1, thickness: 1.4),
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 22),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        if (!h.isQuit) ...[
                          Entrance(
                              delayMs: 60, child: SectionLabel(tr('Track'))),
                          Entrance(delayMs: 90, child: _trackSelector(p)),
                          AnimatedSize(
                            duration: const Duration(milliseconds: 350),
                            curve: Curves.easeOutCubic,
                            child: _trackConfig(p),
                          ),
                        ],
                        Entrance(
                            delayMs: 120,
                            child: SectionLabel(tr('Color & emoji'))),
                        Entrance(delayMs: 150, child: _colorEmoji(p)),
                        Entrance(
                            delayMs: 180,
                            child: SectionLabel(tr('Repeatability'))),
                        Entrance(
                          delayMs: 210,
                          child: TileButton(
                            onTap: _pickRepeat,
                            child: Padding(
                              padding:
                                  const EdgeInsets.symmetric(horizontal: 22),
                              child: Row(
                                children: [
                                  Expanded(
                                    child: Text(_repeatLabel(h.repeat),
                                        style: TextStyle(
                                            color: p.text,
                                            fontSize: 19,
                                            fontWeight: FontWeight.w600)),
                                  ),
                                  Icon(Icons.keyboard_arrow_down_rounded,
                                      color: p.text, size: 34),
                                ],
                              ),
                            ),
                          ),
                        ),
                        AnimatedSize(
                          duration: const Duration(milliseconds: 380),
                          curve: Curves.easeOutCubic,
                          child: AnimatedSwitcher(
                            duration: const Duration(milliseconds: 300),
                            child: KeyedSubtree(
                              key: ValueKey(h.repeat),
                              child: _repeatConfig(p),
                            ),
                          ),
                        ),
                        SectionLabel(tr('Reminders')),
                        _reminders(p),
                        SectionLabel(tr('Start at')),
                        TileButton(
                          onTap: () async {
                            final d = await pickDate(context, h.start);
                            if (d != null) setState(() => h.start = d);
                          },
                          child: Row(
                            mainAxisAlignment: MainAxisAlignment.center,
                            children: [
                              Icon(Icons.calendar_month_rounded,
                                  color: color, size: 30),
                              const SizedBox(width: 22),
                              Text(fmtDate(h.start),
                                  style: TextStyle(
                                      color: p.text,
                                      fontSize: 22,
                                      fontWeight: FontWeight.w600)),
                            ],
                          ),
                        ),
                        SectionLabel(tr('End at')),
                        TileButton(
                          onTap: _pickEnd,
                          child: Padding(
                            padding: const EdgeInsets.symmetric(horizontal: 26),
                            child: Row(
                              children: [
                                Icon(
                                    h.end == null
                                        ? Icons.check_rounded
                                        : Icons.event_busy_rounded,
                                    color: h.end == null ? p.text : color,
                                    size: 30),
                                const SizedBox(width: 22),
                                Text(
                                    h.end == null
                                        ? tr('Never')
                                        : fmtDate(h.end!),
                                    style: TextStyle(
                                        color: p.text,
                                        fontSize: 20,
                                        fontWeight: FontWeight.w600)),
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
          ],
        ),
      ),
      bottomNavigationBar: Container(
        padding: EdgeInsets.fromLTRB(22, 12, 22, 14 + bottom),
        decoration: BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [p.bg.withValues(alpha: 0), p.bg, p.bg],
            stops: const [0, 0.35, 1],
          ),
        ),
        child: PrimaryButton(
          label: tr('Save'),
          color: color,
          onTap: _save,
        ),
      ),
      extendBody: true,
    );
  }

  Widget _nameField(Pal p) {
    return AnimatedBuilder(
      animation: _shake,
      builder: (_, child) => Transform.translate(
        offset: Offset(sin(_shake.value * pi * 6) * 14 * (1 - _shake.value), 0),
        child: child,
      ),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(24, 16, 24, 16),
        child: TextField(
          controller: nameCtl,
          focusNode: _focus,
          textCapitalization: TextCapitalization.sentences,
          style: TextStyle(
              color: p.text, fontSize: 32, fontWeight: FontWeight.w600),
          cursorColor: kAccent,
          onChanged: (_) => setState(() {}),
          decoration: InputDecoration(
            border: InputBorder.none,
            hintText: tr('Name'),
            hintStyle: TextStyle(color: p.muted, fontWeight: FontWeight.w600),
          ),
        ),
      ),
    );
  }

  Widget _trackSelector(Pal p) {
    final items = [
      (TrackType.task, Icons.check_circle_outline_rounded, tr('Task')),
      (TrackType.amount, Icons.format_list_numbered_rounded, tr('Amount')),
      (TrackType.time, Icons.schedule_rounded, tr('Time')),
    ];
    final idx = TrackType.values.indexOf(h.track);
    return SizedBox(
      height: 104,
      child: LayoutBuilder(builder: (context, c) {
        final w = c.maxWidth / 3;
        return Stack(
          children: [
            AnimatedPositioned(
              duration: const Duration(milliseconds: 420),
              curve: Curves.easeOutBack,
              left: idx * w,
              top: 0,
              bottom: 0,
              width: w,
              child: Container(
                decoration: BoxDecoration(
                  color: p.card,
                  borderRadius: BorderRadius.circular(20),
                  border: Border.all(color: color.withValues(alpha: 0.4)),
                ),
              ),
            ),
            Row(
              children: [
                for (final it in items)
                  Expanded(
                    child: Bouncy(
                      onTap: () => _setTrack(it.$1),
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          AnimatedScale(
                            scale: h.track == it.$1 ? 1.12 : 1,
                            duration: const Duration(milliseconds: 300),
                            child: Icon(it.$2,
                                size: 38,
                                color: h.track == it.$1 ? color : p.muted),
                          ),
                          const SizedBox(height: 6),
                          Text(it.$3,
                              style: TextStyle(
                                  color: h.track == it.$1 ? p.text : p.muted,
                                  fontSize: 18,
                                  fontWeight: FontWeight.w600)),
                        ],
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

  Widget _trackConfig(Pal p) {
    if (h.track == TrackType.task) {
      return const SizedBox(width: double.infinity);
    }
    final isAmount = h.track == TrackType.amount;
    final label = isAmount
        ? '${h.target} ${h.unit.isEmpty ? (h.target == 1 ? tr('time') : tr('times')) : h.unit}'
        : fmtDurationShort(h.target);
    return Padding(
      padding: const EdgeInsets.only(top: 14),
      child: TileButton(
        height: 76,
        onTap: () async {
          if (isAmount) {
            final r = await showAmountSheet(context, h.target, h.unit);
            if (r != null) {
              setState(() {
                h.target = r.$1;
                h.unit = r.$2;
              });
            }
          } else {
            final r = await showTimeSheet(context, h.target);
            if (r != null) setState(() => h.target = r);
          }
        },
        child: Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Icon(isAmount ? Icons.repeat_rounded : Icons.schedule_rounded,
                color: p.muted, size: 30),
            const SizedBox(width: 14),
            AnimatedSwitcher(
              duration: const Duration(milliseconds: 300),
              child: Text(label,
                  key: ValueKey(label),
                  style: TextStyle(
                      color: p.text,
                      fontSize: 26,
                      fontWeight: FontWeight.w600)),
            ),
          ],
        ),
      ),
    );
  }

  Widget _colorEmoji(Pal p) {
    return Row(
      children: [
        Expanded(
          child: Bouncy(
            onTap: () async {
              final c = await showColorDialog(context, h.color);
              if (c != null) setState(() => h.color = c);
            },
            child: AnimatedContainer(
              duration: const Duration(milliseconds: 450),
              height: 76,
              decoration: BoxDecoration(
                color: color,
                borderRadius: BorderRadius.circular(18),
                boxShadow: [
                  BoxShadow(
                      color: color.withValues(alpha: 0.35), blurRadius: 16)
                ],
              ),
              child: Icon(Icons.water_drop_rounded,
                  color: onColor(color).withValues(alpha: 0.85), size: 34),
            ),
          ),
        ),
        const SizedBox(width: 18),
        Expanded(
          child: TileButton(
            height: 76,
            onTap: () async {
              final e = await showEmojiDialog(context, h.emoji);
              if (e != null) setState(() => h.emoji = e);
            },
            child: AnimatedSwitcher(
              duration: const Duration(milliseconds: 400),
              transitionBuilder: (c, a) => ScaleTransition(
                  scale: CurvedAnimation(parent: a, curve: Curves.elasticOut),
                  child: c),
              child: Text(h.emoji.isEmpty ? '-' : h.emoji,
                  key: ValueKey(h.emoji),
                  style: TextStyle(
                      color: p.text,
                      fontSize: h.emoji.isEmpty ? 28 : 36,
                      fontWeight: FontWeight.w700)),
            ),
          ),
        ),
      ],
    );
  }

  Future<void> _pickRepeat() async {
    final r = await showOptionsSheet<RepeatType>(
      context,
      title: tr('Repeatability'),
      selected: h.repeat,
      options: [
        SheetOption(RepeatType.weekDays, tr('Selected week days')),
        SheetOption(RepeatType.everyFewDays, tr('Every few days'),
            subtitle: tr('e.g. every 2nd or 3rd day')),
        SheetOption(RepeatType.weekly, tr('Weekly'),
            subtitle: tr('Any days, a number of times per week')),
        SheetOption(RepeatType.monthly, tr('Monthly'),
            subtitle: tr('Specific days of the month')),
        SheetOption(RepeatType.perPeriod, tr('Multiple days per period'),
            subtitle: tr('e.g. 3 days in every 10 days')),
      ],
    );
    if (r != null) setState(() => h.repeat = r);
  }

  Widget _stepper(Pal p, String label, int value, int minV, int maxV,
      ValueChanged<int> onChanged) {
    return Container(
      margin: const EdgeInsets.only(top: 12),
      height: 72,
      padding: const EdgeInsets.symmetric(horizontal: 10),
      decoration: BoxDecoration(
        color: p.card,
        borderRadius: BorderRadius.circular(18),
      ),
      child: Row(
        children: [
          CircleIconButton(
            icon: Icons.remove_rounded,
            bg: color.withValues(alpha: 0.18),
            fg: color,
            onTap: () => onChanged(max(minV, value - 1)),
          ),
          Expanded(
            child: AnimatedSwitcher(
              duration: const Duration(milliseconds: 220),
              transitionBuilder: (c, a) => ScaleTransition(
                  scale: a, child: FadeTransition(opacity: a, child: c)),
              child: Text(
                label,
                key: ValueKey(label),
                textAlign: TextAlign.center,
                style: TextStyle(
                    color: p.text, fontSize: 19, fontWeight: FontWeight.w600),
              ),
            ),
          ),
          CircleIconButton(
            icon: Icons.add_rounded,
            bg: color.withValues(alpha: 0.18),
            fg: color,
            onTap: () => onChanged(min(maxV, value + 1)),
          ),
        ],
      ),
    );
  }

  Widget _repeatConfig(Pal p) {
    switch (h.repeat) {
      case RepeatType.weekDays:
        final order = D.weekOrder();
        return Column(
          children: [
            const SizedBox(height: 18),
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                for (final w in order)
                  Bouncy(
                    onTap: () =>
                        setState(() => h.weekDays[w - 1] = !h.weekDays[w - 1]),
                    child: AnimatedContainer(
                      duration: const Duration(milliseconds: 300),
                      curve: Curves.easeOutBack,
                      width: 46,
                      height: 46,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        color: h.weekDays[w - 1] ? color : p.card,
                        boxShadow: h.weekDays[w - 1]
                            ? [
                                BoxShadow(
                                    color: color.withValues(alpha: 0.4),
                                    blurRadius: 10)
                              ]
                            : null,
                      ),
                      alignment: Alignment.center,
                      child: Text(wdLetter(w),
                          style: TextStyle(
                              color:
                                  h.weekDays[w - 1] ? onColor(color) : p.muted,
                              fontSize: 19,
                              fontWeight: FontWeight.w600)),
                    ),
                  ),
              ],
            ),
            const SizedBox(height: 16),
            TileButton(
              onTap: () async {
                final r = await showOptionsSheet<int>(
                  context,
                  title: tr('Repeat'),
                  selected: h.everyWeeks,
                  options: [
                    for (var i = 1; i <= 6; i++)
                      SheetOption(
                          i,
                          i == 1
                              ? tr('Every week')
                              : tr('Every {n} weeks', {'n': i})),
                  ],
                );
                if (r != null) setState(() => h.everyWeeks = r);
              },
              child: Row(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  Icon(Icons.repeat_rounded, color: p.muted, size: 30),
                  const SizedBox(width: 14),
                  Text(
                      h.everyWeeks == 1
                          ? tr('Every week')
                          : tr('Every {n} weeks', {'n': h.everyWeeks}),
                      style: TextStyle(
                          color: p.text,
                          fontSize: 24,
                          fontWeight: FontWeight.w600)),
                ],
              ),
            ),
          ],
        );
      case RepeatType.everyFewDays:
        return _stepper(p, tr('Every {n} days', {'n': h.everyDays}),
            h.everyDays, 2, 60, (v) => setState(() => h.everyDays = v));
      case RepeatType.weekly:
        return _stepper(p, tr('{n} times per week', {'n': h.timesPerWeek}),
            h.timesPerWeek, 1, 7, (v) => setState(() => h.timesPerWeek = v));
      case RepeatType.monthly:
        return Padding(
          padding: const EdgeInsets.only(top: 14),
          child: Wrap(
            spacing: 8,
            runSpacing: 8,
            alignment: WrapAlignment.center,
            children: [
              for (var d = 1; d <= 31; d++)
                Bouncy(
                  onTap: () => setState(() {
                    if (!h.monthDays.remove(d)) h.monthDays.add(d);
                  }),
                  child: AnimatedContainer(
                    duration: const Duration(milliseconds: 250),
                    width: 42,
                    height: 42,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      color: h.monthDays.contains(d) ? color : p.card,
                    ),
                    alignment: Alignment.center,
                    child: Text('$d',
                        style: TextStyle(
                            color: h.monthDays.contains(d)
                                ? onColor(color)
                                : p.muted,
                            fontWeight: FontWeight.w600)),
                  ),
                ),
            ],
          ),
        );
      case RepeatType.perPeriod:
        return Column(
          children: [
            _stepper(p, tr('{n} days', {'n': h.periodTimes}), h.periodTimes, 1,
                h.periodDays, (v) => setState(() => h.periodTimes = v)),
            _stepper(p, tr('in every {n} days', {'n': h.periodDays}),
                h.periodDays, 2, 90, (v) {
              setState(() {
                h.periodDays = v;
                h.periodTimes = min(h.periodTimes, v);
              });
            }),
          ],
        );
    }
  }

  Widget _reminders(Pal p) {
    return Column(
      children: [
        for (final r in h.reminders)
          Padding(
            key: ValueKey(r.label),
            padding: const EdgeInsets.only(bottom: 10),
            child: Entrance(
              dy: 10,
              child: Container(
                height: 64,
                padding: const EdgeInsets.symmetric(horizontal: 20),
                decoration: BoxDecoration(
                  color: p.card,
                  borderRadius: BorderRadius.circular(18),
                ),
                child: Row(
                  children: [
                    Icon(Icons.notifications_active_rounded, color: color),
                    const SizedBox(width: 14),
                    Expanded(
                      child: Text(r.label,
                          style: TextStyle(
                              color: p.text,
                              fontSize: 22,
                              fontWeight: FontWeight.w600)),
                    ),
                    Bouncy(
                      onTap: () => setState(() => h.reminders.remove(r)),
                      child: Padding(
                        padding: const EdgeInsets.all(6),
                        child: Icon(Icons.close_rounded, color: p.muted),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        TileButton(
          onTap: () async {
            final t =
                await pickTime(context, const TimeOfDay(hour: 9, minute: 0));
            if (t != null) {
              final r = Reminder(t.hour, t.minute);
              if (!h.reminders.contains(r)) {
                setState(() {
                  h.reminders.add(r);
                  h.reminders.sort((a, b) => a.minutes.compareTo(b.minutes));
                });
              }
            }
          },
          child: Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Container(
                width: 36,
                height: 36,
                decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    color: color.withValues(alpha: 0.25)),
                child: Icon(Icons.add_alarm_rounded, color: color, size: 20),
              ),
              const SizedBox(width: 14),
              Text(tr('Add custom reminder'),
                  style: TextStyle(
                      color: p.text.withValues(alpha: 0.8),
                      fontSize: 19,
                      fontWeight: FontWeight.w500)),
            ],
          ),
        ),
      ],
    );
  }

  Future<void> _pickEnd() async {
    final r = await showOptionsSheet<String>(
      context,
      title: tr('End at'),
      selected: h.end == null ? 'never' : 'date',
      options: [
        SheetOption('never', tr('Never'), icon: Icons.all_inclusive_rounded),
        SheetOption('date', tr('On specific date'), icon: Icons.event_rounded),
      ],
    );
    if (r == 'never') setState(() => h.end = null);
    if (r == 'date' && mounted) {
      final d = await pickDate(context, h.end ?? D.add(D.today(), 30),
          first: h.start);
      if (d != null) setState(() => h.end = d);
    }
  }
}
