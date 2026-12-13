import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../core/l10n.dart';
import '../core/store.dart';
import '../services/backup_service.dart';
import '../services/notifications.dart';
import '../services/home_widget_service.dart';
import '../ui/common.dart';
import '../ui/pickers.dart';
import '../ui/theme.dart';
import '../ui/avatar.dart';
import 'accent_settings.dart';
import 'glow_settings.dart';
import 'habit_card.dart';

class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final st = s.settings;

    Widget group(List<Widget> children, {int delay = 0}) => Entrance(
          delayMs: delay,
          child: Container(
            margin: const EdgeInsets.fromLTRB(16, 0, 16, 16),
            padding: const EdgeInsets.symmetric(vertical: 8),
            decoration: p.glass(radius: 22),
            child: Column(children: children),
          ),
        );

    String themeLabel(String m) => switch (m) {
          'dark' => tr('Dark'),
          'light' => tr('Light'),
          _ => tr('Auto (system)'),
        };

    return Scaffold(
      backgroundColor: p.scaffold,
      body: SafeArea(
        bottom: false,
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(24, 8, 16, 8),
              child: Row(
                children: [
                  Expanded(
                    child: Text(tr('Settings'),
                        style: TextStyle(
                            color: p.text,
                            fontSize: 24,
                            fontWeight: FontWeight.w700)),
                  ),
                  CircleIconButton(
                      icon: Icons.close_rounded,
                      size: 56,
                      onTap: () => Navigator.pop(context)),
                ],
              ),
            ),
            Expanded(
              child: ListView(
                physics: const BouncingScrollPhysics(),
                padding: EdgeInsets.only(
                    top: 8, bottom: 24 + MediaQuery.of(context).padding.bottom),
                children: [
                  group([
                    _Profile(),
                  ]),
                  group([
                    _Row(
                      icon: Icons.notifications_rounded,
                      label: tr('Notifications'),
                      trailing: _Switch(
                        value: st.notifications,
                        onChanged: (v) async {
                          if (v) {
                            final ok = await Notifier.requestPermission();
                            if (!ok && context.mounted) {
                              toast(context,
                                  tr('Allow notifications in system settings'),
                                  icon: Icons.notifications_off_rounded);
                            }
                          }
                          s.updateSettings((x) => x.notifications = v);
                        },
                      ),
                    ),
                    _Row(
                      icon: Icons.tips_and_updates_rounded,
                      label: tr('Smart reminders'),
                      trailing: _Switch(
                        value: st.smartReminders,
                        onChanged: (v) =>
                            s.updateSettings((x) => x.smartReminders = v),
                      ),
                    ),
                    if (st.smartReminders)
                      _Row(
                        icon: Icons.schedule_rounded,
                        label: tr('Summary time'),
                        value:
                            '${st.smartHour.toString().padLeft(2, '0')}:${st.smartMinute.toString().padLeft(2, '0')}',
                        onTap: () async {
                          final t = await pickTime(
                              context,
                              TimeOfDay(
                                  hour: st.smartHour, minute: st.smartMinute));
                          if (t != null) {
                            s.updateSettings((x) {
                              x.smartHour = t.hour;
                              x.smartMinute = t.minute;
                            });
                          }
                        },
                      ),
                    _Row(
                      icon: Icons.vibration_rounded,
                      label: tr('Haptics (vibrations)'),
                      trailing: _Switch(
                        value: st.haptics,
                        onChanged: (v) {
                          s.updateSettings((x) => x.haptics = v);
                          if (v) HapticFeedback.mediumImpact();
                        },
                      ),
                    ),
                    _Row(
                      icon: Icons.celebration_rounded,
                      label: tr('Celebration effects'),
                      trailing: _Switch(
                        value: st.celebrations,
                        onChanged: (v) =>
                            s.updateSettings((x) => x.celebrations = v),
                      ),
                    ),
                    _Row(
                      icon: Icons.water_drop_rounded,
                      label: tr('Water reacts to tilt'),
                      trailing: _Switch(
                        value: st.waterTilt,
                        onChanged: (v) =>
                            s.updateSettings((x) => x.waterTilt = v),
                      ),
                    ),
                    _Row(
                      icon: Icons.palette_rounded,
                      label: tr('Appearance'),
                      value: themeLabel(st.themeMode),
                      onTap: () async {
                        final r = await showOptionsSheet<String>(context,
                            title: tr('Appearance'),
                            selected: st.themeMode,
                            options: [
                              SheetOption('system', tr('Auto (system)'),
                                  icon: Icons.brightness_auto_rounded),
                              SheetOption('dark', tr('Dark'),
                                  icon: Icons.dark_mode_rounded),
                              SheetOption('light', tr('Light'),
                                  icon: Icons.light_mode_rounded),
                            ]);
                        if (r != null) s.updateSettings((x) => x.themeMode = r);
                      },
                    ),
                    _Row(
                      icon: Icons.color_lens_rounded,
                      label: tr('Accent color'),
                      onTap: () => showAccentSheet(context),
                      trailing: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(accentName(st.accent),
                              style: TextStyle(
                                  color: p.text,
                                  fontSize: 15,
                                  fontWeight: FontWeight.w700)),
                          const SizedBox(width: 10),
                          AnimatedContainer(
                            duration: const Duration(milliseconds: 300),
                            width: 22,
                            height: 22,
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              color: kAccent,
                              boxShadow: [
                                BoxShadow(
                                    color: kAccent.withValues(alpha: 0.5),
                                    blurRadius: 8)
                              ],
                            ),
                          ),
                        ],
                      ),
                    ),
                    _Row(
                      icon: Icons.format_size_rounded,
                      label: tr('Display size'),
                      value: _scaleLabel(st.uiScale),
                      onTap: () async {
                        final r = await showOptionsSheet<double>(context,
                            title: tr('Display size'),
                            selected: _scaleOptions.contains(st.uiScale)
                                ? st.uiScale
                                : null,
                            options: [
                              for (final v in _scaleOptions)
                                SheetOption(v, _scaleLabel(v),
                                    subtitle: '${(v * 100).round()}%'),
                            ]);
                        if (r != null) s.updateSettings((x) => x.uiScale = r);
                      },
                    ),
                    _Row(
                      icon: Icons.translate_rounded,
                      label: tr('Language'),
                      value: st.lang.isEmpty
                          ? '${tr('System')} (${L.languages[L.lang]})'
                          : L.languages[st.lang]!,
                      onTap: () async {
                        final r = await showOptionsSheet<String>(context,
                            title: tr('Language'),
                            selected: st.lang,
                            options: [
                              for (final e in L.languages.entries)
                                SheetOption(e.key,
                                    e.key.isEmpty ? tr('System') : e.value),
                            ]);
                        if (r != null) {
                          L.resolve(r);
                          s.updateSettings((x) => x.lang = r);
                        }
                      },
                    ),
                    _Row(
                      icon: Icons.calendar_today_rounded,
                      label: tr('Week starts on'),
                      value: st.mondayFirst ? tr('Monday') : tr('Sunday'),
                      onTap: () => s.updateSettings(
                          (x) => x.mondayFirst = !x.mondayFirst),
                    ),
                  ], delay: 80),
                  Entrance(delayMs: 100, child: const GlowSettingsCard()),
                  group([
                    _Row(
                      icon: Icons.swap_vert_rounded,
                      label: tr('Reorder habits'),
                      onTap: () => showReorderSheet(context),
                    ),
                    _Row(
                      icon: Icons.archive_rounded,
                      label: tr('Archived habits'),
                      value: '${s.archived.length}',
                      onTap: () => Navigator.of(context)
                          .push(fadeRoute(const ArchivedScreen())),
                    ),
                    _Row(
                      icon: Icons.widgets_rounded,
                      label: tr('Home screen widget'),
                      onTap: () => showWidgetPicker(context),
                    ),
                    _Row(
                      icon: Icons.notifications_active_rounded,
                      label: tr('Send a test notification'),
                      onTap: () async {
                        await Notifier.requestPermission();
                        await Notifier.test();
                      },
                    ),
                  ], delay: 120),
                  group([
                    _Row(
                      icon: Icons.upload_file_rounded,
                      label: tr('Export backup'),
                      onTap: () async {
                        final ok = await Backup.saveAs(s);
                        if (ok && context.mounted) {
                          toast(context, tr('Backup saved'),
                              icon: Icons.check_circle_rounded);
                        }
                      },
                    ),
                    _Row(
                      icon: Icons.file_open_rounded,
                      label: tr('Import backup'),
                      onTap: () async {
                        final text = await Backup.pickFile();
                        if (text == null || !context.mounted) return;
                        final ok = await confirm(context, tr('Import backup?'),
                            tr('Current data will be replaced with the selected backup.'),
                            yes: tr('Import'), no: tr('Cancel'));
                        if (!ok || !context.mounted) return;
                        final r = s.importJson(text);
                        L.resolve(s.settings.lang);
                        toast(
                            context,
                            r
                                ? tr('Backup restored')
                                : tr('Invalid backup data'),
                            icon: r
                                ? Icons.check_circle_rounded
                                : Icons.error_rounded);
                      },
                    ),
                    _Row(
                      icon: Icons.delete_forever_rounded,
                      label: tr('Reset all data'),
                      color: const Color(0xFFFF5A5A),
                      onTap: () async {
                        final ok = await confirm(context, tr('Reset all data?'),
                            tr('All habits and history will be deleted. This cannot be undone.'),
                            yes: tr('Delete'),
                            no: tr('Cancel'),
                            yesColor: const Color(0xFFFF5A5A));
                        if (ok) s.resetAll();
                      },
                    ),
                  ], delay: 160),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

const _scaleOptions = [0.8, 0.88, 0.95, 1.0];

String _scaleLabel(double v) {
  if (v <= 0.8) return tr('Compact');
  if (v <= 0.88) return tr('Default');
  if (v <= 0.95) return tr('Comfortable');
  return tr('Large');
}

class _Profile extends StatelessWidget {
  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final name = s.settings.profileName;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      child: Row(
        children: [
          Bouncy(
            onTap: () => showAvatarSheet(context),
            child: const ProfileAvatar(size: 64),
          ),
          const SizedBox(width: 16),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(name.isEmpty ? tr('Your name') : name,
                    style: TextStyle(
                        color: p.text,
                        fontSize: 19,
                        fontWeight: FontWeight.w700)),
                Text(tr('All data is stored on this device'),
                    style: TextStyle(color: p.muted, fontSize: 13)),
              ],
            ),
          ),
          Bouncy(
            onTap: () async {
              final ctl = TextEditingController(text: name);
              final r = await showAppDialog<String>(context, (ctx) {
                final pp = Pal.of(ctx);
                return DialogCard(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Text(tr('Your name'),
                          style: TextStyle(
                              color: pp.text,
                              fontSize: 22,
                              fontWeight: FontWeight.w700)),
                      const SizedBox(height: 14),
                      TextField(
                        controller: ctl,
                        autofocus: true,
                        style: TextStyle(color: pp.text, fontSize: 20),
                        decoration: InputDecoration(
                          filled: true,
                          fillColor: pp.card2,
                          border: OutlineInputBorder(
                              borderRadius: BorderRadius.circular(16),
                              borderSide: BorderSide.none),
                        ),
                      ),
                      const SizedBox(height: 16),
                      PrimaryButton(
                          label: tr('Save'),
                          onTap: () => Navigator.pop(ctx, ctl.text.trim())),
                    ],
                  ),
                );
              });
              if (r != null) s.updateSettings((x) => x.profileName = r);
            },
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(22),
                border: Border.all(color: kAccent, width: 1.5),
              ),
              child: Text(tr('Edit'),
                  style: TextStyle(
                      color: kAccent,
                      fontWeight: FontWeight.w700,
                      fontSize: 16)),
            ),
          ),
        ],
      ),
    );
  }
}

