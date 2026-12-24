<div align="center">

# Podcasts

Offline-capable podcast player with Media3 playback for compact Android keypad phones.

[![CI](https://github.com/crowleysimon/podcasts/actions/workflows/ci.yml/badge.svg)](https://github.com/crowleysimon/podcasts/actions/workflows/ci.yml)
![Android 14+](https://img.shields.io/badge/Android-14%2B-3DDC84?logo=android&logoColor=white)
![Kotlin · Jetpack Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
[![License: Apache 2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

</div>

<p align="center"><img src="docs/screenshots/home-light.png" width="240" alt="Podcasts New releases feed in light theme" />&nbsp;&nbsp;<img src="docs/screenshots/home-dark.png" width="240" alt="Podcasts New releases feed in dark theme" /></p>

Podcasts brings a calm, offline-capable podcast player to compact Android keypad phones (such as the Doov R77 Pro and Qin F25) without crowding a small portrait screen. Jump straight into episodes from *In progress* or *New releases* with `1`–`9`, toggle playback anywhere with Call, and pull up Now Playing with `#`, backed by Media3 background playback, smart downloads, chapters, and Android Auto. Touch still works whenever you want it, while every screen and playback action is 100% usable with the physical keypad alone.

## Highlights

- **Subscribe** — search Apple's iTunes Search API, enter a feed URL, open `feed:` / `itpc:` / `pcast:` / `podcast:` / `podcasts:` or `ACTION_SEND` links, or import and export OPML subscriptions.
- **Listen** — stream or download episodes with an explicit queue (play next, reorder, clear), chapters (Podcasting 2.0 / ID3), sleep timer, per-show intro/outro skip, adjustable speed, skip silence, and volume boost.
- **Downloads** — per-show auto-download, smart download (downloads the episode after 30 s of listening and hands off from streaming once ready), storage cap, Wi-Fi-only setting, and automatic cleanup of played downloads.
- **Background playback & Android Auto** — Media3 foreground `PlaybackService` with lock-screen/notification controls and Android Auto / Automotive OS browse support.
- **Home & Stats** — In progress and New releases lists on Home, raw listening stats (time listened and time saved by speed, trimmed silence, and skipped intros/outros), and settings for theme and hint-bar style (following shared Panel preferences unless overridden locally, with **Follow family** reset).
- **Diagnostics** — Settings → **Export logs** writes a plain-text report with device/app state, per-show refresh errors, failed downloads, queue, and recent playback/refresh/download events. The log stays on-device until you export it.

## Keypad controls

| Key | Action |
|---|---|
| `D-pad` | Move focus; Up/Down wraps lists at both ends; Left/Right adjusts settings |
| `1`–`9` | Jump to and activate the first nine numbered items on a list |
| `Call` | Global play/pause toggle (when the active screen has no Call override) |
| `*` | Open More menu on Home, Show, Queue, and Downloads |
| `#` | Toggle the Now Playing screen across browsing screens |
| `Back` | Navigate up one level (or dismiss IME first when editing text) |

## Privacy & permissions

- **No accounts, no analytics, and no tracking.**
- **Local diagnostic log.** A bounded event log (app start, playback, feed refresh, downloads, search, and errors) is kept in app-private storage and only leaves the device when you explicitly export it from Settings → Export logs.
- **Permissions & outbound network requests.** `app/src/main/AndroidManifest.xml` declares `INTERNET`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, and `FOREGROUND_SERVICE_DATA_SYNC` (`ACCESS_NETWORK_STATE` is merged transitively). Outbound requests go over HTTPS (`android:usesCleartextTraffic="false"`, cross-scheme redirects rejected) to:
  - Apple's iTunes Search API (`https://itunes.apple.com/search`) when you search for podcasts;
  - user-subscribed RSS/Atom feeds, Podcasting 2.0 chapter URLs, episode audio streams and downloads, and show/episode artwork;
  - optional release crash reporting when configured.
- **On-device storage & backup exclusions.** `android:allowBackup="true"` is configured with `backup_rules.xml` and `data_extraction_rules.xml` excluding the Room database (subscriptions, playback positions, queue, listening history) from cloud backup while keeping it in local device transfer, and excluding `downloads/` and diagnostic logs (`diagnostics/`) from both. Show notes are sanitised before display.
- **Optional release crash reporting.** Release builds support optional Sentry crash, ANR, and app-start reporting configured via gitignored `local.properties` (`sentry.dsn`), disabled by default when left empty (and skipped in debug builds; auto-session tracking and bytecode tracing instrumentation are disabled).

## Building from source

Requires JDK 21 and Android SDK (`minSdk` 34, `compileSdk` 37.1, `targetSdk` 37).

Clone [`crowleysimon/family-ui`](https://github.com/crowleysimon/family-ui) next to this repository (`../family-ui`), or pass `-PfamilyUiDir=/path/to/family-ui` / set `FAMILY_UI_DIR`:

```sh
git clone https://github.com/crowleysimon/family-ui.git
git clone https://github.com/crowleysimon/podcasts.git
cd podcasts
```

Create a gitignored `local.properties` with `sdk.dir=/path/to/Android/Sdk` if `ANDROID_HOME` is not set. To enable release APK signing, copy `keystore.properties.example` to `keystore.properties` (gitignored) and point it at your keystore; without `keystore.properties`, `:app:assembleRelease` produces an unsigned release APK.

Run Android Lint and Robolectric unit tests as **separate** Gradle invocations (co-running K2 FIR lint analysis with test sources can intermittently crash):

```sh
./gradlew :app:lintDebug --console=plain
./gradlew :app:testDebugUnitTest --console=plain
./gradlew :app:assembleDebug --console=plain
./gradlew :benchmark:assemble --console=plain
```

Baseline and startup profiles are stored under `app/src/main/generated/baselineProfiles/` and exercised via `:benchmark`.

## Project layout

```text
app/src/main/java/com/crowleysimon/podcasts/
├── PodcastsApplication.kt    Application entry point, WorkManager/Coil setup, release Sentry init
├── MainActivity.kt           Single activity, edge-to-edge setup, key & intent dispatch
├── data/                     Room entities, DAOs, database, and repositories
├── di/                       Hilt modules
├── downloads/                OkHttp downloader, WorkManager download worker, storage cap manager
├── feed/                     RSS/Atom parser, Podcasting 2.0 supplement, chapters, OPML import/export
├── network/                  FeedFetcher, ItunesSearchClient, HTTPS redirect interceptor, network state
├── notifications/            New-episode notifications & runtime permission helper
├── playback/                 Media3 PlaybackService, PlaybackCoordinator, queue sync, sleep timer, stats
├── reader/                   Show-notes HTML sanitiser and parser
├── settings/                 DataStore settings store and shared FamilyPreferences bridge
├── ui/                       PodcastsRoot, Navigator/AppController, theme, and screens
└── work/                     Periodic feed refresh worker and scheduler
benchmark/                    Macrobenchmark and baseline profile generator
tools/                        Helper scripts for benchmark seeding and test audio generation
```

## Part of the keypad suite

Built for compact Android keypad phones (such as the Doov R77 Pro and Qin F25) — touch still works when you want it, but every screen is designed to be 100% usable with the physical keypad alone. All twelve apps share [`family-ui`](https://github.com/crowleysimon/family-ui):

- [Browser](https://github.com/crowleysimon/browser) — WebView browser with host ad-blocking & reader mode
- [Clock](https://github.com/crowleysimon/clock) — Alarms, timers, and stopwatch
- [Contacts](https://github.com/crowleysimon/contacts) — System address book with T9 search
- [Files](https://github.com/crowleysimon/files) — Local file manager and document picker
- [Gallery](https://github.com/crowleysimon/gallery) — Local photo and video gallery
- [Games](https://github.com/crowleysimon/games) — Offline keypad games shelf (Sudoku, 2048)
- [Launcher](https://github.com/crowleysimon/launcher) — 9-slot home screen launcher
- [Notes](https://github.com/crowleysimon/notes) — Voice-first local notes and checklists
- [Panel](https://github.com/crowleysimon/panel) — Notification & quick-settings panel
- [Podcasts](https://github.com/crowleysimon/podcasts) — Offline-capable podcast player
- [RSS](https://github.com/crowleysimon/rss) — Local RSS/Atom feed reader
- [Weather](https://github.com/crowleysimon/weather) — Local-first forecasts and radar

## License

Licensed under the [Apache License 2.0](LICENSE).

- [CONTRIBUTING.md](CONTRIBUTING.md)
- [SECURITY.md](SECURITY.md)
- [THIRD_PARTY.md](THIRD_PARTY.md)
