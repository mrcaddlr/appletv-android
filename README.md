# Apple TV for Android TV

An Apple TV-inspired home screen for Android TV, with a companion app for managing the installation from your Android phone.

This is a personal fork of [CleanYourTV](https://github.com/Gathin23/cleanyourtv). The goal here is a cinematic, content-led home screen with a translucent six-app dock, clean navigation, and a phone-based setup flow.

## What this fork includes

- **Apple TV-inspired launcher** with a cinematic top shelf, large rounded app icons, subtle focus movement, and a six-app dock.
- **Customizable home screen** with launcher configuration and theme support.
- **TV Companion for Android** to find a compatible TCL Android TV on the local network, connect over ADB, install launcher updates, manage selected system apps, restore changes made by the companion, and switch the default Home app.
- **Builds from GitHub Actions** so the launcher and phone companion APKs can be downloaded without building locally.

## Downloads

Open [Latest Releases](https://github.com/mrcaddlr/appletv-android/releases/tag/latest).

- **Apple TV launcher APK**: install on the Android TV.
- **TV Companion APK**: install on your Android phone.

You can also get the APKs from the [latest successful Actions run](https://github.com/mrcaddlr/appletv-android/actions), under its Artifacts section.

## TV requirements

The companion currently targets the TCL Android TV setup this fork is being developed against.

Before connecting:

1. Put the phone and TV on the same local Wi-Fi network.
2. Enable Developer options and network ADB debugging on the TV. The current companion scans for the legacy ADB connection on port `5555`.
3. Open TV Companion and let it search for the TV.
4. Approve the Android debugging authorization prompt shown on the TV.

ADB authorization is required. The app does not bypass the TV's confirmation prompt.

**Important:** network ADB grants powerful access to the TV. Only enable it on a trusted network, approve your own phone, and turn debugging off again when setup is finished.

## Install the launcher

1. Install **TV Companion** on your Android phone.
2. Enable network ADB debugging on the TV and approve the connection prompt.
3. In TV Companion, choose **Find TV**.
4. Choose **Download and install launcher**.
5. When installation completes, choose **Use Apple TV launcher** to make it the default Home app.

Keep the stock Google TV launcher enabled until the replacement has installed, opened, and been selected successfully. You can use **Switch back to Google TV** in the companion to change Home back.

## TV Companion features

- Find a compatible TV on the same Wi-Fi network.
- Download the latest launcher release and install it over ADB.
- View system packages and selectively disable supported apps without uninstalling them.
- Restore package changes recorded by the companion.
- Switch between the Apple TV launcher and Google TV Home.

The companion is still under development. Device discovery and ADB behavior can vary across TV firmware. Package management is deliberately limited; do not disable system components unless you know what they do.

## Build from source

The Android project is in `launcher/`. The phone companion module is in `phone-installer/`.

Requirements:

- JDK 17
- Android SDK platform 34
- Android build-tools 34.0.0

Build both APKs from the repository root:

```bash
cd launcher
./gradlew --no-daemon :app:assembleRelease :phone-installer:assembleRelease
```

Outputs:

- `launcher/app/build/outputs/apk/release/app-release.apk`
- `phone-installer/build/outputs/apk/release/`

GitHub Actions runs the build, tests, and lint checks on pushes to `main`. See [Actions](https://github.com/mrcaddlr/appletv-android/actions).

## Project layout

| Path | Purpose |
|---|---|
| `launcher/app/` | Android TV launcher |
| `phone-installer/` | Android phone companion |
| `themes/` | Launcher themes |
| `docs/` | Launcher and project documentation |
| `.github/workflows/ci.yml` | Build and release workflow |

## Credits

The launcher is based on the open-source [CleanYourTV](https://github.com/Gathin23/cleanyourtv) project. This fork maintains its own launcher configuration, companion app, and design direction.

## License

See [LICENSE](LICENSE).
