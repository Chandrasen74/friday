# Privacy Policy

F.R.I.D.A.Y (version 0.16.3 and later from this repository). Last updated: 2026-12-25.

F.R.I.D.A.Y is a local-first Android assistant. It has no account system, no ads, and no analytics SDKs. The developer does not operate a server for the app and does not receive your chats, prompts, or API keys. This policy describes what the app stores, what it sends, and to whom.

## What stays on your device

The app stores data only in its own private app storage:

- **Chats:** `friday_chats.json` in the app files directory (session titles, messages, timestamps). Conversation search reads this file on device.
- **Memories and persona:** `friday_memory.json` (persistent memories you save or that are extracted in session, plus persona settings).
- **Chat templates:** `friday_chat_templates.json` (built-in templates plus any custom templates you create).
- **App preferences:** `friday_prefs` (inference mode, model path, GPU toggle, speak-replies toggle).
- **Generation metrics:** `friday_generation_metrics` (local timing and generation statistics shown in the status line).
- **Bundled models:** `.litertlm` model files copied from the APK into `files/models/` on first launch.
- **Remote API configuration:** `friday_api` shared preferences (endpoint URL, model name, and an encrypted API key). See the backup section below.

Local inference (LiteRT-LM) runs entirely on device. Prompts used for local generation do not leave the device.

## Android backup behavior

The app allows Android backup (`allowBackup`). Backup rules explicitly exclude `friday_api.xml` from both cloud backup and device transfer, so your API key and remote endpoint configuration are not included in Android Auto Backup or cable/cloud device-to-device transfer.

The exclusion list contains only `friday_api.xml`. Other app files, including `friday_chats.json`, are therefore eligible to be included in Android Auto Backup and device transfer, depending on your device, Android version, and your system backup settings. If you do not want chat history in a backup, clear your chats in the app or turn off backup for F.R.I.D.A.Y in Android Settings before backing up.

Uninstalling the app removes its on-device storage. Data already included in a system backup can return if you restore that backup onto a device.

## Remote API mode

Remote API mode is off unless you configure an endpoint in Settings. When you use it, the app sends the data needed to generate a reply to the endpoint you configured: your prompts, conversation context, and generation settings. The endpoint receives whatever you send in chat. How that provider stores, logs, or uses the data is governed by that provider, not by F.R.I.D.A.Y.

Settings also offers pre-built provider presets that pre-fill the endpoint URL and default model, but content still goes to the configured endpoint.

Remote endpoints are required to use HTTPS. Local inference does not need a network connection.

## API key handling

Your API key is encrypted with an AES-256-GCM key held in the Android Keystore, and only the ciphertext is stored in the `friday_api` shared preferences file in private app storage. That file is excluded from Android cloud backup and device transfer, and the keystore key stays on the device. A key saved in plain text by an older version is encrypted on first load and the plain copy is removed. If the device keystore is unavailable, the app falls back to the legacy prefs entry instead of losing the key. The key is sent only to the endpoint origin you configured. A rooted or unlocked device should still be treated as outside the app security boundary, so rotate keys you believe may have been exposed.

## Speech recognition and text to speech

- **Voice input** launches the Android system speech recognizer (`ACTION_RECOGNIZE_SPEECH`). The recognizer is provided by your device (for example the device manufacturer or Google app). Depending on the device and the selected engine, recognition may happen on device or audio may be sent to a cloud service by that recognizer. F.R.I.D.A.Y receives the recognized text, not the raw audio before recognition.
- **Spoken replies** use the Android text-to-speech engine (`TextToSpeech`) with your device default engine. Some engines are network-backed and may send text to the engine provider. This depends on the engine installed on your device, not on a F.R.I.D.A.Y server.

## Incognito chats

Incognito sessions are not written to `friday_chats.json`, and memory saving and memory extraction are disabled for them. Incognito is a local non-persistence feature only: in Remote API mode, incognito content is still sent to your configured remote provider.

## Export and deletion

In Settings, under Chats & storage, you can:

- Export chats to a JSON file and import chats from a JSON file.
- Clear the current chat or clear all stored chats.
- Delete individual sessions from the navigation drawer.

Deleting a session or clearing chats removes it from on-device storage. Exported files are wherever you save them; handle them as sensitive data.

## Permissions

- **Internet:** used only for Remote API mode.
- **Microphone:** voice input is handled by the system recognizer UI, which manages microphone access for recognition.

The app does not request location, contacts, files, or advertising permissions.

## Changes

Material changes to this policy will be committed with the app source and called out in release notes. Questions can be raised through the GitHub repository issues (do not post API keys or private chat content in public issues; see [SECURITY.md](SECURITY.md) for vulnerability reporting).
