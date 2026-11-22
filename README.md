# FixIt Air

An **unofficial, 100% offline Android companion app** by Imagination Labs that brings customizable app notification vibrations, timezone-aware quiet hours, wrist wake-up alarms, and quick nap timers to the **Fitbit Air** wearable over Bluetooth Low Energy (BLE).

> **Privacy First:** FixIt Air does not request the `INTERNET` permission, collects zero analytics, and never reads, stores, or transmits notification message text. Everything runs strictly on your device.

## Features

- **Custom App Notification Alerts** — Assign **Single Tap**, **Double Pulse**, or **Triple Pulse** wrist vibrations to any installed app on your phone (with an 8-second per-app burst cooldown to prevent group-chat buzz storms).
- **Fitbit Air Golden Gate BLE Bridge** — Communicates directly with the band while preserving your existing Google Health vibration strength and handing the BLE channel cleanly back to Google Health after every alert.
- **Wrist Alarms & Quick Nap Timers** — Schedule one-time or recurring 12-hour AM/PM alarms and one-tap nap timers (`15m`, `20m`, `30m`, `45m`, `60m`) that bypass Quiet Hours, pulse continuously until dismissed/snoozed from your phone or lock screen, and optionally ring your phone as a **Phone Fallback** if the band is out of range.
- **Timezone-Aware Quiet Hours** — Configure 12-hour AM/PM quiet schedules that automatically follow your device's current local timezone whenever you travel.

## Privacy Policy

The Privacy Policy is hosted via GitHub Pages from [`docs/privacy-policy.html`](docs/privacy-policy.html).

## Building from Source

1. Open the project in Android Studio (AGP 9.5+, JDK 11+).
2. Run unit tests:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
3. Build a debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
4. Build an R8-optimized release APK:
   ```bash
   ./gradlew :app:assembleRelease
   ```

## Disclaimer

FixIt Air is an independent, unofficial community companion app developed by Imagination Labs. It is not affiliated with, endorsed by, or sponsored by Fitbit or Google LLC.
