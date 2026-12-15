import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../core/store.dart';
import 'glow.dart';
import 'theme.dart';

/// Haptic feedback that respects the user's setting.
class Hx {
  static AppStore? store;
  static bool get _on => store?.settings.haptics ?? true;
  static void light() {
    if (_on) HapticFeedback.lightImpact();
  }

  static void medium() {
    if (_on) HapticFeedback.mediumImpact();
  }

  static void heavy() {
    if (_on) HapticFeedback.heavyImpact();
  }

  static void select() {
    if (_on) HapticFeedback.selectionClick();
  }
}

/// Scales its child down while pressed and springs back – used everywhere
/// for that tactile, bouncy feel.
class Bouncy extends StatefulWidget {
  final Widget child;
  final VoidCallback? onTap;
  final VoidCallback? onLongPress;
  final double scale;
  final bool haptic;
  const Bouncy({
    super.key,
    required this.child,
    this.onTap,
    this.onLongPress,
    this.scale = 0.92,
    this.haptic = true,
  });

  @override
  State<Bouncy> createState() => _BouncyState();
}

class _BouncyState extends State<Bouncy> {
  bool _down = false;

  void _set(bool v) {
    if (_down != v) setState(() => _down = v);
  }

  @override
  Widget build(BuildContext context) {
    final enabled = widget.onTap != null || widget.onLongPress != null;
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapDown: enabled ? (_) => _set(true) : null,
      onTapUp: enabled ? (_) => _set(false) : null,
      onTapCancel: enabled ? () => _set(false) : null,
      onTap: widget.onTap == null
          ? null
          : () {
              if (widget.haptic) Hx.light();
              widget.onTap!();
            },
      onLongPress: widget.onLongPress == null
          ? null
          : () {
              _set(false);
              Hx.medium();
              widget.onLongPress!();
            },
      child: AnimatedScale(
        scale: _down ? widget.scale : 1,
        duration: Duration(milliseconds: _down ? 110 : 650),
        curve: _down ? Curves.easeOut : Curves.elasticOut,
        child: widget.child,
      ),
    );
  }
}

/// Fades + slides its child in after [delay] – for staggered entrances.
class Entrance extends StatefulWidget {
  final Widget child;
  final int delayMs;
  final double dy;
  final double dx;
  final int durationMs;
  final bool scale;
  const Entrance({
    super.key,
    required this.child,
    this.delayMs = 0,
    this.dy = 24,
    this.dx = 0,
    this.durationMs = 520,
    this.scale = false,
  });

  @override
  State<Entrance> createState() => _EntranceState();
}

class _EntranceState extends State<Entrance>
    with SingleTickerProviderStateMixin {
  late final AnimationController _c = AnimationController(
      vsync: this, duration: Duration(milliseconds: widget.durationMs));

  @override
  void initState() {
    super.initState();
    Future.delayed(Duration(milliseconds: widget.delayMs), () {
      if (mounted) _c.forward();
    });
  }

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _c,
      builder: (context, child) {
        final t = Curves.easeOutCubic.transform(_c.value);
        final s = widget.scale ? Curves.easeOutBack.transform(_c.value) : 1.0;
        return Opacity(
          opacity: t.clamp(0.0, 1.0),
          child: Transform.translate(
            offset: Offset(widget.dx * (1 - t), widget.dy * (1 - t)),
            child: widget.scale
                ? Transform.scale(scale: 0.6 + 0.4 * s, child: child)
                : child,
          ),
        );
      },
      child: widget.child,
    );
  }
}

class SheetHandle extends StatelessWidget {
  const SheetHandle({super.key});
  @override
  Widget build(BuildContext context) {
    return Center(
      child: Container(
        margin: EdgeInsets.only(top: 14, bottom: 18),
        width: 58,
        height: 7,
        decoration: BoxDecoration(
          color: Pal.of(context).dark ? Color(0xFFE9ECF2) : Color(0xFFC3CAD5),
          borderRadius: BorderRadius.circular(8),
        ),
      ),
    );
  }
}

Future<T?> showAppSheet<T>(BuildContext context, WidgetBuilder builder,
    {bool scroll = true}) {
  return showModalBottomSheet<T>(
    context: context,
    isScrollControlled: scroll,
    useSafeArea: true,
    backgroundColor: Pal.of(context).sheet,
    barrierColor: Colors.black.withValues(alpha: 0.55),
    sheetAnimationStyle: AnimationStyle(
      duration: Duration(milliseconds: 480),
      reverseDuration: Duration(milliseconds: 260),
      curve: Curves.easeOutCubic,
    ),
    builder: (ctx) => Padding(
      padding: EdgeInsets.only(
          bottom: MediaQuery.of(ctx).viewInsets.bottom > 0
              ? MediaQuery.of(ctx).viewInsets.bottom
              : MediaQuery.of(ctx).viewPadding.bottom),
      child: builder(ctx),
    ),
  );
}

