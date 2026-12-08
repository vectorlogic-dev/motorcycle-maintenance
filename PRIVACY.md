# MotoCare privacy

MotoCare is designed as an offline, single-device application.

## Data handling

- Motorcycle profiles, maintenance history, costs, document details, and preferences are stored locally on the device.
- MotoCare does not require an account and does not send data to a MotoCare server.
- MotoCare does not include analytics, advertising SDKs, or user tracking.
- Photos, videos, receipts, backups, and exports are selected or created through Android's system document picker. The database stores URI references rather than media binaries.
- A portable backup copies every attachment MotoCare can access into a user-selected ZIP file. Restoring one copies included media into MotoCare's private app storage and stores only URI references in the database. Nothing is transmitted.
- Notifications are opt-in and generated locally from the user's saved dates, mileage, and preferences.

## User control

The user controls backup and export destinations. MotoCare previews and validates portable ZIP and records-only JSON backups before asking for confirmation. A restore replaces current MotoCare records only after validation succeeds. Uninstalling the app removes its private database, preferences, and media imported from a portable backup; files exported through the document picker remain in the selected location.

## Permissions

MotoCare requests notification permission on supported Android versions. It does not request broad storage access, location, contacts, camera, microphone, or network access.

Android may also declare non-runtime WorkManager permissions for scheduled local reminders, including wake lock, boot completion, and foreground-service support. MotoCare's automated manifest test rejects network, broad storage, location, camera, microphone, and contacts permissions.

This document describes version 1.0.7 and should be reviewed whenever dependencies or data handling change.

## Contact

Privacy or support questions can be sent to [motocaresupport@icloud.com](mailto:motocaresupport@icloud.com).
