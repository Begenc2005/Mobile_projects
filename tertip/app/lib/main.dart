import 'dart:async';
import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'core/l10n.dart';
import 'core/store.dart';
import 'screens/home_screen.dart';
import 'screens/intro_screen.dart';
import 'services/app_icon.dart';
import 'services/backup_service.dart';
import 'services/home_widget_service.dart';
import 'services/notifications.dart';
import 'ui/common.dart';
import 'ui/confetti.dart';
import 'ui/glow.dart';
import 'ui/theme.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
  final store = AppStore();
  Hx.store = store;
  L.resolve('');
  await store.load();
  Pal.glow = store.settings.glow;
  AccentColor.value = Color(store.settings.accent);
  await WidgetService.applyQueue(store);
  L.resolve(store.settings.lang);
  store.onPersist = (s) {
    Notifier.rescheduleAll(s);
    WidgetService.update(s);
  };
  runApp(TertipApp(store: store));
  // Heavy platform init after the first frame.
  unawaited(Notifier.init().then((_) async {
    Notifier.rescheduleAll(store);
    Future.delayed(const Duration(seconds: 4), () => Backup.autoDaily(store));
    Future.delayed(const Duration(seconds: 2), () => AppIcon.sync(store));
    WidgetService.update(store);
    if (store.settings.notifications) {
      await Future.delayed(const Duration(seconds: 2));
      Notifier.requestPermission();
    }
  }));
}

class TertipApp extends StatefulWidget {
  final AppStore store;
  const TertipApp({super.key, required this.store});

  @override
  State<TertipApp> createState() => _TertipAppState();
}

class _TertipAppState extends State<TertipApp> with WidgetsBindingObserver {
  bool _splash = true;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    Pal.glow = widget.store.settings.glow;
    widget.store.addListener(_onStore);
    Timer(const Duration(milliseconds: 1500), () {
      if (mounted) setState(() => _splash = false);
    });
  }

  String _lastLang = '';
  String _lastTheme = '';
  double _lastScale = 0;
  void _onStore() {
    final st = widget.store.settings;
    if (st.lang != _lastLang ||
        st.themeMode != _lastTheme ||
        st.uiScale != _lastScale ||
        st.glow != Pal.glow ||
        st.accent != AccentColor.value.toARGB32()) {
      final full =
          st.lang != _lastLang || st.accent != AccentColor.value.toARGB32();
      Pal.glow = st.glow;
      AccentColor.value = Color(st.accent);
      if (full) _rebuildAll();
      _lastLang = st.lang;
      _lastTheme = st.themeMode;
      _lastScale = st.uiScale;
      L.resolve(st.lang);
      setState(() {});
    }
  }

  /// Forces every element to rebuild (also const widgets), so a new accent
  /// colour or language shows up everywhere immediately.
  void _rebuildAll() {
    void rebuild(Element el) {
      el.markNeedsBuild();
      el.visitChildren(rebuild);
    }

    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) (context as Element).visitChildren(rebuild);
    });
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      // Apply habits ticked on the home screen widget, then refresh it
      // (the date may also have changed while in background).
      WidgetService.applyQueue(widget.store).then((_) {
        WidgetService.update(widget.store);
        if (mounted) setState(() {});
      });
    }
    if (state == AppLifecycleState.paused) {
      WidgetService.update(widget.store);
      Backup.autoDaily(widget.store);
    }
  }

  @override
  void didChangeLocales(List<Locale>? locales) {
    L.resolve(widget.store.settings.lang);
    setState(() {});
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    widget.store.removeListener(_onStore);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final mode = switch (widget.store.settings.themeMode) {
      'dark' => ThemeMode.dark,
      'light' => ThemeMode.light,
      _ => ThemeMode.system,
    };
    return StoreScope(
      store: widget.store,
      child: MaterialApp(
        title: 'Tertip',
        debugShowCheckedModeBanner: false,
        themeMode: mode,
        theme: buildTheme(Brightness.light),
        darkTheme: buildTheme(Brightness.dark),
        themeAnimationDuration: const Duration(milliseconds: 500),
        themeAnimationCurve: Curves.easeOutCubic,
        builder: (context, child) {
          final dark = Theme.of(context).brightness == Brightness.dark;
          return AnnotatedRegion<SystemUiOverlayStyle>(
            value:
                (dark ? SystemUiOverlayStyle.light : SystemUiOverlayStyle.dark)
                    .copyWith(
              statusBarColor: Colors.transparent,
              systemNavigationBarColor: Colors.transparent,
              systemNavigationBarContrastEnforced: false,
            ),
            child: ScaledApp(
              scale: widget.store.settings.uiScale,
              child: Stack(
                children: [
                  Celebration(key: celebrationKey, child: child!),
                  IgnorePointer(
                    ignoring: !_splash,
                    child: AnimatedOpacity(
                      opacity: _splash ? 1 : 0,
                      duration: const Duration(milliseconds: 550),
                      curve: Curves.easeOut,
                      child: const SplashView(),
                    ),
                  ),
                ],
              ),
            ),
          );
        },
        home: const GlowBackground(child: _Root()),
      ),
    );
  }
}

class SplashView extends StatefulWidget {
  const SplashView({super.key});
  @override
  State<SplashView> createState() => _SplashViewState();
}

