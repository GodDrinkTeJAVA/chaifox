# Chaifox

Chaifox is a fork of [Firefox for Android (Nightly)](https://github.com/mozilla-firefox/firefox) focused on one-handed ergonomics, cleaner navigation, and everyday quality-of-life improvements. It uses its own package ID (`org.chaifox.*`), so you can install it side-by-side with official Firefox builds.

## What's Different in Chaifox

- **Draggable Page Scrollbar**
  - Overlay vertical scrollbar that fades in while scrolling, auto-hides when idle, and lets you scrub across the entire document height by dragging.
  - Configurable under **Settings → Customize → Gestures** (*Show scrollbar* toggle + **Auto / Left / Right** placement, where **Auto** follows the half of the screen you scroll from).
  - Hides Gecko's built-in non-draggable root vertical overlay scrollbar on Android so only a single page scrollbar appears, while keeping horizontal and inner scrollable container scrollbars intact.
- **Anchored Floating Context Menu**
  - Replaces the centered modal dialog with a compact floating popup anchored beside and vertically centered on the long-press point (clamped to safe screen bounds), keeping top actions like *Open Link in New Tab* within easier reach.
  - Decodes percent-encoded URIs in the menu header so non-ASCII paths (e.g. Korean) display readably.
- **Full-Width Clickable Snackbars**
  - Actionable snackbars (such as switching to a newly opened background tab) are clickable across the entire banner with a `Tap: <Action>` hint line below the message instead of a small right-aligned button.
- **Readable Address Bar URLs**
  - Decodes interior `%20` escapes as spaces in displayed URLs while preserving trailing and consecutive spaces as escaped.
- **OLED Private Browsing Theme**
  - Uses a true-black OLED color palette for Private Browsing.
- **Keyboard & Viewport Transition Fixes**
  - Fixes bottom black-area artifacts during keyboard and surface transitions.
- **Side-by-Side Install**
  - Packaged under `org.chaifox.*` (`org.chaifox.nightly`, `org.chaifox.browser`, `org.chaifox.beta`, `org.chaifox.debug`) with `chaifox*` deep-link schemes so it does not conflict with Mozilla Firefox.

## Installation

1. Download the latest APK (and optional `.sha256` checksum) from [GitHub Releases](https://github.com/GodDrinkTeJAVA/chaifox/releases).
2. Install the APK on your Android device (default release builds target `arm64-v8a`).

Chaifox can be installed alongside Firefox, Firefox Beta, and Firefox Nightly without replacing them.

## Upstream Sync & Automated Releases

- **Upstream Sync ([`sync-firefox-nightly.yml`](workflows/sync-firefox-nightly.yml)):** Automatically checks and merges upstream `mozilla-firefox/firefox` (`main`) every 3 hours.
- **APK Releases ([`build-apk-release.yml`](workflows/build-apk-release.yml)):** Builds signed Android APKs using Firefox artifact builds on pushes to `main` (and via manual workflow dispatch for `nightly`, `debug`, or `release` across `arm64-v8a`, `armeabi-v7a`, and `x86_64`) and publishes them to [Releases](https://github.com/GodDrinkTeJAVA/chaifox/releases) with SHA-256 checksums.

## Building Locally (Artifact Build)

Chaifox tracks Mozilla's `firefox` monorepo and supports fast Android artifact builds (no local C++/Rust compilation required):

1. Bootstrap the Firefox Android build environment (see [Firefox Source Docs](https://source.firefox.dev/docs/)):
   ```bash
   ./mach bootstrap --application-choice="GeckoView/Firefox for Android Artifact Mode"
   ```
2. Create a `mozconfig` at the repository root:
   ```bash
   cat <<'EOF' > mozconfig
   ac_add_options --enable-project=mobile/android
   ac_add_options --enable-artifact-builds
   ac_add_options --enable-android-subproject=fenix
   ac_add_options --target=aarch64-linux-android
   mk_add_options MOZ_OBJDIR=./objdir-android
   EOF
   ```
   *(Replace `aarch64-linux-android` with `arm-linux-androideabi` for `armeabi-v7a` or `x86_64-linux-android` for `x86_64`.)*
3. Build GeckoView artifacts and assemble the APK:
   ```bash
   ./mach build
   ./mach gradle fenix:assembleDebug
   ```
   For a Nightly build, run `./mach gradle fenix:assembleNightly` instead.

## License & Attribution

Chaifox is licensed under the **Mozilla Public License 2.0** — see [LICENSE](../LICENSE).

Chaifox is an independent fork based on [Firefox](https://github.com/mozilla-firefox/firefox) and is not affiliated with or endorsed by the Mozilla Foundation. Firefox is a trademark of the Mozilla Foundation.
