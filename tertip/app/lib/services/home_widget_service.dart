import 'package:flutter/foundation.dart';
import 'package:home_widget/home_widget.dart';

import '../core/dates.dart';
import '../core/l10n.dart';
import '../core/store.dart';

class WidgetService {
  static const _android = 'TertipWidgetProvider';

  static Future<void> update(AppStore s) async {
    if (kIsWeb) return;
    try {
      final today = D.today();
      final list = s.habitsFor(today);
      final done =
          list.where((h) => s.status(h, today) == DayStatus.success).length;
      final lines = list.take(6).map((h) {
        final ok = s.status(h, today) == DayStatus.success;
        final icon = h.emoji.isNotEmpty ? h.emoji : '•';
        return '${ok ? '✅' : '⬜'}  $icon ${h.name}';
      }).join('\n');
      await HomeWidget.saveWidgetData<String>('title', tr('Today'));
      await HomeWidget.saveWidgetData<String>(
          'count', list.isEmpty ? '—' : '$done/${list.length}');
      await HomeWidget.saveWidgetData<int>(
          'percent', list.isEmpty ? 0 : (done * 100 ~/ list.length));
      await HomeWidget.saveWidgetData<String>(
          'lines', lines.isEmpty ? tr('No habits for today') : lines);
      await HomeWidget.saveWidgetData<String>(
          'streak', '🔥 ${s.perfectStreak()}');
      await HomeWidget.updateWidget(androidName: _android);
    } catch (e) {
      debugPrint('widget update failed: $e');
    }
  }

  static Future<bool> requestPin() async {
    try {
      final ok = await HomeWidget.isRequestPinWidgetSupported() ?? false;
      if (!ok) return false;
      await HomeWidget.requestPinWidget(androidName: _android);
      return true;
    } catch (_) {
      return false;
    }
  }
}
