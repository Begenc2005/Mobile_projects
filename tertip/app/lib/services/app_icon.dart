import 'dart:math';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import '../core/store.dart';

/// Switches the launcher icon colour (Android activity-alias per preset).
class AppIcon {
  static const _ch = MethodChannel('tertip/icon');
  static String? _last;

  static const presets = <String, int>{
    'orange': 0xFFFF8652,
    'coral': 0xFFFF5E5E,
    'pink': 0xFFFF5C8A,
    'purple': 0xFFB45CFF,
    'indigo': 0xFF7C6CFF,
    'blue': 0xFF3E91FF,
    'cyan': 0xFF1EC8E8,
    'mint': 0xFF1FCFA0,
    'green': 0xFF34C759,
    'lime': 0xFFA6D93B,
    'gold': 0xFFFFC233,
    'sand': 0xFFE0B48A,
  };

  /// Closest preset to any (custom) colour.
  static String nearest(int c) {
    String best = 'orange';
    var bestD = double.infinity;
    final r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
    presets.forEach((name, p) {
      final d = pow(r - ((p >> 16) & 255), 2) +
          pow(g - ((p >> 8) & 255), 2) +
          pow(b - (p & 255), 2);
      if (d < bestD) {
        bestD = d.toDouble();
        best = name;
      }
    });
    return best;
  }

  static Future<void> sync(AppStore s) async {
    if (kIsWeb) return;
    final name =
        s.settings.iconMatchesAccent ? nearest(s.settings.accent) : 'orange';
    if (name == _last) return;
    _last = name;
    try {
      await _ch.invokeMethod('setIcon', {'name': name});
    } catch (_) {}
  }
}
