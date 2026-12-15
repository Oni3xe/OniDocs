# OniDocs

A fast, offline file manager for Android, inspired by [yazi](https://github.com/sxyazi/yazi) and built for one-thumb, D-pad and keyboard use.

OniDocs is part of the **Oni suite**, a set of Android apps built on [ChromeKit](https://github.com/Oni3xe/ChromeKit), so it shares its look and themes with OniLauncher and the other Oni apps.

<p align="center"><img src="docs/screenshots/browser.webp" alt="OniDocs file browser" width="260"></p>

## Features

- **Miller columns**: the parent folder peeks on the left and a live preview of images and folders sits below (or beside, in landscape). Tap the parent column to go up.
- **Circle clicker**: one on-screen control. Tap or hold the ring to move, and use the centre for select mode, unselect mode and the options menu. Each centre gesture can be reassigned in Settings, and the clicker's size and height are adjustable.
- **Options menu** with Open, Copy, Cut, Paste, Rename, New file, New folder, Delete and Preview.
- **Multi-select**: turn on select mode and every item you pass over is selected.
- **All your storage**: internal storage, SD cards and USB drives, with free space shown.
- **Safe file operations**: names are validated, overwrites and deletes always ask first, and delete never follows links or leaves your storage.
- **Opens anything** through your installed apps, and hands `.apk` files to the system installer.
- **Hardware keys and D-pad** work everywhere.
- **Themes, glass and shadow** in Settings, or follow the theme of OniLauncher.

## Privacy and permissions

No internet permission. No ads, analytics or crash reporting.

| Permission | Why |
|---|---|
| All files access (Android 11+) | To browse and manage every folder in shared storage. You grant it on the system screen. |
| Install unknown apps | Only so opening an `.apk` can hand it to the system installer, which still asks you to confirm. |
| Storage (Android 8–10) | The same file access on older Android versions. |

## Install

Download the latest APK from the [GitHub releases page](https://github.com/Oni3xe/OniDocs/releases/latest). F-Droid and Play Store releases are planned.

Runs on Android 8.0+ (minSdk 26).

## Build

Requirements: JDK 21 and Android SDK platform 37.

```bash
git clone --recurse-submodules https://github.com/Oni3xe/OniDocs.git
cd OniDocs
./gradlew assembleDebug         # APK in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest     # unit tests
./gradlew lintDebug             # lint
```

Already cloned without submodules? Run `git submodule update --init`.

### ChromeKit

[ChromeKit](https://github.com/Oni3xe/ChromeKit) is a git submodule at `chromekit/`, pinned to v1.6.0. It provides the design tokens, themes, fonts and shared HUD components. The token files listed in [`chromekit.json`](chromekit.json) are generated, so don't edit them by hand:

```bash
python3 chromekit/tools/gen_tokens.py --config chromekit.json --root .            # regenerate
python3 chromekit/tools/gen_tokens.py --config chromekit.json --root . --check    # verify
python3 chromekit/tools/check_standard.py --config chromekit.json --root .        # design rules
```

## Credits

- Inspired by [yazi](https://github.com/sxyazi/yazi) by sxyazi and contributors (MIT).

## License

OniDocs is free software under the [GNU General Public License v3.0](LICENSE).

The Rajdhani and JetBrains Mono fonts come with ChromeKit under the SIL Open Font License 1.1 (see `chromekit/fonts/`).

The OniDocs name and logo are not covered by the licence. If you publish a fork, please give it a different name and icon.
