# Zenflix — Native Android Mobile & TV Streaming App

Clean, lightweight native Kotlin Android application for **Phones/Tablets** (`:app-mobile`) and **Android TV** (`:app-tv`), built with Jetpack Compose, Media3 ExoPlayer + Jellyfin FFmpeg extension, Room, DataStore, and Coil.

- **Landing Page & Downloads**: https://shakilahmed0369.github.io/zenflix/
- **Latest Release (`v1.0.0`)**: https://github.com/shakilahmed0369/zenflix/releases/tag/v1.0.0

## Highlights
- **Zero Login, 100% Local**: Profiles (up to 5 + Kids age limit & PIN), Saved Library, Watch History, Bookmarks, Downloads, and JSON Backup/Restore stay strictly on-device.
- **Modern Media3 Player**: Resolution switcher (`Auto` / `1600p` / `1080p` / `720p`), mirror failover, dual subtitles + `.SRT`/`.VTT` import, audio dub selection, `Skip Intro/Credits`, PiP, horizontal slide scrubbing, accumulating `±10s` double-tap seek, and hold-to-`2x` speed.
- **Hardened Stream Handling**: Strict WebView domain allowlist & scam/ad blocking with automatic immediate promotion to native Media3 HLS playback.
- **Android TV Ready**: `androidx.tv.material3` 10-foot UI tested across 24" (720p), 32" (1080p), and 64" (4K) configs with full D-pad & media remote support.

## Building from Source
1. Ensure JDK 17/21 and Android SDK (API 35) are configured (`local.properties` with `sdk.dir=...`).
2. Run unit & TV UI tests:
   ```bash
   ./gradlew testDebugUnitTest
   ```
3. Build Mobile & TV APKs:
   ```bash
   ./gradlew :app-mobile:assembleDebug :app-tv:assembleDebug
   ```
*(Release signing picks up a local gitignored `keystore.properties` if present; otherwise it builds unsigned release artifacts cleanly.)*
