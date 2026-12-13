import 'package:flutter_test/flutter_test.dart';
import 'package:tertip/core/dates.dart';
import 'package:tertip/core/models.dart';
import 'package:tertip/core/store.dart';

void main() {
  test('streaks for daily task habit', () {
    final s = AppStore();
    final today = D.today();
    final h = Habit(id: 'a', name: 'A', start: D.add(today, -10));
    s.habits.add(h);
    for (var i = 1; i <= 4; i++) {
      s.setValue(h, D.add(today, -i), 1, celebrate: false, force: true);
    }
    expect(s.status(h, today), DayStatus.pending);
    expect(s.currentStreak(h), 4);
    s.setValue(h, today, 1, celebrate: false, force: true);
    expect(s.currentStreak(h), 5);
    expect(s.bestStreak(h), 5);
    expect(s.status(h, D.add(today, -6)), DayStatus.fail);
  });

  test('every few days schedule', () {
    final s = AppStore();
    final start = DateTime(2026, 1, 1);
    final h = Habit(
        id: 'b',
        name: 'B',
        start: start,
        repeat: RepeatType.everyFewDays,
        everyDays: 3);
    expect(s.isScheduled(h, start), true);
    expect(s.isScheduled(h, DateTime(2026, 1, 2)), false);
    expect(s.isScheduled(h, DateTime(2026, 1, 4)), true);
  });

  test('weekly flexible quota', () {
    final s = AppStore();
    final ws = D.weekStart(D.add(D.today(), -14));
    final h = Habit(
        id: 'c',
        name: 'C',
        start: ws,
        repeat: RepeatType.weekly,
        timesPerWeek: 2);
    s.habits.add(h);
    s.setValue(h, ws, 1, celebrate: false, force: true);
    s.setValue(h, D.add(ws, 2), 1, celebrate: false, force: true);
    // other days of a satisfied week are neutral
    expect(s.status(h, D.add(ws, 1)), DayStatus.none);
    expect(s.status(h, D.add(ws, 2)), DayStatus.success);
  });

  test('amount target + quit habit', () {
    final s = AppStore();
    final t = D.today();
    final h =
        Habit(id: 'd', name: 'D', start: t, track: TrackType.amount, target: 3);
    s.habits.add(h);
    s.primaryAction(h, t);
    s.primaryAction(h, t);
    expect(s.isDone(h, t), false);
    s.primaryAction(h, t);
    expect(s.isDone(h, t), true);
    final q = Habit(id: 'e', name: 'E', start: t, kind: HabitKind.quit);
    s.habits.add(q);
    expect(s.status(q, t), DayStatus.success);
    s.primaryAction(q, t);
    expect(s.status(q, t), DayStatus.fail);
  });

  test('json roundtrip', () {
    final s = AppStore();
    final t = D.today();
    final h =
        Habit(id: 'f', name: 'F', start: t, reminders: [const Reminder(8, 15)]);
    s.habits.add(h);
    s.setValue(h, t, 1, celebrate: false, force: true);
    final s2 = AppStore();
    expect(s2.importJson(s.exportJson()), true);
    expect(s2.habits.single.reminders.single.label, '08:15');
    expect(s2.isDone(s2.habits.single, t), true);
  });
}
