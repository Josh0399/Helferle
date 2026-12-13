# 0019 Cloud backup is opt-in

Status: accepted
Date: 2026-12-13

## Context
Android's Auto Backup was on by default, so todos, lists and chats could reach
Google's cloud backup without the user choosing it (principle 1). Turning it off
for good would mean a lost phone loses everything, and sync does not exist yet.

## Decision
- A "Cloud backup" switch in Settings, **off by default**.
- Android: `HelferleBackupAgent` overrides `onFullBackup` and only calls the
  default backup if the switch is on. `allowBackup` and the XML rules stay, so
  the API key is still never included.
- A direct phone-to-phone transfer is allowed even with the switch off.

## Consequences
- Turning the switch off does not delete a backup that already exists.
- Android documents overriding `onFullBackup`, but not this exact use. It must
  be checked on a device after changes (`adb shell bmgr backupnow
  dev.josh.helferle`).
- iOS has its own iCloud backup, which this does not control. To decide when iOS
  is built.
