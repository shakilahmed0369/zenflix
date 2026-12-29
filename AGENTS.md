# Zenflix Project Rules for AI Agents & Maintainers

## 1. Versioning & Release Rule (Mandatory)

Whenever asked to **release a new version**, **bump the version**, **publish an update**, or **build release APKs**, follow this exact pipeline without skipping steps:

1. **Single Version Source**: Never hardcode `versionCode` or `versionName` inside `app-mobile/build.gradle.kts` or `app-tv/build.gradle.kts`. Both read from root [`version.properties`](version.properties).
2. **Always Increment Both**: Every release MUST increment `VERSION_CODE` by at least `+1` and bump `VERSION_NAME` (`MAJOR.MINOR.PATCH`), matching the Git tag `v<VERSION_NAME>` (e.g. `v1.0.1`).
3. **Never Rotate Signing Keys**: Always build with the existing gitignored `keystore.properties` pointing to the persistent release keystore. Changing keys breaks Android's in-place upgrade path in `AppUpdateInstaller`.
4. **Keep Required Asset Filenames Exact**: The in-app updater ([`UpdateAssetSelector`](core/model/src/main/kotlin/com/zenflix/core/model/UpdateModels.kt)) expects these exact 8 release APK filenames on the GitHub Release:
   - `app-mobile-universal-release.apk`, `app-mobile-arm64-v8a-release.apk`, `app-mobile-armeabi-v7a-release.apk`, `app-mobile-x86_64-release.apk`
   - `app-tv-universal-release.apk`, `app-tv-arm64-v8a-release.apk`, `app-tv-armeabi-v7a-release.apk`, `app-tv-x86_64-release.apk`
5. **Run Verification Before Publishing**:
   - Run `:core:network:testDebugUnitTest :core:ui:testDebugUnitTest :core:player:testDebugUnitTest :app-tv:testDebugUnitTest`.
   - Build `:app-mobile:assembleRelease :app-tv:assembleRelease`.
   - Verify APK signatures with `apksigner verify` and compute SHA-256 digests for every APK.
6. **Sync Update Feeds & Landing Page**:
   - Regenerate `docs/update.json` (used as fallback when `api.github.com` is rate-limited) with the new `versionTag`, `versionName`, `releaseNotes`, `size`, HTTPS `url`, and exact lowercase `sha256` digests.
   - Update `docs/index.html` release tags (`vX.Y.Z`), file sizes, and SHA-256 digest previews so the website stays aligned.
7. **Automated Command**: On Windows with `keystore.properties` and `gh` authenticated, run:
   ```powershell
   .\scripts\release.ps1 -Bump patch -Notes "Short summary of changes for users"
   ```
   (Use `-Bump minor`, `-Bump major`, or `-Version X.Y.Z` as requested.)

## 2. In-App Update Contract

- Primary check hits `https://api.github.com/repos/shakilahmed0369/zenflix/releases/latest` (non-draft, non-prerelease).
- Fallback check hits `https://shakilahmed0369.github.io/zenflix/update.json`.
- `AppUpdateClient` verifies SHA-256 digests before opening `FileProvider` package installation, so never upload modified APKs without updating `docs/update.json` and release assets together.
