import 'dart:async';
import 'dart:convert';
import 'dart:math';

import 'package:flutter/widgets.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'dates.dart';
import 'l10n.dart';
import 'models.dart';

enum DayStatus { none, future, pending, success, fail, skipped }

class CelebrationEvent {
  final Habit? habit;
  final bool perfectDay;
  final bool slotUnlocked;
  CelebrationEvent(
      {this.habit, this.perfectDay = false, this.slotUnlocked = false});
}

class _Run {
  final String date; // date key the timer counts for
  final int startedAt; // epoch ms
  _Run(this.date, this.startedAt);
  Map<String, dynamic> toJson() => {'d': date, 's': startedAt};
  factory _Run.fromJson(Map<String, dynamic> j) =>
      _Run(j['d'] as String, j['s'] as int);
}

class AppStore extends ChangeNotifier {
  static const _storageKey = 'tertip_state_v1';

  final List<Habit> habits = [];

  /// habitId -> dateKey -> value
  final Map<String, Map<String, int>> records = {};

  /// habitId -> set of skipped dateKeys
  final Map<String, Set<String>> skips = {};

  final Map<String, _Run> _runs = {};
  Settings settings = Settings();
  bool loaded = false;

  final _events = StreamController<CelebrationEvent>.broadcast();
  Stream<CelebrationEvent> get events => _events.stream;

  /// Hook invoked after state changes are persisted (notifications, widget).
  void Function(AppStore store)? onPersist;

  Timer? _saveTimer;
  Timer? _ticker;
  final Set<String> _celebrated = {};

