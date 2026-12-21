# Releasing

How a F.R.I.D.A.Y release is cut. No step here publishes anything by itself; publishing happens only when the `gh release` commands at the end are run deliberately.

## 1. Version bump

- In `app/build.gradle.kts` (`defaultConfig`): increment `versionCode` by 1 and set `versionName` to the new version (for example `0.12.2`).
- In `README.md`: update the current source version line, the latest published release line, the download APK link and badge, the stated APK size if it changed materially, and the screenshot filenames and section text if screenshots are recaptured for the new version. Screenshot files embed the version in their names (`screenshots/*-v<version>.png`).
- Confirm the bundled model files in `app/src/main/assets/models/` are the intended ones (see [MODELS.md](MODELS.md)); update the hash table there if they changed.

## 2. Test and build

Run unit tests, release lint, and both builds:

```bash
# Windows
.\gradlew.bat :app:testDebugUnitTest :app:lintVitalRelease :app:assembleDebug :app:assembleRelease

# macOS/Linux
./gradlew :app:testDebugUnitTest :app:lintVitalRelease :app:assembleDebug :app:assembleRelease
```

Release builds bundle whatever `.litertlm` files are present in `app/src/main/assets/models/`. The three bundled models should be present for a public release APK (gitignored, so they are never in the repo; see [MODELS.md](MODELS.md)).

Smoke test the release APK on an emulator or device (install/launch, first-launch model copy, one local reply, one drawer and settings pass) before publishing.

## 3. Signing (local, gitignored)

Release signing reads a git-ignored `keystore.properties` at the repo root, with keys `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`. The keystore file itself is also gitignored (`*.jks`, `*.keystore`). Create these locally, keep backups outside the repository, and never commit them or paste their contents into issues, PRs, or release notes. If `keystore.properties` is absent, the release signing config is empty and `assembleRelease` cannot produce a signed APK.

## 4. Checksum and publish

Name the release APK `friday-v<version>-release.apk` (matching the README download link pattern) and compute its SHA-256:

The `v0.12.2` published release asset is `app-release.apk` (~57 MB) and does **not** bundle `.litertlm` models, because CI/builds run on git sources only and the model files are gitignored. To ship a full APK with bundled Qwen3/Granite models, build locally with the `.litertlm` files present in `app/src/main/assets/models/` (see docs/MODELS.md), then name the signed artifact `friday-v0.12.2-release.apk`.

```bash
# Windows (PowerShell)
Get-FileHash app/build/outputs/apk/release/app-release.apk -Algorithm SHA256

# macOS/Linux
shasum -a 256 app/build/outputs/apk/release/app-release.apk
```

Publish with the GitHub CLI, including the checksum in the release notes:

```bash
gh release create v0.12.2 app/build/outputs/apk/release/app-release.apk#friday-v0.12.2-release.apk \
  --title "F.R.I.D.A.Y v0.12.2" \
  --notes-file RELEASE_NOTES.md
```

Verify the release page shows the asset, the tag, and the checksum, then update the README download links if they do not already point at the new version.

## CI

`.github/workflows/ci.yml` runs unit tests, release lint, and a debug assemble on pull requests, pushes to `main`, and manual dispatch. `.github/workflows/build-apk.yml` builds and uploads a debug APK artifact on pushes to `main` and manual dispatch.

Both workflows run on `instabox-medium` runners and use `android-actions/setup-android` with `packages: 'platform-tools'`. Keep that `packages: 'platform-tools'` override: on the instabox image the setup-android default component set is not wanted, and the workflows install the needed SDK 35 components (`platforms;android-35`, `build-tools;35.0.0`) explicitly with `sdkmanager` afterwards.

CI runners check out git sources only, so gitignored model files and signing config are absent there. CI artifacts are unsigned debug builds without bundled models, for compile verification only; public release APKs are built locally as described above.