Future<T?> showAppDialog<T>(BuildContext context, WidgetBuilder builder) {
  return showGeneralDialog<T>(
    context: context,
    barrierDismissible: true,
    barrierLabel: 'dialog',
    barrierColor: Colors.black.withValues(alpha: 0.6),
    transitionDuration: Duration(milliseconds: 380),
    pageBuilder: (ctx, a, b) => builder(ctx),
    transitionBuilder: (ctx, a, b, child) {
      final c = CurvedAnimation(
          parent: a, curve: Curves.easeOutBack, reverseCurve: Curves.easeIn);
      return FadeTransition(
        opacity: CurvedAnimation(parent: a, curve: Curves.easeOut),
        child: ScaleTransition(
            scale: Tween(begin: 0.85, end: 1.0).animate(c), child: child),
      );
    },
  );
}

/// A rounded dialog card used by all custom dialogs.
class DialogCard extends StatelessWidget {
  final Widget child;
  final EdgeInsets padding;
  const DialogCard(
      {super.key,
      required this.child,
      this.padding = const EdgeInsets.fromLTRB(24, 24, 24, 20)});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Center(
      child: Padding(
        padding: EdgeInsets.only(
            left: 22,
            right: 22,
            bottom: MediaQuery.of(context).viewInsets.bottom * 0.5),
        child: Material(
          color: p.dark ? Color(0xFF0C1118) : Colors.white,
          borderRadius: BorderRadius.circular(30),
          clipBehavior: Clip.antiAlias,
          child: ConstrainedBox(
            constraints: BoxConstraints(maxWidth: 460),
            child: Padding(padding: padding, child: child),
          ),
        ),
      ),
    );
  }
}

Route<T> fadeRoute<T>(Widget page, {bool background = true}) =>
    PageRouteBuilder<T>(
      transitionDuration: Duration(milliseconds: 520),
      reverseTransitionDuration: Duration(milliseconds: 360),
      pageBuilder: (_, __, ___) =>
          background ? GlowBackground(child: page) : page,
      transitionsBuilder: (_, a, __, child) {
        final c = CurvedAnimation(
            parent: a,
            curve: Curves.easeOutQuart,
            reverseCurve: Curves.easeInCubic);
        return FadeTransition(
          opacity: c,
          child: ScaleTransition(
            scale: Tween(begin: 0.93, end: 1.0).animate(c),
            child: child,
          ),
        );
      },
    );

Route<T> slideUpRoute<T>(Widget page) => PageRouteBuilder<T>(
      transitionDuration: Duration(milliseconds: 560),
      reverseTransitionDuration: Duration(milliseconds: 380),
      opaque: true,
      barrierColor: Colors.black54,
      pageBuilder: (_, __, ___) => GlowBackground(child: page),
      transitionsBuilder: (_, a, __, child) {
        final c = CurvedAnimation(
            parent: a,
            curve: Curves.easeOutQuint,
            reverseCurve: Curves.easeInCubic);
        return SlideTransition(
          position: Tween(begin: Offset(0, 1), end: Offset.zero).animate(c),
          child: child,
        );
      },
    );

class PrimaryButton extends StatelessWidget {
  final String label;
  final VoidCallback? onTap;
  final Color? color;
  final IconData? icon;
  final double height;
  const PrimaryButton({
    super.key,
    required this.label,
    this.onTap,
    this.color,
    this.icon,
    this.height = 62,
  });

  @override
  Widget build(BuildContext context) {
    final color = this.color ?? kAccent;
    final fg = color == kAccent ? kOnAccent : onColor(color);
    return Bouncy(
      onTap: onTap,
      scale: 0.96,
      child: AnimatedContainer(
        duration: Duration(milliseconds: 400),
        curve: Curves.easeOutCubic,
        height: height,
        decoration: BoxDecoration(
          color: color,
          borderRadius: BorderRadius.circular(20),
          boxShadow: [
            BoxShadow(
              color: color.withValues(alpha: 0.35),
              blurRadius: 24,
              offset: Offset(0, 8),
            )
          ],
        ),
        alignment: Alignment.center,
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            if (icon != null) ...[
              Icon(icon, color: fg, size: 22),
              SizedBox(width: 10),
            ],
            Text(label,
                style: TextStyle(
                    color: fg, fontSize: 20, fontWeight: FontWeight.w700)),
          ],
        ),
      ),
    );
  }
}

