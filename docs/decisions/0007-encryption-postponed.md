# 0007 Database encryption is postponed

Status: accepted
Date: 2026-12-11

## Context
The database holds personal data. Encrypting it (for example with
SQLCipher) protects it on a lost or rooted device, but adds a native
dependency, key handling, migration questions and build complexity on
both platforms.

## Decision
No encryption work for now. The app relies on the operating system's
app sandbox and device encryption. Encryption will be revisited before a
public release or when sync or backups leave the device.

## Consequences
- Simpler setup while the core features are built.
- The database file is readable on a rooted device or from an unencrypted
  backup.
- Adding encryption later needs a one-time migration of the existing file.
