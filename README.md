# Apple TV for Android

An Apple TV-inspired home screen for Android TV and Google TV, built on the CleanYourTV launcher.

This project adapts the visual language of Apple TV to Android TV hardware and D-pad navigation. The goal is a clean, cinematic home screen with a content-focused top shelf, a translucent six-app dock, and quick access to the rest of the apps installed on the TV.

> **Status: in development.** The launcher is being customized and tested for a TCL Android TV. It is not an official Apple product and does not run tvOS.

## Design direction

- **Content-first home screen:** a prominent top-shelf area for featured app artwork and content.
- **Six-app dock:** YouTube, Netflix, Disney+, Prime Video, Max, and Apple TV.
- **Translucent dock treatment:** a restrained glass-style surface that keeps the content visible.
- **TV-friendly navigation:** predictable D-pad focus and remote-control interaction.
- **Keep your apps:** the launcher is intended to display installed apps without removing them.
- **Lightweight Android implementation:** designed to work within the limits of TV hardware.

The visual reference is Apple TV's home screen, especially its featured artwork, favorite-app dock, and large focused app icons. This project recreates that layout using Android TV components rather than Apple's proprietary software.

## Build

The repository includes a GitHub Actions workflow that builds the Android launcher and runs the project's checks.

1. Open the **Actions** tab.
2. Select the **CI** workflow.
3. Choose **Run workflow** to start a build manually.
4. When it succeeds, download the `appletv-android-release` artifact from that workflow run.

The artifact contains the installable release APK.

## Install

Install the APK on an Android TV device using ADB:

```bash
adb install -r app-release.apk
```

To connect to a TV over your local network, enable the appropriate ADB debugging option in the TV's Developer options and connect with:

```bash
adb connect TV_IP_ADDRESS:5555
adb -s TV_IP_ADDRESS:5555 install -r app-release.apk
```

Replace `TV_IP_ADDRESS` with the TV's local IP address. ADB network access should be turned off again when you are finished.

**Do not disable the existing system launcher until the replacement has been installed, selected as the Home app, and tested successfully.** Keep a recovery path to the stock launcher.

## Configuration

The launcher configuration is in:

`launcher/app/src/main/res/values/config.xml`

The current dock order and visual settings are configured there. Changes to the launcher should preserve the user's installed apps and essential Android TV services.

## Credits

This project builds on [CleanYourTV](https://github.com/Gathin23/cleanyourtv) by Gathin23. The upstream project provides the Android TV launcher and TV-management tooling that this repository customizes.

Apple and Apple TV are trademarks of Apple Inc. This is an independent, unofficial project and is not affiliated with, endorsed by, or sponsored by Apple.

## License

See [LICENSE](LICENSE) for the applicable license.