  // ---------------------------------------------------------------- loading
  Future<void> load() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      final raw = prefs.getString(_storageKey);
      if (raw != null && raw.isNotEmpty) {
        _applyJson(jsonDecode(raw) as Map<String, dynamic>);
      } else {
        _seed();
      }
    } catch (_) {
      _seed();
    }
    D.mondayFirst = settings.mondayFirst;
    // Never lock habits a user already has.
    if (active.length > settings.habitSlots) {
      settings.habitSlots = active.length;
    }
    loaded = true;
    _ensureTicker();
    notifyListeners();
  }

  void _seed() {
    final t = D.today();
    habits.addAll([
      Habit(
        id: newId(),
        name: tr('Reading book'),
        track: TrackType.time,
        target: 3600,
        color: 0xFF2196F3,
        start: t,
        order: 0,
      ),
      Habit(
        id: newId(),
        name: tr('Morning workout'),
        color: 0xFFFF6FAE,
        emoji: '💪',
        start: t,
        order: 2,
        reminders: [const Reminder(7, 30)],
      ),
      Habit(
        id: newId(),
        name: tr('Social media scrolling'),
        kind: HabitKind.quit,
        color: 0xFFE53935,
        emoji: '📵',
        start: t,
        order: 3,
      ),
    ]);
  }

  void _applyJson(Map<String, dynamic> j) {
    habits
      ..clear()
      ..addAll(((j['habits'] as List?) ?? [])
          .map((e) => Habit.fromJson(Map<String, dynamic>.from(e as Map))));
    records.clear();
    final r = (j['records'] as Map?) ?? {};
    r.forEach((k, v) {
      records[k as String] = Map<String, int>.from(
          (v as Map).map((a, b) => MapEntry(a as String, (b as num).toInt())));
    });
    skips.clear();
    final s = (j['skips'] as Map?) ?? {};
    s.forEach((k, v) {
      skips[k as String] = ((v as List).map((e) => e as String)).toSet();
    });
    _runs.clear();
    final ru = (j['runs'] as Map?) ?? {};
    ru.forEach((k, v) {
      _runs[k as String] = _Run.fromJson(Map<String, dynamic>.from(v as Map));
    });
    if (j['settings'] is Map) {
      settings =
          Settings.fromJson(Map<String, dynamic>.from(j['settings'] as Map));
    }
    habits.sort((a, b) => a.order.compareTo(b.order));
  }

  Map<String, dynamic> toJson() => {
        'v': 1,
        'habits': habits.map((e) => e.toJson()).toList(),
        'records': records,
        'skips': skips.map((k, v) => MapEntry(k, v.toList())),
        'runs': _runs.map((k, v) => MapEntry(k, v.toJson())),
        'settings': settings.toJson(),
      };

  String exportJson() =>
      const JsonEncoder.withIndent('  ').convert(toJson()..remove('runs'));

  bool importJson(String raw) {
    try {
      final j = jsonDecode(raw) as Map<String, dynamic>;
      if (j['habits'] is! List) return false;
      _applyJson(j);
      D.mondayFirst = settings.mondayFirst;
      if (active.length > settings.habitSlots) {
        settings.habitSlots = active.length;
      }
      _changed();
      return true;
    } catch (_) {
      return false;
    }
  }

  void resetAll() {
    habits.clear();
    records.clear();
    skips.clear();
    _runs.clear();
    _changed();
  }

  void _changed() {
    notifyListeners();
    _saveTimer?.cancel();
    _saveTimer = Timer(const Duration(milliseconds: 350), _save);
  }

  Future<void> _save() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString(_storageKey, jsonEncode(toJson()));
    } catch (_) {}
    onPersist?.call(this);
  }

  void updateSettings(void Function(Settings s) f) {
    f(settings);
    D.mondayFirst = settings.mondayFirst;
    _changed();
  }

  // ------------------------------------------------------------- habits CRUD
  List<Habit> get active => habits.where((h) => !h.archived).toList();
  List<Habit> get archived => habits.where((h) => h.archived).toList();

  Habit? byId(String id) {
    for (final h in habits) {
      if (h.id == id) return h;
    }
    return null;
  }

  void addHabit(Habit h) {
    h.order = habits.isEmpty ? 0 : habits.map((e) => e.order).reduce(max) + 1;
    habits.add(h);
    _changed();
  }

  void updateHabit(Habit h) {
    final i = habits.indexWhere((e) => e.id == h.id);
    if (i >= 0) habits[i] = h;
    _changed();
  }

  void deleteHabit(String id) {
    habits.removeWhere((e) => e.id == id);
    records.remove(id);
    skips.remove(id);
    _runs.remove(id);
    _changed();
  }

  void setArchived(String id, bool v) {
    final h = byId(id);
    if (h == null) return;
    h.archived = v;
    _runs.remove(id);
    _changed();
  }

  void reorder(List<Habit> visible, int oldIndex, int newIndex) {
    if (newIndex > oldIndex) newIndex -= 1;
    final list = [...visible];
    final item = list.removeAt(oldIndex);
    list.insert(newIndex, item);
    // Keep relative order of habits that weren't visible.
    final orders = list.map((e) => e.order).toList()..sort();
    for (var i = 0; i < list.length; i++) {
      list[i].order = orders[i];
    }
    habits.sort((a, b) => a.order.compareTo(b.order));
    _changed();
  }

  // ---------------------------------------------------------------- values
  int stored(Habit h, DateTime d) => records[h.id]?[D.key(d)] ?? 0;

  int value(Habit h, DateTime d) {
    var v = stored(h, d);
    final run = _runs[h.id];
    if (run != null && run.date == D.key(d)) {
      v += ((DateTime.now().millisecondsSinceEpoch - run.startedAt) / 1000)
          .floor();
    }
    return v;
  }

  bool isRunning(Habit h, DateTime d) => _runs[h.id]?.date == D.key(d);
  bool isRunningAny(Habit h) => _runs.containsKey(h.id);
  bool get anyRunning => _runs.isNotEmpty;

  bool isSkipped(Habit h, DateTime d) =>
      skips[h.id]?.contains(D.key(d)) ?? false;

  bool isDoneValue(Habit h, int v) {
    if (h.isQuit) return v <= 0;
    return v >= h.effTarget;
  }

  bool isDone(Habit h, DateTime d) => isDoneValue(h, value(h, d));

  double progress(Habit h, DateTime d) {
    final v = value(h, d);
    if (h.isQuit) return v > 0 ? 0 : 1;
    return (v / h.effTarget).clamp(0.0, 1.0);
  }

  void setValue(Habit h, DateTime d, int v, {bool celebrate = true}) {
    final wasDone = isDone(h, d);
    final wasPerfect = isPerfectDay(d);
    final m = records.putIfAbsent(h.id, () => {});
    if (v <= 0) {
      m.remove(D.key(d));
    } else {
      m[D.key(d)] = v;
    }
    if (v > 0 || h.isQuit) skips[h.id]?.remove(D.key(d));
    _changed();
    if (celebrate && !h.isQuit && !wasDone && isDone(h, d)) {
      _fireDone(h, d, wasPerfect);
    }
    checkSlotUnlock();
  }

  void _fireDone(Habit h, DateTime d, bool wasPerfect) {
    _celebrated.add('${h.id}|${D.key(d)}');
    final perfect = !wasPerfect && isPerfectDay(d);
    _events.add(CelebrationEvent(habit: h, perfectDay: perfect));
  }

  /// Main action for a card's button.
  void primaryAction(Habit h, DateTime d) {
    if (h.isQuit) {
      setValue(h, d, stored(h, d) > 0 ? 0 : 1);
      return;
    }
    switch (h.effTrack) {
      case TrackType.task:
        setValue(h, d, stored(h, d) >= 1 ? 0 : 1);
        break;
      case TrackType.amount:
        setValue(h, d, stored(h, d) + 1);
        break;
      case TrackType.time:
        toggleTimer(h, d);
        break;
    }
  }

  void toggleTimer(Habit h, DateTime d) {
    final run = _runs[h.id];
    if (run != null) {
      // stop (commit elapsed time into its own day)
      final rd = D.parseKey(run.date) ?? d;
      final elapsed =
          ((DateTime.now().millisecondsSinceEpoch - run.startedAt) / 1000)
              .floor();
      _runs.remove(h.id);
      final m = records.putIfAbsent(h.id, () => {});
      m[run.date] = (m[run.date] ?? 0) + elapsed;
      _changed();
      if (run.date == D.key(d)) return;
      // switching the timer to another day: fallthrough to start
      if (!D.same(rd, d)) {
        _start(h, d);
      }
      return;
    }
    _start(h, d);
  }

  void _start(Habit h, DateTime d) {
    _runs[h.id] = _Run(D.key(d), DateTime.now().millisecondsSinceEpoch);
    skips[h.id]?.remove(D.key(d));
    _ensureTicker();
    _changed();
  }

  void _ensureTicker() {
    if (_runs.isEmpty) {
      _ticker?.cancel();
      _ticker = null;
      return;
    }
    _ticker ??= Timer.periodic(const Duration(seconds: 1), (_) => _tick());
  }

  void _tick() {
    if (_runs.isEmpty) {
      _ensureTicker();
      return;
    }
    for (final e in _runs.entries.toList()) {
      final h = byId(e.key);
      final d = D.parseKey(e.value.date);
      if (h == null || d == null) continue;
      final tag = '${h.id}|${e.value.date}';
      if (!_celebrated.contains(tag) && isDone(h, d)) {
        final wasDone = isDoneValue(h, value(h, d) - 1);
        if (!wasDone) {
          _celebrated.add(tag);
          // Auto-stop when the goal is reached.
          toggleTimer(h, d);
          _events.add(CelebrationEvent(habit: h, perfectDay: isPerfectDay(d)));
        }
      }
    }
    notifyListeners();
  }

  void toggleSkip(Habit h, DateTime d) {
    final s = skips.putIfAbsent(h.id, () => {});
    final k = D.key(d);
    if (!s.remove(k)) {
      s.add(k);
      if (_runs[h.id]?.date == k) _runs.remove(h.id);
    }
    _changed();
  }

  void resetDay(Habit h, DateTime d) {
    records[h.id]?.remove(D.key(d));
    skips[h.id]?.remove(D.key(d));
    if (_runs[h.id]?.date == D.key(d)) _runs.remove(h.id);
    _celebrated.remove('${h.id}|${D.key(d)}');
    _changed();
  }

  // ------------------------------------------------------------ habit slots
  static const slotDays = 7;

  bool get canAddHabit => active.length < settings.habitSlots;

  static const slotRate = 0.85;

  /// (days counted towards the next slot (max 7), completion rate in them).
  /// Window: the last 7 days, never before the last unlock or first habit.
  (int, double) slotStatus() {
    final today = D.today();
    var start = D.add(today, -(slotDays - 1));
    final first = firstDay;
    if (start.isBefore(first)) start = first;
    final since = D.parseKey(settings.slotSince);
    if (since != null && !start.isAfter(since)) start = D.add(since, 1);
    if (start.isAfter(today)) return (0, 0);
    var ok = 0, all = 0;
    for (final h in active) {
      final from = start.isBefore(h.start) ? D.only(h.start) : start;
      final (a, b) = tally(h, from, today);
      ok += a;
      all += a + b;
    }
    final days = (D.between(start, today) + 1).clamp(0, slotDays);
    return (days, all == 0 ? 0.0 : ok / all);
  }

  int slotProgress() => slotStatus().$1;

  /// Unlocks a new habit slot after 7 days with at least 85% completion.
  void checkSlotUnlock() {
    if (active.isEmpty) return;
    final (days, rate) = slotStatus();
    if (days < slotDays || rate < slotRate) return;
    settings.habitSlots++;
    settings.slotSince = D.key(D.today());
    _changed();
    _events.add(CelebrationEvent(slotUnlocked: true));
  }

  // ---------------------------------------------------------- home widget
  /// Persist now (used after applying actions that came from the widget).
  void commit() => _changed();

  Map<String, Map<String, dynamic>> runsJson() =>
      _runs.map((k, v) => MapEntry(k, v.toJson()));

  /// Applies one action recorded by the Android widget while the app was
  /// closed. Returns true if anything changed.
  bool applyWidgetAction(Map<String, dynamic> a) {
    final h = byId((a['id'] ?? '') as String);
    final date = D.parseKey((a['d'] ?? '') as String);
    if (h == null || date == null) return false;
    final op = a['op'] as String? ?? '';
    final ts = ((a['ts'] ?? 0) as num).toInt();
    switch (op) {
      case 'set':
        final v = ((a['v'] ?? 0) as num).toInt();
        final m = records.putIfAbsent(h.id, () => {});
        if (v <= 0) {
          m.remove(D.key(date));
        } else {
          m[D.key(date)] = v;
        }
        skips[h.id]?.remove(D.key(date));
        return true;
      case 'start':
        if (_runs.containsKey(h.id)) return false;
        _runs[h.id] = _Run(
            D.key(date), ts > 0 ? ts : DateTime.now().millisecondsSinceEpoch);
        _ensureTicker();
        return true;
      case 'stop':
        final run = _runs.remove(h.id);
        if (run == null) return false;
        final end = ts > 0 ? ts : DateTime.now().millisecondsSinceEpoch;
        final elapsed = max(0, ((end - run.startedAt) / 1000).floor());
        final m = records.putIfAbsent(h.id, () => {});
        m[run.date] = (m[run.date] ?? 0) + elapsed;
        _ensureTicker();
        return true;
    }
    return false;
  }

  /// Reloads persisted state (e.g. after the widget changed it in background).
  Future<void> reload() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.reload();
      final raw = prefs.getString(_storageKey);
      if (raw != null && raw.isNotEmpty) {
        _applyJson(jsonDecode(raw) as Map<String, dynamic>);
        D.mondayFirst = settings.mondayFirst;
        _ensureTicker();
        notifyListeners();
      }
    } catch (_) {}
  }

  // ------------------------------------------------------------ scheduling
  bool isActive(Habit h, DateTime d) {
    final dd = D.only(d);
    if (dd.isBefore(D.only(h.start))) return false;
    if (h.end != null && dd.isAfter(D.only(h.end!))) return false;
    return true;
  }

  bool isFlexible(Habit h) =>
      h.repeat == RepeatType.weekly || h.repeat == RepeatType.perPeriod;

  bool isScheduled(Habit h, DateTime d) {
    if (h.archived || !isActive(h, d)) return false;
    switch (h.repeat) {
      case RepeatType.weekDays:
        if (!h.weekDays[d.weekday - 1]) return false;
        if (h.everyWeeks <= 1) return true;
        final w = D.between(D.monday(h.start), D.monday(d)) ~/ 7;
        return w % h.everyWeeks == 0;
      case RepeatType.everyFewDays:
        return D.between(h.start, d) % max(1, h.everyDays) == 0;
      case RepeatType.monthly:
        final last = D.daysInMonth(d.year, d.month);
        if (h.monthDays.contains(d.day)) return true;
        return d.day == last && h.monthDays.any((m) => m > last);
      case RepeatType.weekly:
      case RepeatType.perPeriod:
        return true;
    }
  }

  /// [start, endInclusive] of the flexible period containing d.
  (DateTime, DateTime) periodOf(Habit h, DateTime d) {
    if (h.repeat == RepeatType.weekly) {
      final s = D.weekStart(d);
      return (s, D.add(s, 6));
    }
    final len = max(1, h.periodDays);
    final idx = D.between(h.start, d) ~/ len;
    final s = D.add(D.only(h.start), idx * len);
    return (s, D.add(s, len - 1));
  }

  int quotaOf(Habit h) =>
      h.repeat == RepeatType.weekly ? h.timesPerWeek : h.periodTimes;

  int doneInPeriod(Habit h, DateTime d) {
    final (s, e) = periodOf(h, d);
    var c = 0;
    for (final x in D.range(s, e)) {
      if (isActive(h, x) && isDone(h, x)) c++;
    }
    return c;
  }

  DayStatus status(Habit h, DateTime d) {
    final today = D.today();
    final dd = D.only(d);
    if (!isActive(h, dd) || h.archived && dd.isAfter(today)) {
      return DayStatus.none;
    }
    if (dd.isAfter(today)) {
      return isScheduled(h, dd) ? DayStatus.future : DayStatus.none;
    }
    if (isSkipped(h, dd)) return DayStatus.skipped;
    if (h.isQuit) {
      if (!isScheduled(h, dd)) return DayStatus.none;
      return value(h, dd) > 0 ? DayStatus.fail : DayStatus.success;
    }
    if (isFlexible(h)) {
      if (isDone(h, dd)) return DayStatus.success;
      final (s, e) = periodOf(h, dd);
      final quota = quotaOf(h);
      var done = 0;
      for (final x in D.range(s, e)) {
        if (isActive(h, x) && isDone(h, x)) done++;
      }
      if (done >= quota) return DayStatus.none;
      if (!e.isBefore(today)) {
        return D.same(dd, today) ? DayStatus.pending : DayStatus.none;
      }
      return DayStatus.fail;
    }
    if (!isScheduled(h, dd)) return DayStatus.none;
    if (isDone(h, dd)) return DayStatus.success;
    if (D.same(dd, today)) return DayStatus.pending;
    return DayStatus.fail;
  }

  /// Habits visible on day d (ordered).
  List<Habit> habitsFor(DateTime d) =>
      active.where((h) => isScheduled(h, d)).toList();

  // ------------------------------------------------------------- statistics
  int currentStreak(Habit h) {
    var d = D.today();
    var n = 0;
    final start = D.only(h.start);
    var guard = 0;
    while (!d.isBefore(start) && guard < 3660) {
      final s = status(h, d);
      if (s == DayStatus.success) {
        n++;
      } else if (s == DayStatus.fail) {
        break;
      }
      d = D.add(d, -1);
      guard++;
    }
    return n;
  }

  int bestStreak(Habit h) {
    var best = 0, cur = 0;
    final today = D.today();
    var d = D.only(h.start);
    if (today.difference(d).inDays > 3660) d = D.add(today, -3660);
    while (!d.isAfter(today)) {
      final s = status(h, d);
      if (s == DayStatus.success) {
        cur++;
        if (cur > best) best = cur;
      } else if (s == DayStatus.fail) {
        cur = 0;
      }
      d = D.add(d, 1);
    }
    return best;
  }

  /// (successes, failures) between from..to inclusive (clamped to today)
  (int, int) tally(Habit h, DateTime from, DateTime to) {
    var ok = 0, bad = 0;
    final today = D.today();
    final end = to.isAfter(today) ? today : to;
    for (final d in D.range(from, end)) {
      final s = status(h, d);
      if (s == DayStatus.success) ok++;
      if (s == DayStatus.fail) bad++;
    }
    return (ok, bad);
  }

  /// Loop-style habit strength series (0..1) for the last [days] days.
  List<double> strengthSeries(Habit h, int days) {
    final today = D.today();
    final from = D.add(today, -(days - 1));
    var score = 0.0;
    final out = <double>[];
    var d = D.only(h.start);
    if (D.between(d, from) > 400) d = D.add(from, -400);
    const alpha = 0.08;
    while (!d.isAfter(today)) {
      final s = status(h, d);
      if (s == DayStatus.success) score += alpha * (1 - score);
      if (s == DayStatus.fail) score += alpha * (0 - score);
      if (!d.isBefore(from)) out.add(score);
      d = D.add(d, 1);
    }
    while (out.length < days) {
      out.insert(0, 0);
    }
    return out;
  }

  double strength(Habit h) {
    final s = strengthSeries(h, 1);
    return s.isEmpty ? 0 : s.last;
  }

  /// Fraction of successful days per weekday (index 0 = Monday).
  List<double> weekdayActivity(Iterable<Habit> hs, DateTime from, DateTime to) {
    final ok = List<int>.filled(7, 0), all = List<int>.filled(7, 0);
    final today = D.today();
    final end = to.isAfter(today) ? today : to;
    for (final h in hs) {
      final s = from.isBefore(h.start) ? D.only(h.start) : from;
      for (final d in D.range(s, end)) {
        final st = status(h, d);
        if (st == DayStatus.success) {
          ok[d.weekday - 1]++;
          all[d.weekday - 1]++;
        } else if (st == DayStatus.fail || st == DayStatus.pending) {
          all[d.weekday - 1]++;
        }
      }
    }
    return List.generate(7, (i) => all[i] == 0 ? 0 : ok[i] / all[i]);
  }

  /// Ratio of completed habits on a day (null when nothing was due).
  double? dayRatio(DateTime d) {
    var ok = 0, all = 0;
    for (final h in active) {
      final s = status(h, d);
      if (s == DayStatus.success) {
        ok++;
        all++;
      } else if (s == DayStatus.fail || s == DayStatus.pending) {
        all++;
      }
    }
    if (all == 0) return null;
    return ok / all;
  }

  bool isPerfectDay(DateTime d) {
    var any = false;
    for (final h in active) {
      if (h.isQuit) continue;
      final s = status(h, d);
      if (s == DayStatus.pending || s == DayStatus.fail) return false;
      if (s == DayStatus.success) any = true;
    }
    return any;
  }

  int perfectStreak() {
    var d = D.today();
    var n = 0;
    if (!isPerfectDay(d)) d = D.add(d, -1);
    for (var i = 0; i < 3660; i++) {
      final r = dayRatio(d);
      if (r == null) {
        if (_beforeAllHabits(d)) break;
      } else if (isPerfectDay(d)) {
        n++;
      } else {
        break;
      }
      d = D.add(d, -1);
    }
    return n;
  }

  int bestPerfectStreak() {
    if (habits.isEmpty) return 0;
    var d = habits
        .map((h) => D.only(h.start))
        .reduce((a, b) => a.isBefore(b) ? a : b);
    final today = D.today();
    if (D.between(d, today) > 3660) d = D.add(today, -3660);
    var best = 0, cur = 0;
    while (!d.isAfter(today)) {
      final r = dayRatio(d);
      if (r != null) {
        if (isPerfectDay(d)) {
          cur++;
          best = max(best, cur);
        } else if (!D.same(d, today)) {
          cur = 0;
        }
      }
      d = D.add(d, 1);
    }
    return best;
  }

  bool _beforeAllHabits(DateTime d) =>
      habits.every((h) => d.isBefore(D.only(h.start)));

  DateTime get firstDay {
    if (habits.isEmpty) return D.today();
    return habits
        .map((h) => D.only(h.start))
        .reduce((a, b) => a.isBefore(b) ? a : b);
  }
}

class StoreScope extends InheritedNotifier<AppStore> {
  const StoreScope({super.key, required AppStore store, required super.child})
      : super(notifier: store);

  static AppStore of(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<StoreScope>()!.notifier!;

  static AppStore read(BuildContext context) =>
      context.getInheritedWidgetOfExactType<StoreScope>()!.notifier!;
}
