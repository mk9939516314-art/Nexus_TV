# NEXUS TV

A digital receiver app for Android TV. It works like a DTH set-top box: channels have operator numbers, you change channels with the number keys or Up/Down, and everything is controlled from the TV remote.

**Stack:** Kotlin, Jetpack Compose, Media3 ExoPlayer, Room, DataStore, OkHttp and Coil.

## Remote controls

| Key | Action |
|---|---|
| 0-9 | Type a channel number (tunes after 1.8 s, or press OK) |
| Up / Down, CH+ / CH- | Next / previous channel |
| OK | Channel list (Left/Right changes genre) |
| Left | Main menu |
| Right | Options: language, favourite, lock, retune |
| GUIDE | TV guide |
| INFO | Channel banner (press again for details) |
| Green / AUDIO | Switch language |
| Red | Favourites (genre filter in the guide) |
| Yellow | Search (add a favourite in the channel list) |
| Blue | Signal information |
| LAST | Previous channel |
| BACK | Close the current panel; on live TV it asks before exiting |

## Features

- **First-run channel scan:** only channels that actually play are listed.
- **Channel numbers:** channels follow the operator line-up in `app/src/main/assets/lineup.csv`.
- **One channel, many languages:** language versions are merged into a single channel with a language switch. Hindi is the default where it exists.
- **Automatic transponder fallback** when a channel stalls.
- **Display styles:** Liquid Glass, Glassmorphism, Aurora, Neumorphism, Claymorphism and Skeuomorphic.
- **Parental lock** (default PIN 0000), sleep timer and guide reminders.
- **Scaling:** the layout uses a 960×540 canvas, so it looks the same on any screen size.

## Build

GitHub Actions builds the app on every push to `main` and publishes `NexusTV.apk` under **Releases**.