class _SplashViewState extends State<SplashView>
    with SingleTickerProviderStateMixin {
  late final AnimationController _c = AnimationController(
      vsync: this, duration: const Duration(milliseconds: 1400))
    ..forward();

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final p = Pal.of(context);
    return Container(
      color: p.bg,
      alignment: Alignment.center,
      child: AnimatedBuilder(
        animation: _c,
        builder: (_, __) {
          final t = _c.value;
          final pop = Curves.elasticOut.transform((t * 1.6).clamp(0.0, 1.0));
          final ring = Curves.easeOutCubic.transform((t * 1.3).clamp(0.0, 1.0));
          final text =
              Curves.easeOut.transform(((t - 0.35) * 2).clamp(0.0, 1.0));
          return Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              SizedBox(
                width: 160,
                height: 160,
                child: Stack(
                  alignment: Alignment.center,
                  children: [
                    CustomPaint(
                      size: const Size(160, 160),
                      painter: _SplashRing(ring),
                    ),
                    Transform.scale(
                      scale: pop,
                      child: Transform.rotate(
                        angle: (1 - pop) * -pi / 4,
                        child: Container(
                          width: 104,
                          height: 104,
                          decoration: BoxDecoration(
                            borderRadius: BorderRadius.circular(32),
                            gradient: LinearGradient(
                              begin: Alignment.topLeft,
                              end: Alignment.bottomRight,
                              colors: [kAccentLight, kAccentDeep],
                            ),
                            boxShadow: [
                              BoxShadow(
                                  color: kAccent.withValues(alpha: 0.5),
                                  blurRadius: 40),
                            ],
                          ),
                          child: const Icon(Icons.local_fire_department_rounded,
                              color: Colors.white, size: 66),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 24),
              Opacity(
                opacity: text,
                child: Transform.translate(
                  offset: Offset(0, 20 * (1 - text)),
                  child: Column(
                    children: [
                      Text('Tertip',
                          style: TextStyle(
                              color: p.text,
                              fontSize: 40,
                              fontWeight: FontWeight.w800,
                              letterSpacing: 1.5,
                              decoration: TextDecoration.none,
                              fontFamily: 'Poppins',
                              fontFamilyFallback: kFontFallback)),
                      Text(tr('Build discipline, one day at a time'),
                          style: TextStyle(
                              color: p.muted,
                              fontSize: 14,
                              fontWeight: FontWeight.w500,
                              decoration: TextDecoration.none,
                              fontFamily: 'Poppins',
                              fontFamilyFallback: kFontFallback)),
                    ],
                  ),
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}

class _SplashRing extends CustomPainter {
  final double t;
  _SplashRing(this.t);
  @override
  void paint(Canvas canvas, Size size) {
    final r = Rect.fromLTWH(4, 4, size.width - 8, size.height - 8);
    canvas.drawArc(
        r,
        -pi / 2,
        2 * pi * t,
        false,
        Paint()
          ..shader = SweepGradient(
            colors: [kAccent, kAccentLight, kAccentDeep, kAccent],
          ).createShader(r)
          ..style = PaintingStyle.stroke
          ..strokeCap = StrokeCap.round
          ..strokeWidth = 5);
  }

  @override
  bool shouldRepaint(covariant _SplashRing old) => old.t != t;
}

/// Renders the whole app at [scale] of its natural size: layout happens in a
/// larger logical space which is then scaled down, so every size, font,
/// padding and icon shrinks uniformly (hit-testing stays correct).
class ScaledApp extends StatelessWidget {
  final double scale;
  final Widget child;
  const ScaledApp({super.key, required this.scale, required this.child});

  @override
  Widget build(BuildContext context) {
    final mq = MediaQuery.of(context);
    final s = scale.clamp(0.6, 1.2);
    // Very large system font sizes break layouts – keep them in a sane range.
    final text = mq.textScaler.clamp(minScaleFactor: 0.85, maxScaleFactor: 1.1);
    if (s == 1.0) {
      return MediaQuery(data: mq.copyWith(textScaler: text), child: child);
    }
    final data = mq.copyWith(
      size: mq.size / s,
      padding: mq.padding / s,
      viewPadding: mq.viewPadding / s,
      viewInsets: mq.viewInsets / s,
      systemGestureInsets: mq.systemGestureInsets / s,
      devicePixelRatio: mq.devicePixelRatio * s,
      textScaler: text,
    );
    return SizedBox.expand(
      child: FittedBox(
        fit: BoxFit.fill,
        alignment: Alignment.topLeft,
        child: SizedBox(
          width: data.size.width,
          height: data.size.height,
          child: MediaQuery(data: data, child: child),
        ),
      ),
    );
  }
}

/// Shows the introduction once, then the home screen.
class _Root extends StatefulWidget {
  const _Root();
  @override
  State<_Root> createState() => _RootState();
}

class _RootState extends State<_Root> {
  @override
  Widget build(BuildContext context) {
    final done = StoreScope.of(context).settings.onboarded;
    return AnimatedSwitcher(
      duration: const Duration(milliseconds: 700),
      switchInCurve: Curves.easeOutCubic,
      transitionBuilder: (c, a) => FadeTransition(
        opacity: a,
        child: ScaleTransition(
            scale: Tween(begin: 0.94, end: 1.0).animate(a), child: c),
      ),
      child: done
          ? const HomeScreen(key: ValueKey('home'))
          : IntroScreen(
              key: const ValueKey('intro'), onDone: () => setState(() {})),
    );
  }
}
