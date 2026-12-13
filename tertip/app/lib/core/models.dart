import 'dart:math';
import 'package:flutter/widgets.dart' show StringCharacters;

enum HabitKind { build, quit }

enum TrackType { task, amount, time }

enum RepeatType { weekDays, everyFewDays, weekly, monthly, perPeriod }

class Reminder {
  final int hour;
  final int minute;
  const Reminder(this.hour, this.minute);

  int get minutes => hour * 60 + minute;

  String get label =>
      '${hour.toString().padLeft(2, '0')}:${minute.toString().padLeft(2, '0')}';

  Map<String, dynamic> toJson() => {'h': hour, 'm': minute};
  factory Reminder.fromJson(Map<String, dynamic> j) =>
      Reminder((j['h'] ?? 9) as int, (j['m'] ?? 0) as int);

  @override
  bool operator ==(Object other) =>
      other is Reminder && other.hour == hour && other.minute == minute;

  @override
  int get hashCode => Object.hash(hour, minute);
}

String newId() {
  final r = Random();
  final t = DateTime.now().microsecondsSinceEpoch.toRadixString(36);
  return '$t${r.nextInt(1 << 30).toRadixString(36)}';
}

class Habit {
  String id;
  String name;
  HabitKind kind;
  TrackType track;

  /// task: 1, amount: count, time: seconds
  int target;
  String unit;
  int color;
  String emoji;
  RepeatType repeat;

  /// index 0 = Monday ... 6 = Sunday
  List<bool> weekDays;
  int everyWeeks;
  int everyDays;
  int timesPerWeek;
  List<int> monthDays;
  int periodTimes;
  int periodDays;
  List<Reminder> reminders;
  DateTime start;
  DateTime? end;
  bool archived;
  int order;
  DateTime createdAt;

  Habit({
    required this.id,
    required this.name,
    this.kind = HabitKind.build,
    this.track = TrackType.task,
    this.target = 1,
    this.unit = '',
    this.color = 0xFF2196F3,
    this.emoji = '',
    this.repeat = RepeatType.weekDays,
    List<bool>? weekDays,
    this.everyWeeks = 1,
    this.everyDays = 2,
    this.timesPerWeek = 3,
    List<int>? monthDays,
    this.periodTimes = 2,
    this.periodDays = 7,
    List<Reminder>? reminders,
    required this.start,
    this.end,
    this.archived = false,
    this.order = 0,
    DateTime? createdAt,
  })  : weekDays = weekDays ?? List<bool>.filled(7, true),
        monthDays = monthDays ?? <int>[1],
        reminders = reminders ?? <Reminder>[],
        createdAt = createdAt ?? DateTime.now();

  bool get isQuit => kind == HabitKind.quit;

  /// Effective tracking type (quit habits always behave like a toggle).
  TrackType get effTrack => isQuit ? TrackType.task : track;

  int get effTarget => effTrack == TrackType.task ? 1 : max(1, target);

  String get initial {
    final n = name.trim();
    if (n.isEmpty) return '?';
    return n.characters.first.toUpperCase();
  }

  Habit copy() => Habit.fromJson(toJson());

  Map<String, dynamic> toJson() => {
        'id': id,
        'name': name,
        'kind': kind.index,
        'track': track.index,
        'target': target,
        'unit': unit,
        'color': color,
        'emoji': emoji,
        'repeat': repeat.index,
        'weekDays': weekDays,
        'everyWeeks': everyWeeks,
        'everyDays': everyDays,
        'timesPerWeek': timesPerWeek,
        'monthDays': monthDays,
        'periodTimes': periodTimes,
        'periodDays': periodDays,
        'reminders': reminders.map((e) => e.toJson()).toList(),
        'start': start.toIso8601String(),
        'end': end?.toIso8601String(),
        'archived': archived,
        'order': order,
        'createdAt': createdAt.toIso8601String(),
      };

  factory Habit.fromJson(Map<String, dynamic> j) {
    T pick<T>(List<T> values, dynamic i, T def) {
      if (i is int && i >= 0 && i < values.length) return values[i];
      return def;
    }

    return Habit(
      id: (j['id'] ?? newId()) as String,
      name: (j['name'] ?? '') as String,
      kind: pick(HabitKind.values, j['kind'], HabitKind.build),
      track: pick(TrackType.values, j['track'], TrackType.task),
      target: (j['target'] ?? 1) as int,
      unit: (j['unit'] ?? '') as String,
      color: (j['color'] ?? 0xFF2196F3) as int,
      emoji: (j['emoji'] ?? '') as String,
      repeat: pick(RepeatType.values, j['repeat'], RepeatType.weekDays),
      weekDays: (j['weekDays'] as List?)?.map((e) => e == true).toList(),
      everyWeeks: (j['everyWeeks'] ?? 1) as int,
      everyDays: (j['everyDays'] ?? 2) as int,
      timesPerWeek: (j['timesPerWeek'] ?? 3) as int,
      monthDays: (j['monthDays'] as List?)?.map((e) => e as int).toList(),
      periodTimes: (j['periodTimes'] ?? 2) as int,
      periodDays: (j['periodDays'] ?? 7) as int,
      reminders: (j['reminders'] as List?)
          ?.map((e) => Reminder.fromJson(Map<String, dynamic>.from(e as Map)))
          .toList(),
      start: DateTime.tryParse((j['start'] ?? '') as String) ?? DateTime.now(),
      end: j['end'] == null ? null : DateTime.tryParse(j['end'] as String),
      archived: (j['archived'] ?? false) as bool,
      order: (j['order'] ?? 0) as int,
      createdAt: DateTime.tryParse((j['createdAt'] ?? '') as String),
    );
  }
}

