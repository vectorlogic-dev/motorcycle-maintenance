# MotoCare release checklist

## Quality

- Run `./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest bundleRelease`.
- Run `./gradlew connectedDebugAndroidTest` on an API 26+ emulator or device.
- Smoke-test onboarding and confirm a fresh installation starts with an empty garage.
- Confirm the initial odometer date opens a calendar and cannot be placed after later odometer history.
- Install the signed APK over the previous signed release and confirm existing local records remain available.
- Check light, dark, large-font, and TalkBack navigation on a physical device.
- Verify notification permission, channel settings, and reminder opt-outs.
- Create a portable ZIP backup, inspect its preview, restore it, and compare motorcycle, record, and attachment counts.
- Confirm an invalid or corrupted portable backup is rejected without replacing current records.
- Restore a backup from onboarding and confirm included photos, receipts, and problem media still open.
- Create and restore a records-only JSON backup to retain compatibility with earlier releases.
- Edit and resolve an issue with attached media; confirm the media still opens and the issue can be linked to a service record for the same motorcycle.
- Edit and delete fuel and service records; confirm only their linked odometer readings change and matching manual readings remain available.
- Open every CSV export in a spreadsheet application.

## Store preparation

- Review the adaptive launcher and themed monochrome icon on representative OEM launchers.
- Confirm the release `versionCode` and `versionName` are higher than the last uploaded release.
- Configure release signing outside source control using all four Gradle properties:
  - `MOTOCARE_RELEASE_STORE_FILE`
  - `MOTOCARE_RELEASE_STORE_PASSWORD`
  - `MOTOCARE_RELEASE_KEY_ALIAS`
  - `MOTOCARE_RELEASE_KEY_PASSWORD`
- Keep those values in the release owner's Gradle user properties or CI secret store—never in this repository.
- Run `./gradlew bundleRelease`; an unsigned bundle is produced when the four properties are absent.
- Generate a signed Android App Bundle and inspect it with Android Studio's APK Analyzer.
- Archive `app/build/outputs/mapping/release/mapping.txt` with every release so obfuscated stack traces can be retraced.
- Complete the Play data-safety form using `PRIVACY.md` and use `https://vectorlogic-dev.github.io/motorcycle-maintenance/privacy/` as the privacy-policy URL.
- Capture phone screenshots in light and dark themes.
- Confirm the app name, short description, full description, content rating, and `motocaresupport@icloud.com` support contact.

## Final safety checks

- Confirm no network, analytics, advertising, or broad storage permissions were introduced.
- Confirm the automated merged-manifest permission test passes.
- Confirm Room migrations work from every previously released schema.
- Confirm backup restore is compatible with the release schema.
- Confirm no motorcycle or record data is created before the user adds it.
