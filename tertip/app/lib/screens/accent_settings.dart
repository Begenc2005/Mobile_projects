import 'package:flutter/material.dart';

import '../core/l10n.dart';
import '../core/store.dart';
import '../services/app_icon.dart';
import '../ui/common.dart';
import '../ui/pickers.dart';
import '../ui/theme.dart';

String accentName(int c) => switch (c) {
      0xFFFF8652 => tr('Orange'),
      0xFFFF5E5E => tr('Coral'),
      0xFFFF5C8A => tr('Pink'),
      0xFFB45CFF => tr('Purple'),
      0xFF7C6CFF => tr('Indigo'),
      0xFF3E91FF => tr('Blue'),
      0xFF1EC8E8 => tr('Cyan'),
      0xFF1FCFA0 => tr('Mint'),
      0xFF34C759 => tr('Green'),
      0xFFA6D93B => tr('Lime'),
      0xFFFFC233 => tr('Gold'),
      0xFFE0B48A => tr('Sand'),
      _ => tr('Custom'),
    };

Future<void> showAccentSheet(BuildContext context) {
  return showAppSheet<void>(context, (ctx) => const _AccentSheet());
}

class _AccentSheet extends StatelessWidget {
  const _AccentSheet();

  @override
  Widget build(BuildContext context) {
    final s = StoreScope.of(context);
    final p = Pal.of(context);
    final cur = s.settings.accent;
    final isCustom = !kAccentChoices.contains(cur);

    void pick(int c) {
      Hx.select();
      s.updateSettings((x) => x.accent = c);
      AppIcon.sync(s);
    }

    return SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(22, 0, 22, 20),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const SheetHandle(),
            Text(tr('Accent color'),
                textAlign: TextAlign.center,
                style: TextStyle(
                    color: p.text, fontSize: 26, fontWeight: FontWeight.w700)),
            const SizedBox(height: 16),
            // live preview of accent-coloured UI pieces
            AnimatedContainer(
              duration: const Duration(milliseconds: 400),
              padding: const EdgeInsets.all(16),
              decoration: p.glass(radius: 24),
              child: Row(
                children: [
                  AnimatedContainer(
                    duration: const Duration(milliseconds: 400),
                    width: 58,
                    height: 58,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      gradient: LinearGradient(
                        begin: Alignment.topLeft,
                        end: Alignment.bottomRight,
                        colors: [kAccentLight, kAccentDeep],
                      ),
                      boxShadow: [
                        BoxShadow(
                            color: kAccent.withValues(alpha: 0.45),
                            blurRadius: 18)
                      ],
                    ),
                    child: Icon(Icons.add_rounded, color: kOnAccent, size: 34),
                  ),
                  const SizedBox(width: 16),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(accentName(cur),
                            style: TextStyle(
                                color: p.text,
                                fontSize: 19,
                                fontWeight: FontWeight.w700)),
                        const SizedBox(height: 8),
                        ClipRRect(
                          borderRadius: BorderRadius.circular(6),
                          child: LinearProgressIndicator(
                            value: 0.66,
                            minHeight: 8,
                            color: kAccent,
                            backgroundColor: kAccent.withValues(alpha: 0.18),
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(width: 14),
                  Icon(Icons.local_fire_department_rounded,
                      color: kAccent, size: 34),
                ],
              ),
            ),
            const SizedBox(height: 18),
            GridView.count(
              crossAxisCount: 6,
              shrinkWrap: true,
              physics: const NeverScrollableScrollPhysics(),
              mainAxisSpacing: 12,
              crossAxisSpacing: 12,
              children: [
                for (var i = 0; i < kAccentChoices.length; i++)
                  Entrance(
                    delayMs: 20 * i,
                    scale: true,
                    durationMs: 420,
                    child: _Swatch(
                      color: Color(kAccentChoices[i]),
                      selected: cur == kAccentChoices[i],
                      onTap: () => pick(kAccentChoices[i]),
                    ),
                  ),
              ],
            ),
            const SizedBox(height: 16),
            TileButton(
              height: 58,
              color: isCustom ? Color(cur).withValues(alpha: 0.18) : p.card,
              onTap: () async {
                final c = await showColorDialog(context, cur);
                if (c != null) pick(c);
              },
              child: Row(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  Icon(Icons.palette_rounded,
                      color: isCustom ? Color(cur) : p.muted),
                  const SizedBox(width: 10),
                  Text(tr('Custom color'),
                      style: TextStyle(
                          color: p.text,
                          fontSize: 16,
                          fontWeight: FontWeight.w700)),
                  if (isCustom) ...[
                    const SizedBox(width: 8),
                    Icon(Icons.check_circle_rounded,
                        color: Color(cur), size: 20),
                  ],
                ],
              ),
            ),
            const SizedBox(height: 12),
            Container(
              padding: const EdgeInsets.fromLTRB(14, 10, 10, 10),
              decoration: p.glass(radius: 18),
              child: Row(
                children: [
                  Container(
                    width: 36,
                    height: 36,
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(10),
                      gradient: LinearGradient(
                          colors: [kAccentLight, kAccentDeep],
                          begin: Alignment.topLeft,
                          end: Alignment.bottomRight),
                    ),
                    child: const Icon(Icons.local_fire_department_rounded,
                        color: Colors.white, size: 22),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Text(tr('App icon follows this color'),
                        style: TextStyle(
                            color: p.text,
                            fontSize: 15,
                            fontWeight: FontWeight.w600)),
                  ),
                  Switch(
                    value: s.settings.iconMatchesAccent,
                    activeThumbColor: kOnAccent,
                    activeTrackColor: kAccent,
                    onChanged: (v) {
                      s.updateSettings((x) => x.iconMatchesAccent = v);
                      AppIcon.sync(s);
                    },
                  ),
                ],
              ),
            ),
            const SizedBox(height: 10),
            Text(
                tr('Buttons, highlights, charts, the widget and the live background follow this color.'),
                textAlign: TextAlign.center,
                style: TextStyle(color: p.muted, fontSize: 12.5)),
          ],
        ),
      ),
    );
  }
}

class _Swatch extends StatelessWidget {
  final Color color;
  final bool selected;
  final VoidCallback onTap;
  const _Swatch(
      {required this.color, required this.selected, required this.onTap});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Bouncy(
      onTap: onTap,
      haptic: false,
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 300),
        curve: Curves.easeOutBack,
        padding: EdgeInsets.all(selected ? 4 : 0),
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          border: Border.all(
              color: selected ? p.text : Colors.transparent, width: 2.5),
        ),
        child: Container(
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: color,
            boxShadow: [
              BoxShadow(color: color.withValues(alpha: 0.4), blurRadius: 10)
            ],
          ),
          child: AnimatedScale(
            scale: selected ? 1 : 0,
            duration: const Duration(milliseconds: 350),
            curve: Curves.elasticOut,
            child: Icon(Icons.check_rounded, color: onColor(color), size: 22),
          ),
        ),
      ),
    );
  }
}
