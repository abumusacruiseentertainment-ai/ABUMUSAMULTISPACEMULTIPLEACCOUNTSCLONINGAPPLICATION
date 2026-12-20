# ABUMUSA MULTI SPACE

Native Android application (Kotlin, Jetpack Compose, Room) for running several independent accounts of the same app on one phone. Each cloned instance lives in a **real Android isolation container** — either a work profile owned by Multi Space (profile owner) or a separate Android user (device owner) — so each clone has its own app data, login session, notifications and storage footprint.

Multi Space never creates shortcuts to the original app and never pretends a clone succeeded. If the device has not been provisioned for isolation, the app says exactly which Android step is missing and blocks creation.

## What is real vs. what depends on your device

| Capability | Requires |
|---|---|
| Clone apps into an isolated container, launch them from the dashboard, keep sessions | Work profile created by Multi Space (no PC, 1 container) **or** device owner via one `adb` command on a new phone (multiple containers) |
| Independent notifications per clone | Android delivers them automatically because each container has its own user; the in-app per-account feed additionally needs Notification access |
| Per-clone storage figures | Usage-access permission (Android Settings → Special access) |
| App PIN lock, fingerprint unlock, auto-lock | Works on any device; PIN hash is stored in an AES-256-GCM encrypted store (Android Keystore) |
| PIN / biometric recall, private space, secure erase, audit log | Local only; nothing is uploaded unless you enable the optional cloud sync |

See [`docs/LIMITATIONS_AND_DEVICE_SETUP.md`](docs/LIMITATIONS_AND_DEVICE_SETUP.md) for the full device setup walkthrough and the honest list of Android restrictions (why banking, DRM and some messaging apps refuse to run in a profile, why WhatsApp first-run SMS needs the phone number per clone, etc.).

## Project layout

```
app/src/main/java/com/abumusa/multispace/
  domain/        Pure Kotlin rules (limits, naming, PIN hashing, support classification) + JVM unit tests
  data/db/       Room entities, DAOs, database
  data/repo/     Instance, catalog, notification, policy and admin repositories
  data/prefs/    Settings store (DataStore)
  data/cloud/    Optional cloud sync + update manifest checker
  engine/        Isolation engine: provisioning, install/launch inside a profile, storage inspection, notification listener
  security/      AES-GCM Keystore-backed secure store (PIN hash, admin PIN, cloud token)
  di/            AppContainer (manual DI)
  ui/            Compose theme, navigation, drawer, MainActivity, AppViewModel
  ui/screens/    Home, Add Applications, My Cloned Apps, Multiple Accounts, Notifications,
                 Storage Management, Privacy and Security, Settings, Help and Support,
                 Administrator Dashboard, Device Setup, Lock screen
app/src/test/    JVM unit tests for the pure domain layer
```

## Build

Requirements: Android Studio (or JDK 17 + Android SDK 35), a connected device or emulator running API 30+.

Use Gradle 8.9+ (AGP 8.7.3), JDK 17+, and Android SDK 35. No Gradle wrapper binaries are committed; let Android Studio generate the wrapper on first open, or run `gradle wrapper --gradle-version 8.11.1` once, then:

```bash
gradle :app:assembleDebug          # APK (or ./gradlew after generating the wrapper)
gradle :app:testDebugUnitTest      # domain unit tests
```

`minSdk = 29`, `targetSdk = 35`, Kotlin 2.0, Compose Material 3, Room with KSP.

### Dependency lockfile and vulnerability scanning

Dependency locking is enabled for all configurations in `app/build.gradle.kts`, so building once with `--write-locks` records every resolved version. `:app:assembleDebug` resolves app dependencies (including debug-only tooling and KSP processors) and `:app:testDebugUnitTest` resolves test dependencies:

```bash
gradle :app:assembleDebug :app:testDebugUnitTest --write-locks   # writes app/gradle.lockfile
git add app/gradle.lockfile && git commit -m "Add resolved dependency lockfile"
```

Commit `app/gradle.lockfile` so AppJet's dependency scan (OSV) and any CI scanner can inspect the real resolved graph. The lockfile cannot be produced in a headless environment without Gradle/Android SDK; it must be generated on a workstation or CI runner.

An Android-capable workflow is included at `.github/workflows/android-ci.yml`:

* **Android CI** (push / pull request) runs the domain unit tests and assembles the debug APK on GitHub's Android runners, and uploads `app/gradle.lockfile` as the `gradle-lockfile` artifact.
* **Export dependency lockfile** (manual `workflow_dispatch`) runs the same resolution and commits `app/gradle.lockfile` back to the selected branch, after which the dependency security scan can inspect real resolved versions. The job needs workflow write permission (repository Settings → Actions → General → Workflow permissions); enable "Read and write permissions" if the push is rejected.

### Optional integrations (off by default)

* **Firebase** — off unless built with `-Pmultispace.enableFirebase=true`; see `docs/FIREBASE_SETUP.md`.
* **Cloud sync** — only uploads settings/policy the user explicitly chooses; no third-party app data is ever synced.
* **Update manifest** — administrator enters a URL in the Admin dashboard; the app only checks a JSON version manifest.

## First run

1. Install the APK and open **Device Setup** from the drawer.
2. Activate the Multi Space device admin.
3. Choose **Work profile** (instant, one isolated container) or **Device owner** (multiple containers; requires the `adb shell dpm set-device-owner …` command shown on screen on a fresh phone).
4. Optionally grant Usage access (storage figures) and Notification access (per-account feed).
5. Open **Add Applications**, scan, pick an app marked supported, and create a clone.

## Privacy

Multi Space stores only metadata about clones (app package, your chosen label/account name, state, timestamps, storage usage, optional per-clone note). It never asks for, reads or stores third-party passwords, OTPs or message content. Administrators cannot access user messages or account credentials.
