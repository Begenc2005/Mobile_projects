import 'package:flutter/foundation.dart';
import '../ui/theme.dart';
import 'package:flutter/painting.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_timezone/flutter_timezone.dart';
import 'package:timezone/data/latest_all.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

import '../core/l10n.dart';
import '../core/dates.dart';
import '../core/models.dart';
import '../core/store.dart';

class Notifier {
  static final _p = FlutterLocalNotificationsPlugin();
  static bool _ready = false;

  static Future<void> init() async {
    if (kIsWeb) return;
    try {
      tzdata.initializeTimeZones();
      try {
        final info = await FlutterTimezone.getLocalTimezone();
        tz.setLocalLocation(tz.getLocation(info.identifier));
      } catch (_) {
        tz.setLocalLocation(tz.UTC);
      }
      await _p.initialize(
        settings: const InitializationSettings(
          android: AndroidInitializationSettings('@mipmap/ic_launcher'),
        ),
      );
      _ready = true;
    } catch (e) {
      debugPrint('notifications init failed: $e');
    }
  }

  static AndroidFlutterLocalNotificationsPlugin? get _android =>
      _p.resolvePlatformSpecificImplementation<
          AndroidFlutterLocalNotificationsPlugin>();

  static Future<bool> requestPermission() async {
    if (!_ready) return false;
    try {
      return await _android?.requestNotificationsPermission() ?? true;
    } catch (_) {
      return false;
    }
  }

  static NotificationDetails _details(Color color) => NotificationDetails(
        android: AndroidNotificationDetails(
          'tertip_reminders',
          tr('Habit reminders'),
          channelDescription: tr('Reminders for your habits'),
          importance: Importance.high,
          priority: Priority.high,
          color: color,
        ),
      );

  static Future<void> test() async {
    if (!_ready) return;
    try {
      await _p.show(
        id: 99999,
        title: tr('Tertip is ready! 🔥'),
        body: tr('Notifications are working perfectly.'),
        notificationDetails: _details(kAccent),
      );
    } catch (e) {
      debugPrint('test notification failed: $e');
    }
  }

  static tz.TZDateTime _next(int weekday, int hour, int minute) {
    final now = tz.TZDateTime.now(tz.local);
    var d = tz.TZDateTime(tz.local, now.year, now.month, now.day, hour, minute);
    if (weekday > 0) {
      while (d.weekday != weekday || !d.isAfter(now)) {
        d = d.add(const Duration(days: 1));
      }
    } else if (!d.isAfter(now)) {
      d = d.add(const Duration(days: 1));
    }
    return d;
  }

  /// Cancels everything and schedules all reminders again.
  static Future<void> rescheduleAll(AppStore s) async {
    await reschedule(s.habits, s.settings.notifications);
    await smart(s);
  }

  /// Evening summary ("3 habits left") + streak-at-risk warning, scheduled
  /// one-shot for today and the next 6 days (refreshed on every change).
  static Future<void> smart(AppStore s) async {
    if (!_ready) return;
    try {
      for (var i = 0; i < 7; i++) {
        await _p.cancel(id: 50000 + i);
      }
      if (!s.settings.notifications || !s.settings.smartReminders) return;
      final now = tz.TZDateTime.now(tz.local);
      for (var i = 0; i < 7; i++) {
        final d = D.add(D.today(), i);
        final at = tz.TZDateTime(tz.local, d.year, d.month, d.day,
            s.settings.smartHour, s.settings.smartMinute);
        if (!at.isAfter(now)) continue;
        final list = s.habitsFor(d).where((h) => !h.isQuit).toList();
        final left = i == 0
            ? list.where((h) => s.status(h, d) == DayStatus.pending).length
            : list.length;
        if (left == 0) continue;
        final streak = i == 0 ? s.perfectStreak() : 0;
        var habitStreak = 0;
        if (i == 0) {
          for (final h in list) {
            if (s.status(h, d) == DayStatus.pending) {
              final c = s.currentStreak(h);
              if (c > habitStreak) habitStreak = c;
            }
          }
        }
        final risk = streak > 0 ? streak : habitStreak;
        await _p.zonedSchedule(
          id: 50000 + i,
          title: tr('{n} habits left today', {'n': left}),
          body: risk >= 2
              ? tr('Your {n}-day streak is at risk! 🔥', {'n': risk})
              : tr('Finish them before the day ends 💪'),
          scheduledDate: at,
          notificationDetails: _details(kAccent),
          androidScheduleMode: AndroidScheduleMode.inexactAllowWhileIdle,
        );
      }
    } catch (e) {
      debugPrint('smart reminders failed: $e');
    }
  }

  static Future<void> reschedule(List<Habit> habits, bool enabled) async {
    if (!_ready) return;
    try {
      await _p.cancelAll();
      if (!enabled) return;
      var id = 1;
      for (final h in habits) {
        if (h.archived || h.reminders.isEmpty) continue;
        final color = Color(h.color);
        final title = h.emoji.isEmpty ? h.name : '${h.emoji} ${h.name}';
        final body = h.isQuit
            ? tr('Stay strong today! You can do it 💪')
            : tr("It's time for your habit. Keep the streak alive! 🔥");
        for (final r in h.reminders) {
          final perWeekday = h.repeat == RepeatType.weekDays &&
              h.everyWeeks == 1 &&
              h.weekDays.contains(false);
          if (perWeekday) {
            for (var w = 1; w <= 7; w++) {
              if (!h.weekDays[w - 1]) continue;
              await _p.zonedSchedule(
                id: id++,
                title: title,
                body: body,
                scheduledDate: _next(w, r.hour, r.minute),
                notificationDetails: _details(color),
                androidScheduleMode: AndroidScheduleMode.inexactAllowWhileIdle,
                matchDateTimeComponents: DateTimeComponents.dayOfWeekAndTime,
              );
            }
          } else {
            await _p.zonedSchedule(
              id: id++,
              title: title,
              body: body,
              scheduledDate: _next(0, r.hour, r.minute),
              notificationDetails: _details(color),
              androidScheduleMode: AndroidScheduleMode.inexactAllowWhileIdle,
              matchDateTimeComponents: DateTimeComponents.time,
            );
          }
        }
      }
    } catch (e) {
      debugPrint('reschedule failed: $e');
    }
  }
}
