# Tertip — habit tracker

Build good habits, quit bad ones. Every "premium" feature is unlocked.

## Features
- **Build & Quit habits**, tracked as a task, an amount (with unit) or a timer
- Week strip with per-habit dots and daily progress rings, month calendar
- Repeat on selected week days (every N weeks), every N days, X times per week,
  specific days of the month, or X days in every N-day period
- Start/end dates, unlimited reminders (local notifications)
- 24 colors + custom color wheel, emoji per habit
- Habit detail: current/best streak, habit strength chart, weekday activity,
  weekly chart vs target, editable history calendar, yearly heatmap
- Global statistics: perfect-day streaks, completion rate, time/amount tracked,
  30-day trend, heatmap, per-habit overview
- Skip days, edit past values, archive, reorder
- Confetti & "Perfect day" celebrations, haptics, smooth animations everywhere
- Android home screen widget, JSON backup/restore via clipboard
- Dark / light / system theme, English / Türkçe / Türkmençe

## Build
CI: `.github/workflows/build-tertip-apk.yml` publishes the APK to the
`tertip-latest` release.

Locally:
```bash
flutter create --org tm.tertip --project-name tertip --platforms android .
rm -f test/widget_test.dart
python3 tool/setup_platforms.py
flutter build apk --release
```

Optional stable signing: add repository secrets `TERTIP_KEYSTORE_B64`
(base64 of a JKS with alias `tertip`) and `TERTIP_KEYSTORE_PASSWORD`.