class Settings {
  String themeMode; // system, dark, light
  String lang; // '', en, tr, tk
  bool haptics;
  bool celebrations;
  bool notifications;
  bool mondayFirst;
  String profileName;
  String profileEmoji;

  /// Profile photo (base64 JPEG, empty = use emoji).
  String profilePhoto;

  /// First-run introduction finished.
  bool onboarded;

  /// Water in the progress balloon reacts to phone tilt.
  bool waterTilt;

  /// Global UI scale (1.0 = original size).
  double uiScale;

  /// Last widget action sequence applied to the data.
  int widgetSeq;

  /// Habit slots: starts at 3, +1 for every 7 perfect days in a row.
  int habitSlots;
  String slotSince;

  // Smart reminders (evening summary + streak warning)
  bool smartReminders;
  int smartHour;
  int smartMinute;

  // Automatic daily backup to Downloads/Tertip
  bool autoBackup;
  String lastBackup;

  /// App accent colour (ARGB).
  int accent;

  /// Launcher icon follows the accent colour.
  bool iconMatchesAccent;

  // Live glowing background
  bool glow;
  String glowStyle; // aurora, orbs, pulse
  String glowPalette; // accent, habits, sunset, ocean, forest, neon, royal
  double glowIntensity; // 0..1
  double glowSpeed; // 0.4..2
  bool glowReact; // flare when a habit is completed

  Settings({
    this.themeMode = 'system',
    this.lang = '',
    this.haptics = true,
    this.celebrations = true,
    this.notifications = true,
    this.mondayFirst = true,
    this.profileName = '',
    this.profileEmoji = '🦁',
    this.profilePhoto = '',
    this.onboarded = false,
    this.waterTilt = false,
    this.uiScale = 0.88,
    this.widgetSeq = 0,
    this.accent = 0xFFFF8652,
    this.iconMatchesAccent = true,
    this.habitSlots = 3,
    this.slotSince = '',
    this.smartReminders = true,
    this.smartHour = 21,
    this.smartMinute = 0,
    this.autoBackup = true,
    this.lastBackup = '',
    this.glow = false,
    this.glowStyle = 'aurora',
    this.glowPalette = 'accent',
    this.glowIntensity = 0.55,
    this.glowSpeed = 1.0,
    this.glowReact = true,
  });

  Map<String, dynamic> toJson() => {
        'themeMode': themeMode,
        'lang': lang,
        'haptics': haptics,
        'celebrations': celebrations,
        'notifications': notifications,
        'mondayFirst': mondayFirst,
        'profileName': profileName,
        'profileEmoji': profileEmoji,
        'profilePhoto': profilePhoto,
        'onboarded': onboarded,
        'waterTilt': waterTilt,
        'uiScale': uiScale,
        'widgetSeq': widgetSeq,
        'accent': accent,
        'iconMatchesAccent': iconMatchesAccent,
        'habitSlots': habitSlots,
        'slotSince': slotSince,
        'smartReminders': smartReminders,
        'smartHour': smartHour,
        'smartMinute': smartMinute,
        'autoBackup': autoBackup,
        'lastBackup': lastBackup,
        'glow': glow,
        'bgV': 2,
        'glowStyle': glowStyle,
        'glowPalette': glowPalette,
        'glowIntensity': glowIntensity,
        'glowSpeed': glowSpeed,
        'glowReact': glowReact,
      };

  factory Settings.fromJson(Map<String, dynamic> j) => Settings(
        themeMode: (j['themeMode'] ?? 'system') as String,
        lang: (j['lang'] ?? '') as String,
        haptics: (j['haptics'] ?? true) as bool,
        celebrations: (j['celebrations'] ?? true) as bool,
        notifications: (j['notifications'] ?? true) as bool,
        mondayFirst: (j['mondayFirst'] ?? true) as bool,
        profileName: (j['profileName'] ?? '') as String,
        profileEmoji: (j['profileEmoji'] ?? '🦁') as String,
        profilePhoto: (j['profilePhoto'] ?? '') as String,
        // existing users (no key yet) have already used the app
        onboarded: (j['onboarded'] ?? true) as bool,
        waterTilt: (j['waterTilt'] ?? false) as bool,
        uiScale: ((j['uiScale'] ?? 0.88) as num).toDouble(),
        widgetSeq: ((j['widgetSeq'] ?? 0) as num).toInt(),
        accent: ((j['accent'] ?? 0xFFFF8652) as num).toInt(),
        iconMatchesAccent: (j['iconMatchesAccent'] ?? true) as bool,
        habitSlots: ((j['habitSlots'] ?? 3) as num).toInt(),
        slotSince: (j['slotSince'] ?? '') as String,
        smartReminders: (j['smartReminders'] ?? true) as bool,
        smartHour: ((j['smartHour'] ?? 21) as num).toInt(),
        smartMinute: ((j['smartMinute'] ?? 0) as num).toInt(),
        autoBackup: (j['autoBackup'] ?? true) as bool,
        lastBackup: (j['lastBackup'] ?? '') as String,
        // v1.6: calm gradient background by default (glow optional)
        glow: j['bgV'] == 2 ? (j['glow'] ?? false) as bool : false,
        glowStyle: (j['glowStyle'] ?? 'aurora') as String,
        glowPalette: (j['glowPalette'] ?? 'accent') as String,
        glowIntensity: ((j['glowIntensity'] ?? 0.55) as num).toDouble(),
        glowSpeed: ((j['glowSpeed'] ?? 1.0) as num).toDouble(),
        glowReact: (j['glowReact'] ?? true) as bool,
      );
}
