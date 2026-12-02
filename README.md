# NEXUS TV

A native Android IPTV player: Kotlin, Jetpack Compose (Material 3), AndroidX Media3 ExoPlayer, Room, DataStore, OkHttp, Coil.
Package `com.nexustv.player` · minSdk 26 · targetSdk 34.

On first launch it downloads the preconfigured playlist `https://iptv-org.github.io/iptv/index.m3u`
(editable in Settings, with a "Restore default" button). It plays publicly available streams only and never
bypasses authentication, DRM or geo-restrictions.

## Build the APK

### Option A – GitHub Actions (no local tools)
1. Create a repository and push this folder (`git init && git add . && git commit -m init && git push`).
   Hidden folders such as `.github` must be included.
2. Open **Actions → Build NEXUS TV APK** (it also runs on every push).
3. Download **nexus-tv-debug-apk** from the run's *Artifacts*. Unzip it to get `app-debug.apk`.

### Option B – Android Studio
Open the folder in Android Studio (Koala or newer), let Gradle sync, then **Build → Build APK(s)**.

### Option C – command line
JDK 17 and the Android SDK (platform 34) installed:

    ./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
    ./gradlew testDebugUnitTest    # unit tests

### Release build
Create `keystore.properties` in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`),
then run `./gradlew assembleRelease`. Without it the release APK is unsigned.

## Status

* The pure-Kotlin logic (M3U parser, country/category detection, filtering, retry policy, XMLTV time parsing)
  was compiled and its 34 unit tests executed during development.
* The Android layers (Compose UI, Room, Media3 playback, DataStore, WorkManager) were written without access
  to the Android SDK or Maven, so **they have not been compiled or run**. Expect to fix a few compile errors on
  the first build; paste the log back and they are usually one-line fixes.

## Architecture

    domain/        models, filtering, country resolver, playback retry policy (pure Kotlin)
    data/parser    M3U + XMLTV parsing        data/db        Room entities/DAOs
    data/network   OkHttp helpers, connectivity   data/settings  DataStore
    data/repository  playlist, channel, EPG repositories
    data/player    PlaybackController (single ExoPlayer, bounded retries, watchdog, error classification)
    di/            AppContainer (manual dependency injection)
    ui/            theme, components, navigation, screens (+ ViewModels)
    work/          periodic playlist refresh (WorkManager)

## Behaviour notes / known limits

* **EPG:** only genuine XMLTV data is shown. The guide uses the XMLTV URL you set in Settings, or the `url-tvg`
  address if the playlist advertises one. Otherwise the Guide shows an explanatory empty state – no fake schedules.
* **Categories/countries** come only from playlist metadata (`group-title`, `tvg-country`, the country suffix of
  `tvg-id`). Channels without metadata are never placed in a category.
* **"Broken" flags** are set only when a stream actually fails to play in this app (after bounded retries).
  Nothing is labelled as working without having played.
* **Popularity** is not available, so the dashboard shows "Discover" (a daily rotation) instead of fake counts.
* **Language:** the UI is English only; the Language row says so rather than offering a non-working switch.
* **Orientation:** browsing is portrait; the player supports portrait, landscape and a fullscreen toggle.
* Playback depends on each stream and your device; 4K is not promised.
