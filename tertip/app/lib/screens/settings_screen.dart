import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../core/l10n.dart';
import '../core/store.dart';
import '../services/notifications.dart';
import '../services/home_widget_service.dart';
import '../ui/common.dart';
import '../ui/pickers.dart';
import '../ui/theme.dart';
import 'glow_settings.dart';
import 'habit_card.dart';
import 'prime_screen.dart';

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
            decoration: BoxDecoration(
                color: p.card, borderRadius: BorderRadius.circular(22)),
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
                  Entrance(delayMs: 40, child: const _PrimeBanner()),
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
                      onTap: () async {
                        final ok = await WidgetService.requestPin();
                        if (!ok && context.mounted) {
                          toast(context,
                              tr('Long-press your home screen → Widgets → Tertip'),
                              icon: Icons.widgets_rounded);
                        }
                      },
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
                      icon: Icons.cloud_upload_rounded,
                      label: tr('Export backup'),
                      onTap: () async {
                        await Clipboard.setData(
                            ClipboardData(text: s.exportJson()));
                        if (context.mounted) {
                          toast(context, tr('Backup copied to clipboard'),
                              icon: Icons.check_circle_rounded);
                        }
                      },
                    ),
                    _Row(
                      icon: Icons.cloud_download_rounded,
                      label: tr('Import backup'),
                      onTap: () async {
                        final data = await Clipboard.getData('text/plain');
                        final text = data?.text ?? '';
                        if (!context.mounted) return;
                        if (text.trim().isEmpty) {
                          toast(context,
                              tr('Copy a backup to the clipboard first'),
                              icon: Icons.info_rounded);
                          return;
                        }
                        final ok = await confirm(context, tr('Import backup?'),
                            tr('Current data will be replaced with the backup from the clipboard.'),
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
                  group([
                    _Row(
                      icon: Icons.code_rounded,
                      label: tr('App Version'),
                      value: 'v1.2.0',
                    ),
                    _Row(
                      icon: Icons.favorite_rounded,
                      label: tr('Made with love'),
                      value: 'Tertip',
                      color: const Color(0xFFFF6FAE),
                    ),
                  ], delay: 200),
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
            onTap: () async {
              final e = await showEmojiDialog(context, s.settings.profileEmoji);
              if (e != null && e.isNotEmpty) {
                s.updateSettings((x) => x.profileEmoji = e);
              }
            },
            child: Container(
              width: 64,
              height: 64,
              decoration: const BoxDecoration(
                shape: BoxShape.circle,
                gradient: LinearGradient(
                    colors: [Color(0xFFFFC34D), Color(0xFFF5A623)]),
              ),
              alignment: Alignment.center,
              child: Text(s.settings.profileEmoji,
                  style: const TextStyle(fontSize: 30)),
            ),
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
                  style: const TextStyle(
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

class _PrimeBanner extends StatefulWidget {
  const _PrimeBanner();
  @override
  State<_PrimeBanner> createState() => _PrimeBannerState();
}

class _PrimeBannerState extends State<_PrimeBanner>
    with SingleTickerProviderStateMixin {
  late final AnimationController _c =
      AnimationController(vsync: this, duration: const Duration(seconds: 6))
        ..repeat();
  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
      child: Bouncy(
        scale: 0.97,
        onTap: () => Navigator.of(context)
            .push(fadeRoute(const PrimeScreen(), background: false)),
        child: AnimatedBuilder(
          animation: _c,
          builder: (_, __) {
            final t = _c.value;
            return Container(
              padding: const EdgeInsets.fromLTRB(22, 22, 18, 22),
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(26),
                gradient: LinearGradient(
                  begin: Alignment(-1 + 2 * sin(t * 2 * pi), -1),
                  end: Alignment(1, 1 - 2 * cos(t * 2 * pi) * 0.5),
                  colors: const [
                    Color(0xFFFF8A65),
                    Color(0xFFFF6E7F),
                    Color(0xFFFFA94D)
                  ],
                ),
                boxShadow: [
                  BoxShadow(
                      color: const Color(0xFFFF7A6A).withValues(alpha: 0.35),
                      blurRadius: 24,
                      offset: const Offset(0, 8)),
                ],
              ),
              child: Stack(
                clipBehavior: Clip.none,
                children: [
                  for (var i = 0; i < 9; i++)
                    Positioned(
                      left: (i * 37 + t * 90 * (i.isEven ? 1 : -1)) % 300,
                      top: (i * 23 + sin(t * 2 * pi + i) * 10 + 30) % 90,
                      child: Opacity(
                        opacity: 0.25 + 0.25 * sin(t * 2 * pi * 2 + i).abs(),
                        child: Container(
                          width: 4 + (i % 3) * 2.0,
                          height: 4 + (i % 3) * 2.0,
                          decoration: const BoxDecoration(
                              color: Colors.white, shape: BoxShape.circle),
                        ),
                      ),
                    ),
                  Row(
                    children: [
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(
                              children: [
                                const Icon(Icons.workspace_premium_rounded,
                                    color: Color(0xFFFFE082), size: 26),
                                const SizedBox(width: 6),
                                Text(tr('Prime · Lifetime'),
                                    style: const TextStyle(
                                        color: Colors.white,
                                        fontSize: 21,
                                        fontWeight: FontWeight.w800)),
                              ],
                            ),
                            const SizedBox(height: 6),
                            Text(
                                tr('Every premium feature is unlocked. Enjoy!'),
                                style: TextStyle(
                                    color: Colors.white.withValues(alpha: 0.9),
                                    fontSize: 14,
                                    height: 1.35)),
                          ],
                        ),
                      ),
                      Container(
                        padding: const EdgeInsets.symmetric(
                            horizontal: 16, vertical: 10),
                        decoration: BoxDecoration(
                          color: Colors.white,
                          borderRadius: BorderRadius.circular(22),
                        ),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            const Icon(Icons.verified_rounded,
                                color: Color(0xFFFF6E7F), size: 18),
                            const SizedBox(width: 4),
                            Text(tr('Active'),
                                style: const TextStyle(
                                    color: Color(0xFFFF6E7F),
                                    fontWeight: FontWeight.w800,
                                    fontSize: 15)),
                          ],
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            );
          },
        ),
      ),
    );
  }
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
        padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 14),
        child: Row(
          children: [
            Icon(icon,
                color: color ?? p.text.withValues(alpha: 0.75), size: 26),
            const SizedBox(width: 18),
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
                                    icon: const Icon(Icons.unarchive_rounded,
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
