# DroidScope

DroidScope is an Android hardware information and monitoring app. Version 0.2.0 introduces a bottom-navigation layout, an AMOLED-black default theme, and in-app settings.

## v0.2.0 features
- Bottom navigation: Home, CPU, GPU, Memory and Battery
- AMOLED black default theme, plus Dark grey and Light choices
- Settings for live monitoring and refresh interval (1, 2 or 5 seconds)
- Live battery, memory and CPU information where Android exposes it
- Device, display, app-data storage and basic thermal information
- Optional Shizuku connection and permission status
- Android 8.0 (API 26) and newer

## Build with GitHub Actions
1. Put the contents of this project directly in the root of your GitHub repository.
2. Open **Actions** and select **Build DroidScope APK**.
3. Run the workflow, or push a commit to `main`.
4. Open the completed workflow run and download the `DroidScope-v0.2.0-debug` artifact.
5. Extract the artifact ZIP and install `app-debug.apk` on your Android device.

## Shizuku
Shizuku is optional. Start Shizuku and grant DroidScope permission from the app's Settings screen. This version displays connection and authorization status only; privileged diagnostic command execution is not implemented yet.

## Measurement limitations
Android and device manufacturers restrict access to some measurements. GPU utilization, a reliable GPU model string, battery health/cycle count, and some thermal sensors may not be exposed to ordinary apps. DroidScope reports unavailable information instead of inventing values. RAM usage is a system-wide estimate, and storage figures refer to the app data volume rather than the entire physical drive.

This is a debug build for testing, not a Play Store release.
