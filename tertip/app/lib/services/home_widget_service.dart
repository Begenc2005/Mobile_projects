import 'dart:convert';
import 'dart:math';

import 'package:flutter/foundation.dart';
import 'package:home_widget/home_widget.dart';

import '../core/dates.dart';
import '../core/l10n.dart';
import '../core/store.dart';

/// Bridge between the app and the native Android home screen widget.
///
/// The app writes a JSON snapshot (habit metadata, the schedule for the next
/// two weeks, values, running timers and localized strings). The widget is
/// fully interactive: when the user taps a habit on the home screen, the
/// native code updates its own copy immediately and appends the action to a
/// queue, which the app applies the next time it starts or resumes.
class WidgetService {
  static const _qualified = 'tm.tertip.tertip.TertipWidgetProvider';
  static const _jsonKey = 'tertip_widget_json';
  static const _queueKey = 'tertip_widget_queue';

  static Future<void> update(AppStore s) async {
    if (kIsWeb) return;
    try {
      await HomeWidget.saveWidgetData<String>(
          _jsonKey, jsonEncode(snapshot(s)));
      for (final n in const [
        _qualified,
        'tm.tertip.tertip.ProgressWidgetProvider',
        'tm.tertip.tertip.SingleHabitWidgetProvider',
      ]) {
        await HomeWidget.updateWidget(qualifiedAndroidName: n);
      }
    } catch (e) {
      debugPrint('widget update failed: $e');
    }
  }

  static Map<String, dynamic> snapshot(AppStore s) {
    final today = D.today();
    final habits = <String, dynamic>{};
    for (final h in s.active) {
      habits[h.id] = {
        'n': h.name,
        'c': h.color,
        'e': h.emoji,
        'i': h.initial,
        'q': h.isQuit,
        't': h.effTrack.name,
        'g': h.effTarget,
        'u': h.unit.isEmpty ? tr(h.effTarget == 1 ? 'time' : 'times') : h.unit,
        'st': s.currentStreak(h),
      };
    }
    final days = <String, List<String>>{};
    final values = <String, int>{};
    final skips = <String>[];
    for (var i = -2; i <= 14; i++) {
      final d = D.add(today, i);
      final k = D.key(d);
      final list = s.habitsFor(d);
      days[k] = list.map((h) => h.id).toList();
      if (i <= 0) {
        for (final h in list) {
          final v = s.stored(h, d);
          if (v > 0) values['${h.id}|$k'] = v;
          if (s.isSkipped(h, d)) skips.add('${h.id}|$k');
        }
      }
    }
    final ws = D.weekStart(today);
    return {
      'v': 2,
      'lang': L.lang,
      'accent': s.settings.accent,
      'applied': s.settings.widgetSeq,
      'updated': DateTime.now().millisecondsSinceEpoch,
      'streak': s.perfectStreak(),
      'habits': habits,
      'days': days,
      'values': values,
      'skips': skips,
      'runs': s.runsJson(),
      'wd': [for (var i = 0; i < 7; i++) wdShort(D.add(ws, i).weekday)],
      'wdOrder': [for (var i = 0; i < 7; i++) D.add(ws, i).weekday],
      'months': [for (var m = 1; m <= 12; m++) monthShort(m)],
      'str': {
        'today': tr('Today'),
        'done': tr('{a} of {b} done'),
        'allDone': tr('All done! 🎉'),
        'empty': tr('No habits for today'),
        'sync': tr('Open Tertip once to sync'),
        'more': tr('+{n} more'),
        'clean': tr('Clean'),
        'slipped': tr('Slipped'),
        'completed': tr('Completed'),
        'todo': tr('Tap to complete'),
        'skipped': tr('Skipped'),
        'habits': tr('Habits'),
      },
    };
  }

  /// Applies actions the user made on the widget. Returns true if changed.
  static Future<bool> applyQueue(AppStore s) async {
    if (kIsWeb) return false;
    try {
      final raw = await HomeWidget.getWidgetData<String>(_queueKey);
      if (raw == null || raw.isEmpty) return false;
      final list = (jsonDecode(raw) as List)
          .map((e) => Map<String, dynamic>.from(e as Map))
          .toList()
        ..sort((a, b) =>
            ((a['seq'] ?? 0) as num).compareTo((b['seq'] ?? 0) as num));
      var changed = false;
      var maxSeq = s.settings.widgetSeq;
      for (final a in list) {
        final seq = ((a['seq'] ?? 0) as num).toInt();
        if (seq <= s.settings.widgetSeq) continue;
        changed = s.applyWidgetAction(a) || changed;
        maxSeq = max(maxSeq, seq);
      }
      if (maxSeq != s.settings.widgetSeq) {
        s.settings.widgetSeq = maxSeq;
        s.commit();
      }
      return changed;
    } catch (e) {
      debugPrint('widget queue failed: $e');
      return false;
    }
  }

  static const providers = {
    'list': _qualified,
    'ring': 'tm.tertip.tertip.ProgressWidgetProvider',
    'single': 'tm.tertip.tertip.SingleHabitWidgetProvider',
  };

  static Future<bool> requestPin([String kind = 'list']) async {
    try {
      final ok = await HomeWidget.isRequestPinWidgetSupported() ?? false;
      if (!ok) return false;
      await HomeWidget.requestPinWidget(
          qualifiedAndroidName: providers[kind] ?? _qualified);
      return true;
    } catch (_) {
      return false;
    }
  }
}
