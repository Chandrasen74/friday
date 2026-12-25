# FRIDAY Improvement Plan

Ideas compared against the feature set described in `easy-developer1/jarvis-phone` (that repo is README-only; no source). FRIDAY already covers local LiteRT-LM inference with bundled models, remote OpenAI-compatible API, speech input, TTS replies, sessions/export/import, markdown streaming, live metrics, model manager, diagnostics, and persona/memory.

**Added in v0.11.0:** The chatbox includes a provider/model picker with pre-made provider presets and thinking mode.

## 1. First-launch bundled model copy progress (implemented)

**Problem:** v0.12.2 release APKs ship without bundled models (~57 MB). Local builds can bundle Qwen3-0.6B + Granite 4.0 350m (~1.4 GB total), which are copied to device storage on first launch (~1.1 GB) and can take several minutes, previously looking frozen/unresponsive.

**Fix implemented:**
- `LiteRtLmService.ensureBundledModels` now reports copy progress (file index/name, bytes copied/total, ~4 MB update interval) via callback.
- `ChatViewModel` exposes `bundledCopyProgress` during startup and clears it when copy completes or fails.
- UI shows a dedicated "Preparing F.R.I.D.A.Y" screen with per-file progress while bundled models are being copied (first launch only).

**Follow-ups (implemented/verified):**
- Free-storage pre-check with clear error (done): runs after cleaning stale staging files; safe `BundledModelPreparationException` messages surface in `modelStatus.lastError` (Settings, fallback reply); `BundledStoragePreparationException` drives the short storage status pill; unknown asset sizes still require the safety margin; ordering and message unit tests added.
- Overall progress across pending files (done): `BundledCopyProgress` reports overall bytes; `PreparingScreen` shows overall fraction/readout when the overall total is known, otherwise per-file progress; unit tests added.
- Backgrounded/killed mid-copy resume (verified): stale `.tmp` cleanup, incomplete/size-mismatched target removal; interrupted files restart from the beginning on next launch (not byte-resumed). Cancellation also deletes the active `.tmp` in the copy loop (not covered by unit tests); pure cleanup helpers are covered by unit tests.

## 2. TTS controls (rate, pitch, voice/language) (implemented)

- Settings > Voice & speech has speech rate (0.5x to 2.0x) and pitch (0.5 to 2.0) sliders in 0.1 steps, plus a voice language picker (device default, English India/US/UK, Hindi, Spanish, French, German).
- Preferences persist in `friday_tts_prefs` (`TtsPreferencesStore`), load at startup, and apply in `TtsService` via `applyPreferences`; an unavailable language falls back to the device language, then US English.
- Per-message speaker play/stop behavior is unchanged and uses the same settings.
- Verified on the `friday-test-api34` emulator: slider and language taps update the labels, save to `friday_tts_prefs`, apply to the engine (`TTS: prefs updated`), Preview voice speaks, and values persist across a cold restart (`TTS: ready`).

## 3. Quick intents and deterministic shortcuts (implemented)

- `com.friday.assistant.intents.QuickIntentParser` handles common commands locally with no model or API key: current time/date, open Settings, open YouTube, open a URL (http/https or a bare domain upgraded to https), web search (Google query URL), and simple math (`+ - * / % ^`, parentheses, `N% of M`, safe recursive-descent evaluator with no scripting engine and bounded length/exponents).
- Natural memory commands ("remember that ...", "remember: ...", "remember this: ...") write to the existing manual memory store as approved items without needing the LLM; they are refused in incognito chats, and content is capped at 1000 chars like manual memories.
- Route: quick intents run before any model/local-engine work on normal chat sends only; `/agent`, `/browser`, agent mode, and edit-resends always take their own paths. Everything else falls back to the model. The send/prompt API-key gate in `ChatScreen` is bypassed for quick intents because they need no key.
- Opening Settings/YouTube/a URL/web search shows a clear error reply when nothing can handle the intent (for example YouTube is not installed). Unit tests cover the parser, math evaluator, and reply formatting; launching and ViewModel routing are checked on the emulator.

