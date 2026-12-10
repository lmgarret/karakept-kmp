<p align="center">
  <img src="fastlane/metadata/android/en-US/images/featureGraphic.png" alt="Karakept — Your Karakeep bookmarks, offline, on any screen" width="720" />
</p>

<p align="center">
  A Kotlin Multiplatform client for <a href="https://github.com/karakeep-app/karakeep">Karakeep</a> — manage your bookmarks on Android, MacOS and Linux Desktop.
</p>

<p align="center">
  <strong>Compose Multiplatform</strong> &bull; <strong>Material Design 3</strong> &bull; <strong>Offline-first</strong>
</p>

<p align="center">
  <a href="https://github.com/lmgarret/karakept-kmp/actions/workflows/ci.yml"><img src="https://github.com/lmgarret/karakept-kmp/actions/workflows/ci.yml/badge.svg" alt="CI" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-yellow.svg" alt="License: MIT" /></a>
</p>

---

## Screenshots

<table align="center">
  <tr>
    <td align="center">
      <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Android — Bookmark list" width="200" />
      <br /><em>Android — Bookmark list</em>
    </td>
    <td align="center">
      <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="Android — Reader view" width="200" />
      <br /><em>Android — Reader view</em>
    </td>
    <td align="center">
      <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" alt="Android — E-ink settings" width="200" />
      <br /><em>Android — E-ink settings</em>
    </td>
  </tr>
  <tr>
    <td align="center" colspan="3">
      <img src="docs/screenshots/screenshot_linux_bookmark_list_and_reader.png" alt="Linux Desktop — Navigation, bookmark list, and reader" width="480" />
      <br /><em>Linux Desktop — Navigation drawer, bookmark list, and reader</em>
    </td>
  </tr>
</table>

## Features

- Browse, search, and filter bookmarks synced from your Karakeep server
- Customizable bookmark list layout (grid/list, density, sorting)
- Built-in reader view with customizable appearance
- Highlight support for saved articles
- Tag management and filtering
- Hierarchical list/folder navigation
- Offline access with local database
- System tray on Linux and macOS with quick bookmark creation from clipboard
- Dark theme with Material 3 dynamic colors

## Tech Stack

| | |
|---|---|
| **Language** | Kotlin Multiplatform |
| **UI** | Compose Multiplatform (Material 3) |
| **Navigation** | Navigation 3 |
| **Networking** | Ktor |
| **Database** | Room 3 |
| **DI** | Koin |
| **Image loading** | Coil |
| **HTML parsing** | KSoup |

Versions are in [`gradle/libs.versions.toml`](gradle/libs.versions.toml); what each library is for is in [`docs/codebase/STACK.md`](docs/codebase/STACK.md).

**Platforms:** Android (minSdk 24) and Desktop (JVM) on Linux, macOS, and Windows.

## Getting Started

### Prerequisites

- A JDK (`mise install` handles this — see below)
- For Android: Android SDK
- For Desktop: X11 or Wayland display

