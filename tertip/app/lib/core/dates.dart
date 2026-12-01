/// Date helpers that are safe across DST changes (always build dates from
/// y/m/d components instead of adding Durations).
class D {
  static bool mondayFirst = true;

  static DateTime only(DateTime d) => DateTime(d.year, d.month, d.day);

  static DateTime today() => only(DateTime.now());

  static DateTime add(DateTime d, int days) =>
      DateTime(d.year, d.month, d.day + days);

  static String key(DateTime d) =>
      '${d.year.toString().padLeft(4, '0')}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

  static DateTime? parseKey(String k) {
    final p = k.split('-');
    if (p.length != 3) return null;
    final y = int.tryParse(p[0]),
        m = int.tryParse(p[1]),
        d = int.tryParse(p[2]);
    if (y == null || m == null || d == null) return null;
    return DateTime(y, m, d);
  }

  static int between(DateTime a, DateTime b) =>
      DateTime.utc(b.year, b.month, b.day)
          .difference(DateTime.utc(a.year, a.month, a.day))
          .inDays;

  static bool same(DateTime a, DateTime b) =>
      a.year == b.year && a.month == b.month && a.day == b.day;

  static bool isToday(DateTime d) => same(d, DateTime.now());

  static DateTime monday(DateTime d) =>
      DateTime(d.year, d.month, d.day - (d.weekday - 1));

  /// First day of the week (respecting the "week starts on" setting).
  static DateTime weekStart(DateTime d) {
    final first = mondayFirst ? 1 : 7;
    final offset = (d.weekday - first) % 7;
    return DateTime(d.year, d.month, d.day - offset);
  }

  /// Weekday indices (1=Mon..7=Sun) in display order.
  static List<int> weekOrder() =>
      mondayFirst ? [1, 2, 3, 4, 5, 6, 7] : [7, 1, 2, 3, 4, 5, 6];

  static int daysInMonth(int y, int m) => DateTime(y, m + 1, 0).day;

  static DateTime monthStart(DateTime d) => DateTime(d.year, d.month, 1);

  static Iterable<DateTime> range(DateTime from, DateTime to) sync* {
    var d = only(from);
    final end = only(to);
    while (!d.isAfter(end)) {
      yield d;
      d = add(d, 1);
    }
  }
}

String two(int v) => v.toString().padLeft(2, '0');

/// 13 -> "00:13", 3725 -> "01:02:05"
String fmtClock(int seconds, {bool forceHours = false}) {
  if (seconds < 0) seconds = 0;
  final h = seconds ~/ 3600, m = (seconds % 3600) ~/ 60, s = seconds % 60;
  if (h > 0 || forceHours) return '${two(h)}:${two(m)}:${two(s)}';
  return '${two(m)}:${two(s)}';
}

/// 900 -> "15min", 5400 -> "1h 30min"
String fmtDurationShort(int seconds) {
  final h = seconds ~/ 3600, m = (seconds % 3600) ~/ 60, s = seconds % 60;
  final parts = <String>[];
  if (h > 0) parts.add('${h}h');
  if (m > 0) parts.add('${m}min');
  if (s > 0 && h == 0) parts.add('${s}s');
  if (parts.isEmpty) return '0min';
  return parts.join(' ');
}

String fmtHours(int seconds) {
  if (seconds >= 3600) {
    final h = seconds / 3600;
    return '${h.toStringAsFixed(h >= 10 ? 0 : 1)}h';
  }
  return '${(seconds / 60).round()}m';
}