## 4. Encrypted API key storage (implemented)

- API key is encrypted with an Android Keystore AES-256-GCM key (`KeystoreSecretCodec`); only ciphertext (`api_key_encrypted`) is stored in `friday_api`. Non-secret config (base URL, model, provider, thinking, key origin) stays readable in the same excluded prefs file.
- Migration: a plain-text `api_key` from older versions is encrypted on first load and the plain copy is removed; undecryptable ciphertext is cleared instead of crashing; if the keystore fails, the key falls back to the excluded legacy prefs entry and migration retries next load.
- Unit tests cover encrypted save/load, legacy migration, bad ciphertext, and encryption-failure fallback.

## 5. Wake word and hands-free mode ("Hey FRIDAY") (implemented, first step)

- `wake.WakeWordService` is a foreground service (`specialUse`, subtype `wake_word_listening`) with an ongoing low-importance notification, a Stop action, and the system microphone indicator while listening. It runs a continuous `SpeechRecognizer` restart loop and matches transcripts with `WakePhraseMatcher` ("hey friday", case and punctuation insensitive).
- On a match the service opens `MainActivity` with `WakeWordService.EXTRA_WAKE_WORD`; the activity hands the request to `FridayApp`, which starts the existing speech input. On/off persists in `friday_wake_prefs` and is controlled from the first-launch setup screen and Settings > Voice & speech.
- First startup: `StartupSetupScreen` (shown once before chat, tracked in `friday_setup_prefs`) explains and requests microphone (`RECORD_AUDIO`, new manifest permission) and notification (`POST_NOTIFICATIONS`, Android 13+) permissions, opens battery optimization settings with "Unrestricted battery" guidance, and offers the wake word switch. Every step is optional; Continue always works.
- Known limits (documented for the user): continuous recognition is battery-heavy and depends on the device speech recognizer; TTS playback can be picked up by the microphone, so use headphones or turn off Speak replies for reliable wake detection. A dedicated low-power wake-word engine (e.g. Porcupine/custom TFLite) remains the longer-term follow-up.
- Unit tests cover the phrase matcher and policy helpers; service/recognizer behavior and permission flows are verified on the emulator.

## 6. Dedicated voice mode UI (implemented)

- Focused listening/speaking screen (`VoiceModeScreen`) with an animated pulsing orb and state indicator: idle, listening, thinking, speaking. State rules live in pure `voice.VoiceModePolicy` (listening, then generating/thinking, then speaking, else idle).
- Entry: Settings > Voice & speech "Open voice mode" card. The screen shows a tap-to-speak orb and button (reuses the existing system speech input; spoken words go into the chat composer, nothing is auto-sent), an error-free preview of the latest assistant reply, a Stop speaking button while TTS plays, and Back to chat / system back handling.
- Complements the existing mic button and TTS reply toggles; no new permissions, services, or storage. Unit tests cover state precedence, labels, and hints; the screen itself is verified on the emulator.

## 7. Reminders

- Local reminder storage and scheduled notifications.
- Simple deterministic parsing first ("remind me at 6 pm to..."); optional model-assisted parsing for natural language.
- UI to list/edit/delete reminders.

## 8. CI build workflow (implemented)

- `.github/workflows/ci.yml` runs unit tests, release lint, and a debug assemble; `.github/workflows/build-apk.yml` builds and uploads a debug APK artifact on pushes to `main` and manual dispatch.
- Both workflows run on `instabox-medium`. CI artifacts are unsigned debug builds without bundled models.

## Out of scope for now

- Gmail/Contacts/Calendar integrations (OAuth, sensitive scopes, account setup).
- Cloud sync backend.
- Custom neural wake-word model (evaluate after basic wake-word service).