/// Rounded tile button used in forms (e.g. "15min", "Every week").
class TileButton extends StatelessWidget {
  final Widget child;
  final VoidCallback? onTap;
  final Color? color;
  final double height;
  const TileButton(
      {super.key,
      required this.child,
      this.onTap,
      this.color,
      this.height = 64});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Bouncy(
      onTap: onTap,
      scale: 0.97,
      child: AnimatedContainer(
        duration: Duration(milliseconds: 300),
        height: height,
        decoration: BoxDecoration(
          border: color == null ? Border.all(color: p.stroke) : null,
          color: color ?? p.card,
          borderRadius: BorderRadius.circular(18),
        ),
        alignment: Alignment.center,
        child: child,
      ),
    );
  }
}

class SectionLabel extends StatelessWidget {
  final String text;
  final EdgeInsets padding;
  const SectionLabel(this.text,
      {super.key, this.padding = const EdgeInsets.fromLTRB(4, 26, 4, 12)});
  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: padding,
      child: Text(text,
          style: TextStyle(
              color: Pal.of(context).muted,
              fontSize: 17,
              fontWeight: FontWeight.w600)),
    );
  }
}

class CircleIconButton extends StatelessWidget {
  final IconData icon;
  final VoidCallback onTap;
  final Color? bg;
  final Color? fg;
  final double size;
  const CircleIconButton(
      {super.key,
      required this.icon,
      required this.onTap,
      this.bg,
      this.fg,
      this.size = 48});

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Bouncy(
      onTap: onTap,
      child: Container(
        width: size,
        height: size,
        decoration: BoxDecoration(
          color: bg ?? p.card2,
          borderRadius: BorderRadius.circular(size * 0.32),
        ),
        child: Icon(icon, color: fg ?? p.text, size: size * 0.55),
      ),
    );
  }
}

/// Number that animates (counts) to its new value.
class CountUp extends StatelessWidget {
  final num value;
  final TextStyle style;
  final String suffix;
  final int decimals;
  const CountUp(
      {super.key,
      required this.value,
      required this.style,
      this.suffix = '',
      this.decimals = 0});

  @override
  Widget build(BuildContext context) {
    return TweenAnimationBuilder<double>(
      tween: Tween(begin: 0, end: value.toDouble()),
      duration: Duration(milliseconds: 1100),
      curve: Curves.easeOutCubic,
      builder: (_, v, __) =>
          Text('${v.toStringAsFixed(decimals)}$suffix', style: style),
    );
  }
}

void toast(BuildContext context, String msg, {IconData? icon}) {
  final m = ScaffoldMessenger.maybeOf(context);
  if (m == null) return;
  m.hideCurrentSnackBar();
  m.showSnackBar(SnackBar(
    duration: Duration(milliseconds: 2200),
    content: Row(children: [
      if (icon != null) ...[
        Icon(icon, color: kAccent),
        SizedBox(width: 12),
      ],
      Expanded(child: Text(msg)),
    ]),
  ));
}

Future<bool> confirm(BuildContext context, String title, String body,
    {required String yes, required String no, Color? yesColor}) async {
  yesColor ??= kAccent;
  final r = await showAppDialog<bool>(context, (ctx) {
    final p = Pal.of(ctx);
    return DialogCard(
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(title,
              style: TextStyle(
                  color: p.text, fontSize: 22, fontWeight: FontWeight.w700)),
          const SizedBox(height: 10),
          Text(body, style: TextStyle(color: p.muted, fontSize: 15)),
          const SizedBox(height: 22),
          Row(children: [
            Expanded(
              child: TileButton(
                height: 54,
                color: p.card2,
                onTap: () => Navigator.pop(ctx, false),
                child: Text(no,
                    style: TextStyle(
                        color: p.text,
                        fontWeight: FontWeight.w600,
                        fontSize: 16)),
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: TileButton(
                height: 54,
                color: yesColor,
                onTap: () => Navigator.pop(ctx, true),
                child: Text(yes,
                    style: TextStyle(
                        color: onColor(yesColor!),
                        fontWeight: FontWeight.w700,
                        fontSize: 16)),
              ),
            ),
          ]),
        ],
      ),
    );
  });
  return r ?? false;
}
