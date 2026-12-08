# MotoCare

MotoCare is a private, offline-first Android app for tracking motorcycle maintenance, mileage, fuel, expenses, documents, coverage, and ownership costs.

[Download APK](https://github.com/vectorlogic-dev/motorcycle-maintenance/releases/latest/download/MotoCare.apk) · [Website](https://vectorlogic-dev.github.io/motorcycle-maintenance/) · [Privacy policy](https://vectorlogic-dev.github.io/motorcycle-maintenance/privacy/) · [Support](mailto:motocaresupport@icloud.com)

## Screenshots

<p align="center">
  <img src="docs/images/onboarding.png" alt="MotoCare onboarding screen" width="30%">
  <img src="docs/images/dashboard.png" alt="MotoCare motorcycle dashboard" width="30%">
  <img src="docs/images/maintenance.png" alt="MotoCare maintenance schedules" width="30%">
</p>

## Features

- Multiple motorcycle profiles with purchase details, drive and cooling equipment, masked optional identifiers, and restorable archiving
- Home shows fuel economy, upcoming maintenance, recorded monthly running costs, and quick logging with a PHP 35 parking default
- Catch up on known parking dates in a batch with Undo, record rough monthly parking estimates separately, and mark missing fill-ups
- Date-aware odometer history with correction confirmation, backdated entries, automatic riding-rate summaries, and protected fuel/service readings
- Research-backed editable starter maintenance schedules with mileage and time-based reminders, inactive-item restore, and permanent cleanup
- Service history, problem tracking with optional linked repair records, and durable viewable or removable receipt and media references
- Fuel logs with running economy on each entry, full and partial fill tracking, and six-month economy and spending trends
- Expense tracking with daily, monthly, and annual summaries
- Editable financing schedules, dated payment status, balances, rebates, and payoff estimates
- Registration, insurance, coverage, and document-expiry tracking
- Six-month cost and distance reports with native charts
- Validated portable ZIP backup with accessible attachments, records-only JSON compatibility, onboarding restore, and CSV exports
- Light, dark, and system themes with accessible font scaling and adaptive navigation labels

MotoCare starts with an empty garage. Add only the motorcycles and records you want to track, and confirm maintenance intervals using the motorcycle owner's manual or dealer booklet.

The methodology and official references behind the model-agnostic starter schedule are documented in [Starter maintenance template sources](docs/MAINTENANCE_TEMPLATE_SOURCES.md).

Product lessons from Honda RoadSync and Yamaha Y-Connect, including why MotoCare does not directly sync with either service, are documented in [Connected motorcycle app research](docs/CONNECTED_MOTORCYCLE_RESEARCH.md).

## Install

Download the [latest MotoCare APK](https://github.com/vectorlogic-dev/motorcycle-maintenance/releases/latest/download/MotoCare.apk) on a device running Android 8.0 or later. Android may ask you to allow installs from the browser or file manager used to open the APK.

## Private by design

- No account or sign-in
- No advertising, analytics, or user tracking
- No network, location, camera, microphone, contacts, or broad storage permission
- App data stays on the device
- Backups, exports, receipts, and attachments use Android's system document picker; restored portable-backup media is copied into private app storage
- Optional reminders are calculated locally from saved dates and mileage

See the [privacy policy](https://vectorlogic-dev.github.io/motorcycle-maintenance/privacy/) for complete details.

## Technology

MotoCare is built with Kotlin, Jetpack Compose, Material 3, Room, Hilt, Coroutines and Flow, WorkManager, DataStore, and Navigation Compose.

## Build

Requirements:

- Android Studio with JDK 17
- Android SDK 36

```shell
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew lintDebug
```

Run instrumentation tests with an emulator or device connected:

```shell
./gradlew connectedDebugAndroidTest
```

## Support

Questions and feedback are welcome at [motocaresupport@icloud.com](mailto:motocaresupport@icloud.com).

## License

MotoCare is open-source software licensed under the [Apache License 2.0](LICENSE).

Copyright © 2026 vectorlogic.
