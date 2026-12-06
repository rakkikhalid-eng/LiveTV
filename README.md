# Mubasher TV (مباشر تي في)

Live News, Moroccan TV (`SNRT Maroc` + `2M` + `Medi1 TV`), and `France TNT` IPTV player for **Android Mobile & Android TV**, built with Kotlin, Jetpack Compose, and Media3 ExoPlayer.

## Features
- **Direct & Official Stream Playback (Media3 ExoPlayer):** Plays direct `.m3u8` HLS streams natively alongside on-device stream resolvers for SNRT Maroc, Medi1 TV, 2M, and French TNT channels with backup failover, adaptive audio/video track switching, and instant channel zapping.
- **Professional IPTV OSD & Settings:**
  - **Bottom Info Bar OSD:** Displays channel logo, number, name, current program title, live progress bar with start/end times, and quick action buttons (Play/Pause, Audio, Subtitles, Stream Info, Favorite, Settings).
  - **Left Sidebar Channel List (Zapping OSD):** Organized into `All`, `News`, `SNRT Maroc`, `France TNT`, and `Favorites`, with channel logos, Arabic names, custom per-category channel reordering, and glowing focus highlights.
- **Android TV & Mobile Ready:** Supports `LEANBACK_LAUNCHER`, TV Banner (`tv_banner.xml`), `DPAD_UP`/`DPAD_DOWN` zapping, and `DPAD_LEFT`/`DPAD_RIGHT`/`OK` OSD navigation.

## CI / GitHub Actions
- **`Build Mubasher TV Debug APK` (`.github/workflows/build_apk.yml`):** Automatically runs unit tests (`testDebugUnitTest`) and builds `MubasherTV-debug.apk` on JDK 21 + Android SDK 36.1 on every push or manual workflow run.
- **`Sync Direct HLS Playlists` (`.github/workflows/update_links.yml`):** Periodically verifies `channels_source.json` streams and regenerates `playlist.json` and `playlist.m3u`.