Color _tileColor(IconData i) {
  const palette = [
    Color(0xFF3E91FF),
    Color(0xFFB45CFF),
    Color(0xFF1FCFA0),
    Color(0xFFFF5C8A),
    Color(0xFFFFB020),
    Color(0xFF1EC8E8),
    Color(0xFF7C6CFF),
    Color(0xFF34C759),
  ];
  return palette[i.codePoint % palette.length];
}

class _Row extends StatelessWidget {
  final IconData icon;
  final String label;
  final String? value;
  final Widget? trailing;
  final VoidCallback? onTap;
  final Color? color;
  const _Row(
      {required this.icon,
      required this.label,
      this.value,
      this.trailing,
      this.onTap,
      this.color});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Bouncy(
      scale: 0.98,
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
        child: Row(
          children: [
            Container(
              width: 36,
              height: 36,
              decoration: BoxDecoration(
                color: (color ?? _tileColor(icon)).withValues(alpha: 0.16),
                borderRadius: BorderRadius.circular(11),
              ),
              child: Icon(icon, color: color ?? _tileColor(icon), size: 20),
            ),
            const SizedBox(width: 14),
            Expanded(
              child: Text(label,
                  style: TextStyle(
                      color: color ?? p.text,
                      fontSize: 17,
                      fontWeight: FontWeight.w500)),
            ),
            if (value != null)
              AnimatedSwitcher(
                duration: const Duration(milliseconds: 250),
                child: Text(value!,
                    key: ValueKey(value),
                    style: TextStyle(
                        color: p.text,
                        fontSize: 15,
                        fontWeight: FontWeight.w700)),
              ),
            if (trailing != null) trailing!,
            if (onTap != null && trailing == null && value == null)
              Icon(Icons.chevron_right_rounded, color: kAccent),
          ],
        ),
      ),
    );
  }
}