**Toolchains come from [mise](https://mise.jdx.dev).** `mise.toml` pins the JDK, Gradle and Python
versions CI uses, so one command reproduces them:

```bash
mise install          # the JDK, Gradle and Python pinned in mise.toml
mise run setup        # the above, plus the karakeep-upstream submodule
```

`mise tasks` lists the project's tasks (`test:desktop`, `test:android`, `icons`). Without mise,
install the JDK and Gradle versions from `mise.toml` yourself — `./gradlew` still works standalone.

> **Clone with submodules.** The `api-client` module is generated at build
> time from the Karakeep OpenAPI spec, which lives in the `karakeep-upstream`
> git submodule. Clone with `git clone --recurse-submodules <url>`, or if you
> already cloned, run `mise run setup` (or `git submodule update --init`).
> Without it the build fails with a missing-spec error on
> `:api-client:openApiGenerate` — the single most common first-build failure.

### Android

```bash
# Debug build
./gradlew :androidApp:assembleDebug
# APK at: androidApp/build/outputs/apk/debug/androidApp-debug.apk

# Install on connected device
./gradlew :androidApp:installDebug
```

For a release build:
```bash
./gradlew :androidApp:assembleRelease
./gradlew :androidApp:installRelease
```

> Without a keystore, the release build is signed with your debug key. To sign with a real key,
> set these environment variables before building (configured in `androidApp/build.gradle.kts`):
>
> ```bash
> export KEYSTORE_PATH=/path/to/release.p12
> export KEYSTORE_PASSWORD=...
> export KEY_ALIAS=...
> export KEY_PASSWORD=...   # optional; defaults to KEYSTORE_PASSWORD
> ```

### Desktop

```bash
./run_desktop.sh
```

The script auto-detects your display environment (X11, XWayland, Wayland, or headless via Xvfb) and launches the app. It also sets up D-Bus for system tray support.

#### Hot Reload (macOS / Linux / Windows)

For a faster iteration loop, use Compose Hot Reload — UI changes appear in the running app without restarting:

```bash
# Terminal 1 — start the app
./gradlew :composeApp:hotRunDesktop

# Terminal 2 — watch for changes and hot-swap
./gradlew -t :composeApp:reload
```

Save any `.kt` file and the UI updates in-place within a couple of seconds.

**Linux host setup** (for devcontainer GUI forwarding):
```bash
xhost +local:
```

**macOS**: Install [XQuartz](https://www.xquartz.org/), enable "Allow connections from network clients" in Preferences > Security, then log out and back in.

### Flatpak (Linux)

```bash
# Prerequisites
flatpak remote-add --user --if-not-exists flathub https://flathub.org/repo/flathub.flatpakrepo
flatpak install --user flathub org.gnome.Platform//46 org.gnome.Sdk//46

# Build and install
./gradlew packageFlatpak
flatpak install --user composeApp/build/flatpak/Karakept.flatpak
flatpak run com.karakept.app
```

### Distributable Package

```bash
./gradlew packageDistributionForCurrentOS
```

Produces platform-specific packages (DEB on Linux, DMG on macOS, MSI on Windows).

## Testing

### Unit Tests

```bash
./gradlew :composeApp:test
```

### Integration Tests

Requires Docker. Spins up a local Karakeep environment and runs end-to-end flows:

```bash
./gradlew :composeApp:desktopTest
```

HTML reports: `composeApp/build/reports/tests/desktopTest/index.html`

## Development Setup

### Devcontainer (Recommended)

Open the project in VS Code or any devcontainer-compatible editor and select **"Reopen in Container"**. The devcontainer includes a JDK, the Android SDK with NDK, and all required tools.

### Manual

1. Install the JDK pinned in `mise.toml` (or run `mise install`)
2. Install Android SDK
3. Initialize the OpenAPI submodule (required to build the generated `api-client`):
   ```bash
   git submodule update --init
   ```
4. Set environment variables:
   ```bash
   export ANDROID_HOME=/path/to/android-sdk
   export ANDROID_SDK_ROOT=$ANDROID_HOME
   ```

## Project Structure

```
karakept-kmp/
├── composeApp/
│   └── src/
│       ├── commonMain/     # Shared UI, data layer, and business logic
│       ├── androidMain/    # Android platform implementations
│       └── desktopMain/    # Desktop platform implementations
├── assets/                 # App icons (SVG launchers, iOS icons)
├── docs/                   # Documentation and screenshots
├── flatpak/                # Flatpak build manifest
├── .devcontainer/          # Devcontainer configuration
└── gradle/                 # Gradle wrapper and version catalog
```

## Acknowledgments

Karakept is an independent, unofficial client for [Karakeep](https://github.com/karakeep-app/karakeep) — the open-source bookmark-everything app. This project is not affiliated with or endorsed by the Karakeep team. All credit for the backend, sync engine, and API goes to the Karakeep maintainers and contributors.

The code under `api-client/` is generated from Karakeep's [OpenAPI specification](https://github.com/karakeep-app/karakeep) using [OpenAPI Generator](https://openapi-generator.tech/).

Open-source libraries and fonts used by the app are credited in-app on the **About** screen.

## License

This project is licensed under the [MIT License](LICENSE).
