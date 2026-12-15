# Contributing

Thanks for your interest in FRIDAY.

## Getting started

1. Clone the repository and create a branch for your change.
2. Make focused, well-described commits.
3. If your change affects behavior or setup, update the README or relevant docs.
4. Open a pull request describing the change, motivation, and how it was tested.

## Prerequisites

- JDK 17 and Android SDK 35 components (platforms;android-35, build-tools;35.0.0), as documented in the README.
- Bundled `.litertlm` model files are not in git. A build compiles without them, but local inference needs them present under `app/src/main/assets/models/`. See [docs/MODELS.md](docs/MODELS.md) for sources, placement, and SHA-256 hashes. Do not commit model files, keystores, or `keystore.properties`.

## Development notes

- FRIDAY is an Android project (Kotlin, Jetpack Compose).
- Do not commit secrets, API keys, keystores, or personal data.
- Keep changes scoped; prefer separate PRs for unrelated fixes.
- License: contributions are accepted under the Apache License, Version 2.0 (see [LICENSE](LICENSE)).

## Tests

Run the unit tests and release lint before opening a PR:

```bash
# Windows
.\gradlew.bat :app:testDebugUnitTest :app:lintVitalRelease

# macOS/Linux
./gradlew :app:testDebugUnitTest :app:lintVitalRelease
```

CI (`.github/workflows/ci.yml`) runs the same test and lint tasks plus `:app:assembleDebug` on pull requests and pushes to `main`.

## Manual verification

Unit tests do not cover the UI. For behavior changes, verify manually and say what you ran in the PR:

- Install the debug APK on an emulator (AOSP API 34 works; `adb install -r app/build/outputs/apk/debug/app-debug.apk`) or a physical device. Note which one you used in the PR; emulator results do not cover OEM behavior (clipboard, TTS, recognizer, backup).
- Exercise the affected flow end to end (for example: chat send/stream/stop, drawer navigation, conversation search, templates dialog, settings rows) in portrait and landscape, with the keyboard open and closed.
- For accessibility-touching changes, follow the checklist in [docs/ACCESSIBILITY.md](docs/ACCESSIBILITY.md) (TalkBack, largest font scale, contrast).
- Screenshots for docs or PRs must use synthetic content only. Never capture real chats, API keys, endpoint credentials, or personal data. For README screenshots, follow the existing process: capture on the emulator with synthetic data, crop the system status and navigation bars, and keep the image width at 270 px in the README.

## Reporting issues

Please use the issue templates and include reproduction steps, device/Android version, and relevant logs (with sensitive data removed). For security vulnerabilities, follow [SECURITY.md](SECURITY.md) instead of opening a public issue. See [PRIVACY.md](PRIVACY.md) for what the app stores and sends.
