# Third-party software

This project depends on the following open-source software. Licences are as declared
in each library's published metadata. Full licence texts are distributed with the
libraries and shipped under `app/src/main/assets/licenses/` (viewable under
**Settings → Open source licences** and verified against `gradle/libs.versions.toml` by
`LicenceNotesTest`).

## Apache License 2.0

- `family-ui` — shared keypad-first Compose components, theme, icons, and contracts
  (<https://github.com/crowleysimon/family-ui>)
- AndroidX: `core-ktx`, `activity-compose`, `lifecycle-runtime-ktx`,
  `lifecycle-runtime-compose`, `lifecycle-viewmodel-compose`, Compose UI / Graphics /
  Material 3 (via `compose-bom`), Room (`room-runtime`, `room-ktx`, `room-compiler`,
  `room-testing`), WorkManager (`work-runtime-ktx`, `work-testing`), DataStore
  (`datastore-preferences`), `androidx.hilt` (`hilt-lifecycle-viewmodel-compose`,
  `hilt-work`, `hilt-compiler`), `profileinstaller`, `benchmark-macro-junit4`, and
  AndroidX Test (`androidx.test:core`, `androidx.test.ext:junit`)
- AndroidX Media3: `media3-exoplayer`, `media3-session`, `media3-datasource-okhttp`,
  and `media3-test-utils-robolectric` (<https://github.com/androidx/media>)
- Dagger / Hilt (<https://github.com/google/dagger>)
- Guava, used transitively by Media3 (<https://github.com/google/guava>)
- Error Prone annotations (`com.google.errorprone:error_prone_annotations`)
- OkHttp (<https://github.com/square/okhttp>) and MockWebServer (`mockwebserver`,
  `mockwebserver3`, test only)
- Coil: `coil-compose` and `coil-network-okhttp` (<https://github.com/coil-kt/coil>)
- rssparser (<https://github.com/prof18/RSS-Parser>)
- Kotlin (`kotlin-stdlib`), `kotlinx-serialization-json`, and `kotlinx-coroutines-test`
  (<https://github.com/Kotlin>)

## MIT License

- Sentry Android SDK (`io.sentry:sentry-android`) — optional release-build crash, ANR,
  and app-start reporting; ships native crash-handler libraries (`libsentry.so`,
  `libsentry-android.so`) (<https://github.com/getsentry/sentry-java>)
- jsoup (<https://jsoup.org/>)
- Robolectric (<https://github.com/robolectric/robolectric>) — test only

## Eclipse Public License 1.0

- JUnit 4 (<https://github.com/junit-team/junit4>) — test only

## Test fixtures

`app/src/test/resources/test-tone.mp3` is generated audio produced with
`tools/spike-p1/generate-audio.sh` and carries no third-party licence.
