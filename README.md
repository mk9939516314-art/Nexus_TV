# NEXUS TV

Premium native Android IPTV player for Indian channels. It merges several public playlists, removes duplicates, checks which streams actually work and plays them in a full ExoPlayer (Media3) player.

**Stack:** Kotlin · Jetpack Compose (Material 3) · Clean Architecture + MVVM · Media3 ExoPlayer · Room · DataStore · OkHttp · Coil · Navigation Compose · WorkManager · Gradle Kotlin DSL
**Package:** `com.nexustv.player` · **minSdk:** 26 · **target/compileSdk:** 35

---

## Build the APK from your phone (GitHub Actions)

No PC or Android Studio needed.

1. Create a new **GitHub repository** (it can be private).
2. Upload **`NexusTV-source.zip`**. Use *Add file → Upload files* and commit.
   - Or extract it and upload the files themselves; both work.
3. Make sure **`.github/workflows/build-apk.yml`** exists in the repo.
   - GitHub's web uploader sometimes skips hidden folders. If it's missing, use *Add file → Create new file*, name it `.github/workflows/build-apk.yml` and paste in the contents of that file from the zip.
4. Open the **Actions** tab and run **Build NEXUS TV APK** (it also runs automatically on every push).
5. Download the APK:
   - When the run is green, open it and download the **NexusTV-APK** artifact.
   - Inside you get `app-debug.apk` and `app-release.apk`. Install either one.

The workflow does five things:
- unzips the source if only the zip was uploaded;
- sets up JDK 17;
- runs the unit tests;
- builds the debug and release APKs (the release APK is signed with the debug key so it installs directly);
- checks each APK with `aapt2`.

Test reports are uploaded as a separate artifact. If a build fails, open the failed step: the Kotlin error names the file and line.

### Local build (Android Studio / CLI)

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
```

Requires JDK 17 and the Android SDK (API 35).

---

## Playlist Manager

| Source | Playlist | How it's used |
|---|---|---|
| iptv-org (India) | `iptv-org.github.io/iptv/countries/in.m3u` | India-only list; everything kept |
| Free-TV/IPTV | `raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8` | Worldwide; India entries kept, YouTube links skipped |
| IPTV Nexus | `dearbulut.github.io/iptv/playlists/online.m3u` | Worldwide, health-checked list; India filter applied |
| Nexonic IPTV | `nexonic-technologies.github.io/nexonic-iptv/playlists/verified.m3u` | India filter applied |
| iptv-org (all) | `iptv-org.github.io/iptv/index.m3u` | Disabled by default |

**What the manager does**

- **Indian channels only (default):**
  - An entry is kept if its `tvg-country` contains IN, its tvg-id ends in `.in`, or its group is India/Indian/Bharat.
  - The filter covers every language, not just Hindi.
  - It can be switched off for worldwide channels.
- **Duplicate removal:**
  - Entries are linked when they share a tvg-id (feed suffix like `@SD` ignored), a normalised name (quality tags like 720p/HD stripped) or the same URL.
  - "NDTVIndia.in@SD", "NDTV India (720p)" and "NDTV India HD" from three sources become **one channel**, and every distinct stream is kept as a backup.
- **Stream availability check:**
  - HLS master playlists are followed to a real media playlist.
  - A stream counts as working only if it returns actual segments or media bytes; HTML error pages and 403s fail.
  - Real playback results update the status too.
- **Caching:**
  - Channels, streams and check results are stored in Room, so the app works instantly offline.
  - Refreshes use ETag/Last-Modified, so unchanged playlists are not downloaded again.
  - Auto-refresh runs in the background through WorkManager.
- **Source and last-check info:**
  - Each source shows when it was last fetched, how many entries were kept and how many were malformed, plus any error.
  - Each stream shows its source, check status, when it was checked and whether that result came from a check or from real playback.
- **Custom sources:** add, edit, enable/disable or delete them; built-in sources can be restored.

---

## Features

- **Home:** hero card, Continue Watching, Recently Watched, My List, *Ready to Watch* (check passed), *Widely Available* (carried by 2+ sources; there are no fake "popular" numbers), categories, countries, all channels.
- **Live:** instant search (name, category, country), sort, grid/list view, category/country/My List/"check passed" filters, long-press actions (favourite, hide, check stream).
- **Player:**
  - Gestures: double-tap seek, swipe for brightness/volume in fullscreen.
  - Quality/audio/subtitle tracks, 5 aspect modes and DVR seek with a "Go live" button.
  - Next/previous channel within the current list, plus manual stream switching.
  - Automatic recovery: retry, then force HLS, then backup streams, then a clear error. It waits for the network instead of failing when you're offline.
  - Handles lifecycle and rotation.
- **TV Guide:**
  - Uses real XMLTV data only; the default is the epgshare01 India guide and the URL can be changed.
  - Programmes are matched by tvg-id and name, with a now-line and programme details.
  - If no data matches, the app says so. It never invents schedules.
- **My List:** favourites in a custom order (move up/down) and watch history with total watch time.
- **Settings:**
  - Themes: Nexus Dark, AMOLED, Midnight.
  - Startup screen, including resuming the last channel.
  - Playback defaults.
  - Auto-refresh interval, India-only filter and guide URL.
  - Cache, history and full reset.
  - Hidden channels.
  - About, licences and privacy.

---

## Tests

`app/src/test`:
- `M3uParserTest`: metadata, quoted/unquoted attributes, missing logo, malformed entries, empty playlists, BOM, EXTVLCOPT, EXTGRP.
- `RegionAndMergeTest`: India filter, YouTube skipping, name cleaning, duplicate merging, stable keys.
- `ChannelFilterTest`: search, filters, hidden channels, sorting.
- `PlaybackRecoveryPolicyTest`: bounded recovery, offline waiting, no infinite loops.
- `NetworkTest` (MockWebServer): playlist fetch and filter, 304 Not Modified, HTTP errors, HLS master → variant check, HTML page detection.
- `XmltvTimeTest`: XMLTV time zones.

---

## Honest limitations

- The APK was **not built in the environment where this code was written**: there was no Android SDK and Google's Maven was blocked. The GitHub Actions workflow builds it.
  - The 26 parser, merge, filter and recovery tests were compiled and passed there.
  - The UI layer was first compiled in CI, so if a step fails, the log points to the exact line.
- **Coverage:**
  - Channels come only from these public playlists.
  - Paid DTH channels (Star, Sony, Zee premium and others) appear only if a public source carries a working stream for them.
  - Free-to-air channels (DD, many news and regional channels) are well covered.
- **Stream reliability:** public streams change often, which is why the health check and backups exist.
- **Guide data** depends on the XMLTV source covering your channels.
