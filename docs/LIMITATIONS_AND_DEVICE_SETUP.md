# Device setup, genuine isolation and Android limitations

ABUMUSA MULTI SPACE uses **real Android user/profile isolation**. That is the only way an app can host independent copies of another app with separate data and login sessions on a non-rooted phone. Android does not allow a normal app to create containers, so isolation needs one of two admin privileges held by Multi Space:

| Mode | What you get | How it is set up | Limits |
|---|---|---|---|
| **Profile owner (work profile)** | One isolated container; any number of clones inside it (each clone = one installed copy of the app) | In the app: Device Setup → Activate device admin → Create work profile | Android allows only **one** work profile per device |
| **Device owner** | Several isolated containers (users); one app can appear once per container, so N containers = N copies with independent logins | On a new/factory-reset phone via USB: `adb shell dpm set-device-owner com.abumusa.multispace/.engine.admin.MultiSpaceDeviceAdminReceiver` (command is copied from the app's Device Setup screen) | Android limits secondary users per device (often 3–4, varies by OEM); Huawei/Xiaomi devices sometimes hide the multi-user feature |

The app measures the real state through `DevicePolicyManager` and `UserManager` and shows it. If neither mode is configured, creation is blocked with an explanation — no fake success, no shortcuts to the original app.

## Step-by-step

### A. Work profile (recommended, no PC)
1. Install and open Multi Space.
2. Drawer → **Device Setup** → **Activate device admin**, confirm.
3. Tap **Create work profile**, confirm Android's prompt. Android creates a separate profile owned by Multi Space.
4. Return to Multi Space. The capability badge shows **isolated: ready**.
5. Add Applications → choose an app → create clones. "Launch" starts the app **inside** the profile; the app is installed there through the Play Store (opens the store in that profile) or a supplied APK.

### B. Device owner (multiple containers)
1. Start from a fresh phone (or factory reset). Do not add a Google account first.
2. Enable USB debugging, connect to a computer and run the command from Device Setup:
   `adb shell dpm set-device-owner com.abumusa.multispace/.engine.admin.MultiSpaceDeviceAdminReceiver`
3. Reopen Multi Space. Device Setup shows the device-owner mode.
4. New clones are placed into additional isolated users as needed (up to the administrator's container limit and what the device allows).

## What works per clone
- **Independent data and login**: each container is a separate Android user with its own app data directory. One account's data cannot be read by another clone.
- **Launch from dashboard**: Multi Space starts the clone inside its container through a trampoline activity, so the clone opens with the correct profile.
- **Rename, icon/accent, account label, private flag, delete**: stored in Room and applied to the clone's launcher entry inside the profile where Android allows.
- **Notifications**: because each clone runs as a different Android user, Android delivers notifications natively from the profile. The in-app **per-account notification feed** and per-account on/off toggles need Notification access; without it the feed stays empty and Multi Space says so instead of pretending.
- **Storage**: per-clone storage is read with Usage access (`StorageStatsManager`). Without that grant figures show "not measured". Cache clearing/erasure for a clone uses the device-owner/profile-owner APIs where permitted.

## Honest limitations (Android and third-party restrictions)
- **A normal app cannot clone apps.** Without the device-admin work profile or device owner, Multi Space can only explain the missing step.
- **One work profile per device.** Multiple independent **containers** require device owner. Inside the single work profile you can still install the same app once — Android does not allow two copies of the same package in one container. So "WhatsApp Account 1…4 in a work profile only" is not possible; each extra copy needs an extra container (device owner mode).
- **Some apps refuse to run in a profile or secondary user.** Banking apps with strong Play Integrity checks, DRM-protected streaming apps, and some apps that bind to the primary user may detect a managed profile and refuse to run or sign in. Multi Space classifies known ones as *limited* or *unsupported* with the reason; unknown apps are marked *limited* until tested on your device. Cloning is never claimed to have succeeded when Android rejects the launch.
- **Messaging apps still verify by phone number.** Each clone signs in independently, but WhatsApp/Telegram/etc. require a distinct phone number per account; that is the service's rule, not a cloning failure.
- **Google accounts and Play services.** Apps installed from Play Store inside a work profile need a Google account added to that profile. Gmail in a profile works only if that profile has a Google account. Secondary users need their own account set up too.
- **Notifications are managed by the container.** Android shows them; per-app notification channels can be adjusted in system settings. Independent notification *toggles* apply where the container's notification listener can see the clone.
- **Storage numbers are per Android user**, so a clone's number includes shared libraries of that container; exact per-app figures come from Usage access.
- **Deleting an instance** removes the package from its container; when the last instance in a container is removed the container can be removed too, reclaiming space. If Multi Space is uninstalled while a work profile/secondary user exists, remove that profile/user from Android Settings → Accounts/Users.
- **OEMs vary.** Some manufacturers (notably Huawei EMUI and certain Xiaomi builds) restrict multi-user or work-profile creation. The app reports the measured capability instead of guessing.
- **Administrator PIN is local.** The admin dashboard gate protects against casual access on the device; it is not a server-side authentication system. Administrators configured here are local roles and cannot see any third-party account content — Multi Space never has it.

## Verified vs unverified in this repository
The pure domain layer (limits, naming, PIN hashing, support classification) has JVM unit tests in `app/src/test`. Android compilation, APK packaging, provisioning flows, notification capture and on-device isolation could not be executed in the creation environment (no Android SDK/device) and must be verified on a real device as described above.
