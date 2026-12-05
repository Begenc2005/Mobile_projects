import 'dart:ui';

import 'l10n_data.dart';

/// Tiny i18n: English text is the key, translations live in l10n_data.dart.
class L {
  static String lang = 'en';

  static void resolve(String setting) {
    if (setting.isNotEmpty) {
      lang = setting;
      return;
    }
    final code = PlatformDispatcher.instance.locale.languageCode;
    lang = const ['tr', 'tk', 'ru'].contains(code) ? code : 'en';
  }

  static const languages = {
    '': 'System',
    'en': 'English',
    'tr': 'Türkçe',
    'tk': 'Türkmençe',
    'ru': 'Русский',
  };

  static List<String> weekdaysShort() => kWeekShort[lang] ?? kWeekShort['en']!;
  static List<String> weekdaysLetter() =>
      kWeekLetter[lang] ?? kWeekLetter['en']!;
  static List<String> months() => kMonths[lang] ?? kMonths['en']!;
  static List<String> monthsShort() => (kMonths[lang] ?? kMonths['en']!)
      .map((m) => m.length > 3 ? m.substring(0, 3) : m)
      .toList();
}

/// Translate an English UI string. Use {n}, {a}, {b} placeholders.
String tr(String en, [Map<String, Object>? args]) {
  var s = L.lang == 'en' ? en : (kStrings[L.lang]?[en] ?? en);
  if (args != null) {
    args.forEach((k, v) => s = s.replaceAll('{$k}', '$v'));
  }
  return s;
}

/// weekday 1..7
String wdShort(int weekday) => L.weekdaysShort()[weekday - 1];
String wdLetter(int weekday) => L.weekdaysLetter()[weekday - 1];
String monthName(int m) => L.months()[m - 1];
String monthShort(int m) => L.monthsShort()[m - 1];

String fmtDate(DateTime d) =>
    '${d.day.toString().padLeft(2, '0')} ${monthShort(d.month)} ${d.year}';

/// "days" with correct plural form (Russian has three).
String daysWord(int n) {
  switch (L.lang) {
    case 'ru':
      final m10 = n % 10, m100 = n % 100;
      if (m10 == 1 && m100 != 11) return 'день';
      if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return 'дня';
      return 'дней';
    case 'en':
      return n == 1 ? 'day' : 'days';
    default:
      return tr('days');
  }
}