class _Switch extends StatelessWidget {
  final bool value;
  final ValueChanged<bool> onChanged;
  const _Switch({required this.value, required this.onChanged});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return GestureDetector(
      onTap: () {
        Hx.select();
        onChanged(!value);
      },
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 300),
        width: 56,
        height: 32,
        padding: const EdgeInsets.all(3),
        decoration: BoxDecoration(
          color: value ? kAccent : p.card2,
          borderRadius: BorderRadius.circular(20),
        ),
        child: AnimatedAlign(
          duration: const Duration(milliseconds: 350),
          curve: Curves.easeOutBack,
          alignment: value ? Alignment.centerRight : Alignment.centerLeft,
          child: Container(
            width: 26,
            height: 26,
            decoration: BoxDecoration(
              color: value ? Colors.white : p.muted,
              shape: BoxShape.circle,
            ),
          ),
        ),
      ),
    );
  }
}

class ArchivedScreen extends StatelessWidget {
  const ArchivedScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final list = s.archived;
    return Scaffold(
      backgroundColor: p.scaffold,
      body: SafeArea(
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(24, 8, 16, 8),
              child: Row(
                children: [
                  Expanded(
                    child: Text(tr('Archived habits'),
                        style: TextStyle(
                            color: p.text,
                            fontSize: 22,
                            fontWeight: FontWeight.w700)),
                  ),
                  CircleIconButton(
                      icon: Icons.close_rounded,
                      size: 56,
                      onTap: () => Navigator.pop(context)),
                ],
              ),
            ),
            Expanded(
              child: list.isEmpty
                  ? Center(
                      child: Text(tr('No archived habits'),
                          style: TextStyle(color: p.muted, fontSize: 16)))
                  : ListView(
                      padding: const EdgeInsets.all(16),
                      children: [
                        for (var i = 0; i < list.length; i++)
                          Entrance(
                            delayMs: 50 * i,
                            child: Container(
                              margin: const EdgeInsets.only(bottom: 12),
                              padding: const EdgeInsets.all(12),
                              decoration: BoxDecoration(
                                color: p.tint(Color(list[i].color), 0.15),
                                borderRadius: BorderRadius.circular(30),
                              ),
                              child: Row(
                                children: [
                                  HabitAvatar(habit: list[i], size: 52),
                                  const SizedBox(width: 14),
                                  Expanded(
                                    child: Text(list[i].name,
                                        style: TextStyle(
                                            color: p.text,
                                            fontSize: 17,
                                            fontWeight: FontWeight.w600)),
                                  ),
                                  IconButton(
                                    tooltip: tr('Restore'),
                                    onPressed: () =>
                                        s.setArchived(list[i].id, false),
                                    icon: Icon(Icons.unarchive_rounded,
                                        color: kAccent),
                                  ),
                                  IconButton(
                                    tooltip: tr('Delete'),
                                    onPressed: () async {
                                      final ok = await confirm(
                                          context,
                                          tr('Delete habit?'),
                                          tr('All history of this habit will be removed forever.'),
                                          yes: tr('Delete'),
                                          no: tr('Cancel'),
                                          yesColor: const Color(0xFFFF5A5A));
                                      if (ok) s.deleteHabit(list[i].id);
                                    },
                                    icon: const Icon(Icons.delete_rounded,
                                        color: Color(0xFFFF5A5A)),
                                  ),
                                ],
                              ),
                            ),
                          ),
                      ],
                    ),
            ),
          ],
        ),
      ),
    );
  }
}

