# Zenflix — Native Android Mobile & TV Streaming App

Clean, lightweight native Kotlin Android application for **Phones/Tablets** (`:app-mobile`) and **Android TV** (`:app-tv`), built with Jetpack Compose, Media3 ExoPlayer + Jellyfin FFmpeg extension, Room, DataStore, and Coil.

- **Landing Page & Downloads**: https://shakilahmed0369.github.io/zenflix/
- **Latest Release**: https://github.com/shakilahmed0369/zenflix/releases/latest
- **Agent / Maintainer Release Rules**: See [AGENTS.md](AGENTS.md)

## Highlights
- **Zero Login, 100% Local**: Profiles (up to 5 + Kids age limit & PIN), Saved Library, Watch History, Bookmarks, Downloads, and JSON Backup/Restore stay strictly on-device.
- **In-App Auto-Updater**: Checks GitHub Releases (with [docs/update.json](docs/update.json) fallback), selects the matching device ABI APK (`arm64-v8a`, `armeabi-v7a`, `x86_64`, or `universal`), verifies SHA-256 digests, and installs in-place on both Android phones and Android TV.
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
*(Release signing picks up a local gitignored `keystore.properties` if present.)*

## Releasing a New Version (Auto-Update Pipeline)
> **Rule for AI assistants and maintainers**: Read [AGENTS.md](AGENTS.md) before creating any release.

Run the automated release script from PowerShell (`patch`, `minor`, `major`, or explicit `-Version X.Y.Z`):
```powershell
.\scripts\release.ps1 -Bump patch -Notes "What changed in this release"
```
This automatically bumps [version.properties](version.properties), runs tests, builds and verifies all 8 signed release APKs (`app-mobile` + `app-tv`), updates [docs/update.json](docs/update.json) and [docs/index.html](docs/index.html) with exact sizes and SHA-256 hashes, commits, pushes tag `vX.Y.Z`, and creates the GitHub Release so installed apps pick up the update automatically.
