# MotoCare production audit

Audit date: 2026-08-12

## Result

MotoCare 1.0.6 passes the code, local-data, offline privacy, optimized-build, signing, emulator, upgrade, backup-security, and automated-test gates. It is ready for its GitHub APK release. Google Play publishing still requires representative physical-device checks and listing configuration.

## Verified

- `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleDebugAndroidTest`, `connectedDebugAndroidTest`, and the signed `assembleRelease` and `bundleRelease` builds pass.
- 21 JVM tests and 31 Android 17/API 37 emulator tests pass.
- The signed 1.0.6 APK reports version code 7, version name 1.0.6, minimum API 26, and target API 36.
- The signed APK verifies with Android APK Signature Scheme v2. Its SHA-256 signing-certificate digest matches the published 1.0.5 release.
- The signed AAB verifies as a signed bundle, and the APK, AAB, and matching R8 mapping file are archived together outside the repository.
- A signed `1.0.5 → 1.0.6` emulator upgrade ran the Room migration and preserved an existing motorcycle. A clean signed 1.0.6 install showed restore-capable onboarding and an empty garage with no sample records.
- Room is at schema version 5, with committed and tested non-destructive `1 → 2`, `2 → 3`, `3 → 4`, and `4 → 5` migrations.
- The `4 → 5` migration deterministically links unambiguous generated fuel and service odometer readings, preserves matching manual history, validates existing issue-to-service links, and adds `ON DELETE SET NULL` repair behavior.
- Records-only JSON restore accepts versions 1 through 5, upgrades legacy motorcycle and odometer rows, reconstructs unambiguous generated-reading links from version-4 backups, validates foreign keys and attachment owners, and rolls back the entire restore on failure.
- Portable ZIP backup includes a manifest, record counts, SHA-256 checksums, unique media references, safe archive paths, and bounded entry and extraction sizes.
- Portable restore is transactional: database records are replaced only after validation, included media is copied into private app storage, unavailable media is reported and cleared safely, and failed restores preserve current data.
- Portable backup tests cover attachment round-trip and access, unavailable media, preview counts, unsafe archive rejection, and rollback behavior.
- Backup restore is available from onboarding as well as Settings, and both portable and records-only backups show a preview before confirmation.
- Dashboard parking uses the configured PHP 40 default, confirms motorcycle/date/amount, and exposes Undo after insertion.
- Inactive maintenance templates can be reviewed and restored; permanent deletion is confirmed and preserves service records while removing only the deleted schedule links.
- Fuel economy uses traceable full-tank intervals, includes intervening partial fills, rejects decreasing-odometer intervals, and provides weighted monthly economy plus six-month spending trends.
- Fuel and service odometer rows carry unique source ownership; direct deletion is blocked and source record edits or deletion affect only the owned reading.
- Issue media references survive edit and resolution changes. Resolved issues can link or relink a same-motorcycle service record, and deleting that service safely clears the link without deleting the issue.
- The merged manifest contains no network, broad storage, location, camera, microphone, or contacts permissions. An instrumentation test enforces this contract.
- Android cloud backup and device-to-device transfer remain disabled; the FileProvider exposes only restored portable-backup media from app-private storage.
- Onboarding, dashboard quick logging, parking confirmation and Undo, backup tools, bottom navigation, and the scrollable issue-resolution flow were checked for large-font reachability without clipped actions.
- Adaptive, themed monochrome, and notification icons build successfully.
- Git commits use the configured human author and conventional commit subjects; no signing material or credentials are tracked.

## Non-blocking maintenance findings

- Lint reports dependency-update availability and a KSP migration suggestion. These are maintenance opportunities, not correctness or release errors; dependency upgrades should be handled as a separately tested change.
- The release bundle uses the owner's self-signed upload certificate, as expected for Android app signing. The keystore and Keychain credential remain outside the repository.

## Release-owner gate

Complete every unchecked item in [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md), especially:

- run TalkBack, light/dark, notification, portable-backup, and attachment smoke tests on representative physical devices, including an API 26 device or emulator;
- complete Play data safety/content rating, support and store copy, and final screenshots before any Google Play submission;
- retain the signing keystore, signed AAB, and matching R8 mapping file securely.
