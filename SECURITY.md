# Security policy

## Supported versions

Fixes are applied to the `main` branch. There are no maintained release branches.

## Reporting a vulnerability

Please report security issues privately through GitHub's
[security advisories](../../security/advisories/new) for this repository rather than
opening a public issue. Include the app version, device and Android version, and steps
to reproduce.

## Scope

Podcasts has no accounts, no analytics, and no tracking
(`android:usesCleartextTraffic="false"` in `app/src/main/AndroidManifest.xml`).
`app/src/main/AndroidManifest.xml` declares `INTERNET`, `POST_NOTIFICATIONS`,
`RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `FOREGROUND_SERVICE`,
`FOREGROUND_SERVICE_MEDIA_PLAYBACK`, and `FOREGROUND_SERVICE_DATA_SYNC` (Media3 and
WorkManager also merge `ACCESS_NETWORK_STATE`).

Areas worth scrutinising include:

- **HTTPS enforcement & redirect handling (`FeedUrl`, `SecureRedirectInterceptor`,
  `HttpFeedFetcher`, `HttpChaptersClient`, `OkHttpDownloader`)**: cleartext traffic is
  disabled in the manifest, non-HTTPS audio refuses to play or download,
  cross-scheme redirects from HTTPS to HTTP are rejected, and feed fetches are bounded
  to 25 MiB (`MAX_BODY_BYTES`).
- **Show-notes HTML sanitisation (`reader/`)**: untrusted feed HTML is sanitised
  before rendering.
- **Downloads & storage (`OkHttpDownloader`, `StorageManager`)**: episode downloads
  write via atomic `.part` renames inside app-private storage.
- **Backup exclusions (`backup_rules.xml`, `data_extraction_rules.xml`)**:
  `android:allowBackup="true"` is configured while excluding the Room database
  (`podcasts.db` subscriptions, queue, playback positions, listening history) from
  cloud backup (retained for local device transfer) and excluding `downloads/` from both
  cloud backup and device transfer.
- **Intents & media service (`IncomingIntentParser`, `PlaybackService`)**: handles
  external `feed:` / `itpc:` / `pcast:` / `podcast:` / `podcasts:` `VIEW` intents,
  `ACTION_SEND` `text/plain`, and `.opml` imports (`VIEW`), plus exported Media3
  `MediaLibraryService` / `MediaSessionService` endpoints for Android Auto / system
  media controls.
- **Optional release crash reporting (`sentry-android-gradle`)**: release builds only
  (skipped when `FLAG_DEBUGGABLE` is set), crash/ANR/app-start timing only
  (`isEnableAutoSessionTracking = false`, bytecode tracing instrumentation and auto
  installations disabled). `sentry.dsn` and mapping upload credentials (`sentry.org`,
  `sentry.authToken`) are read from gitignored `local.properties` or Gradle properties
  and never committed; an empty `sentry.dsn` leaves Sentry disabled.
