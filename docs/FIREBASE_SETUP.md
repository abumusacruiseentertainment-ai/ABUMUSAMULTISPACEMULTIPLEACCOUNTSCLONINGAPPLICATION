# Optional Firebase integration

Multi Space builds and runs fully offline by default. Firebase (authentication and remote settings) is opt-in:

1. Create a Firebase Android app with package name `com.abumusa.multispace` and download `google-services.json` into `app/`.
2. Enable the Google Services plugin in `settings.gradle.kts` / `app/build.gradle.kts` if you added it, and build with `-Pmultispace.enableFirebase=true`.
3. Sign-in is optional. Multi Space uses local accounts by default; cloud sync only uploads app settings and policy values the user chooses to sync — never third-party app data, passwords or messages.

No Firebase credentials are required for the default build, and none are stored in this repository.
