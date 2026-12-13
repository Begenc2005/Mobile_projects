import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import '../core/dates.dart';
import '../core/store.dart';

/// File backups through native Android APIs (see MainActivity.kt):
/// - daily automatic copy in Downloads/Tertip (survives uninstall)
/// - "Save to…" via the system picker (Google Drive, Files, …)
/// - restore from any picked file
class Backup {
  static const _ch = MethodChannel('tertip/backup');

  static String fileName([DateTime? d]) =>
      'tertip_backup_${D.key(d ?? D.today())}.json';

  static Future<bool> saveToDownloads(AppStore s) async {
    if (kIsWeb) return false;
    try {
      final ok = await _ch.invokeMethod<bool>('saveDownloads',
              {'name': fileName(), 'content': s.exportJson()}) ??
          false;
      if (ok) {
        s.settings.lastBackup = D.key(D.today());
        s.commit();
      }
      return ok;
    } catch (e) {
      debugPrint('backup failed: $e');
      return false;
    }
  }

  static Future<bool> saveAs(AppStore s) async {
    try {
      return await _ch.invokeMethod<bool>('createDocument',
              {'name': fileName(), 'content': s.exportJson()}) ??
          false;
    } catch (_) {
      return false;
    }
  }

  static Future<String?> pickImageBase64() async {
    try {
      return await _ch.invokeMethod<String>('pickImage');
    } catch (_) {
      return null;
    }
  }

  static Future<String?> pickFile() async {
    try {
      return await _ch.invokeMethod<String>('openDocument');
    } catch (_) {
      return null;
    }
  }

  /// Once per day while auto backup is on.
  static Future<void> autoDaily(AppStore s) async {
    if (!s.settings.autoBackup || s.habits.isEmpty) return;
    if (s.settings.lastBackup == D.key(D.today())) return;
    await saveToDownloads(s);
  }
}