Future<void> showAvatarSheet(BuildContext context) async {
  final s = StoreScope.read(context);
  final r = await showOptionsSheet<String>(context,
      title: tr('Profile picture'),
      options: [
        SheetOption('photo', tr('Choose a photo'),
            icon: Icons.photo_library_rounded),
        SheetOption('emoji', tr('Choose an emoji'),
            icon: Icons.emoji_emotions_rounded),
        if (s.settings.profilePhoto.isNotEmpty)
          SheetOption('remove', tr('Remove photo'),
              icon: Icons.delete_rounded, color: const Color(0xFFFF5A5A)),
      ]);
  if (r == null || !context.mounted) return;
  if (r == 'photo') {
    final b = await Backup.pickImageBase64();
    if (b != null && b.isNotEmpty) s.updateSettings((x) => x.profilePhoto = b);
  } else if (r == 'emoji') {
    final e = await showEmojiDialog(context, s.settings.profileEmoji);
    if (e != null && e.isNotEmpty) {
      s.updateSettings((x) {
        x.profileEmoji = e;
        x.profilePhoto = '';
      });
    }
  } else {
    s.updateSettings((x) => x.profilePhoto = '');
  }
}

Future<void> showWidgetPicker(BuildContext context) {
  return showAppSheet<void>(context, (ctx) {
    final p = Pal.of(ctx);
    Widget item(int i, String kind, IconData icon, String title, String sub,
        String size) {
      return Entrance(
        delayMs: 70 * i,
        child: Padding(
          padding: const EdgeInsets.only(bottom: 12),
          child: Bouncy(
            scale: 0.97,
            onTap: () async {
              final ok = await WidgetService.requestPin(kind);
              if (ctx.mounted) Navigator.pop(ctx);
              if (!ok && context.mounted) {
                toast(context,
                    tr('Long-press your home screen → Widgets → Tertip'),
                    icon: Icons.widgets_rounded);
              }
            },
            child: Container(
              padding: const EdgeInsets.all(14),
              decoration: p.glass(radius: 22),
              child: Row(
                children: [
                  Container(
                    width: 54,
                    height: 54,
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(16),
                      gradient: LinearGradient(
                          colors: [kAccentLight, kAccentDeep],
                          begin: Alignment.topLeft,
                          end: Alignment.bottomRight),
                    ),
                    child: Icon(icon, color: kOnAccent, size: 28),
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(title,
                            style: TextStyle(
                                color: p.text,
                                fontSize: 16.5,
                                fontWeight: FontWeight.w700)),
                        const SizedBox(height: 2),
                        Text(sub,
                            style: TextStyle(color: p.muted, fontSize: 12.5)),
                      ],
                    ),
                  ),
                  Container(
                    padding:
                        const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                    decoration: BoxDecoration(
                        color: p.card2, borderRadius: BorderRadius.circular(8)),
                    child: Text(size,
                        style: TextStyle(
                            color: p.muted,
                            fontSize: 12,
                            fontWeight: FontWeight.w700)),
                  ),
                ],
              ),
            ),
          ),
        ),
      );
    }

    return SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(20, 0, 20, 16),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const SheetHandle(),
            Text(tr('Add a widget'),
                textAlign: TextAlign.center,
                style: TextStyle(
                    color: p.text, fontSize: 24, fontWeight: FontWeight.w700)),
            const SizedBox(height: 16),
            item(0, 'list', Icons.view_agenda_rounded, tr('Today list'),
                tr('Tick habits right from the home screen'), '4×3'),
            item(1, 'ring', Icons.donut_large_rounded, tr('Daily progress'),
                tr("Ring with today's completion"), '2×2'),
            item(2, 'single', Icons.touch_app_rounded, tr('Single habit'),
                tr('One big button for one habit'), '2×2'),
          ],
        ),
      ),
    );
  });
}
