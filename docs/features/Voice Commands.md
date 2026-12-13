---
title: Voice Commands
tags: [feature]
migrated-from: docs/voice-commands.md
---
# Voice Commands

Voice commands send spoken text to the openHAB voice interpreter directly from the watch. The watch recognizes speech on-device via Android `SpeechRecognizer`, posts the text to the server, shows the interpreter's reply and optionally reads it aloud.

![voice command](../attachments/voice_command.png)

## Requirements

- openHAB server with a configured Human Language Interpreter (Built-in, Rule-based, or LLM-based such as OpenAI/Gemini). The project targets openHAB **5.2.1+** for the interpreter endpoint; the app does not check the server version at runtime.
- Watch microphone (`RECORD_AUDIO` permission, requested on first use)
- Watch speaker for read-aloud (audio settings are hidden when `FEATURE_AUDIO_OUTPUT` is missing)
- Google Cloud TTS API key (optional, for Google/WaveNet voices)

## Entry Points

`VoiceCommandActivity` is started from:

1. The **mic button** on the tile's main page (see [Features](../concepts/Features.md))
2. The **system assistant** gesture (long-press Home), once wearOH is registered as the default assistant. See [Voice Assistant Setup](Voice%20Assistant%20Setup.md).
   - `OpenHabVoiceInteractionSession.onShow()` launches the activity and finishes the session immediately
   - The activity also handles `android.intent.action.ASSIST` directly

There is no voice entry in the app's launcher menu.

## How It Works

1. Activity opens with the wearOH logo header and immediately starts listening (after the mic permission check)
2. Listening screen: mic icon inside a ring that pulses with the input level (RMS); partial transcription shown live (max 2 lines)
3. End of speech → "Processing..." → recognized text shown as `"…"` with "Sending..."
4. Text is sent as `text/plain` to `POST /rest/voice/interpreters` with `Accept-Language` set to the watch's language code (e.g. `en`)
5. Response body (trimmed) is shown with a check icon (max 4 lines); an empty body is shown as **Done**
6. If read-aloud is enabled, the response is spoken via the selected TTS engine

Recognition uses `LANGUAGE_MODEL_FREE_FORM`, the device locale (`Locale.getDefault().toLanguageTag()`), partial results on, and 1 result.

### Auto-Dismiss Behavior

- **Read-aloud enabled**: the screen stays open while the response is spoken, then closes immediately when speech ends
- **Read-aloud disabled**: the response is shown for 2 seconds, then the screen closes
- Tapping **OK** closes early
- If read-aloud is on but speech is skipped (too long, no speaker, TTS failure), the screen closes as soon as the TTS attempt returns, without the 2-second display
- If read-aloud is on with Google TTS selected but no API key is stored, the text is shown for 2 seconds with no audio

## Tile Mic Button

- When voice commands are **enabled**, a mic pill button (48×28dp) is drawn at the bottom of the tile's main page
- When **disabled**, the mic button is hidden and the main-page item grid uses alternate positions to fill the space
- Sub-pages always show a back button instead (independent of the voice setting)

## Configuration

Voice settings live on the watch (`VoicePreferenceStore`) and can be edited in two places:

- **Phone**: Home → **Watch Settings** → **Voice**. Each change is written immediately to the `/openhab/watch-settings` DataItem (no Save button).
- **Watch**: app menu → **Settings** → **Voice** (see [Watch App](Watch%20App.md))

### Settings

| Setting | Default | Phone | Watch | Notes |
|---------|---------|-------|-------|-------|
| Voice Commands | On | ✓ | ✓ | Shows/hides the tile mic button |
| Read Aloud | Off | ✓ | ✓ | Speak the interpreter response. Only shown when the watch has a speaker |
| Google TTS | Off | ✓ | ✓ | Use Google Cloud TTS instead of the built-in engine. Enabled only when Read Aloud is on and a TTS API key is available |
| Voice | `en-US-Wavenet-D` (watch store, phone and synced payload) | ✓ (dropdown) | ✓ (list) | Shown only when Google TTS is on |
| Speech rate | 1.0x | ✓ slider 0.5–2.0 | ✓ slider 0.5–2.0, 0.25 steps | Built-in TTS only (hidden when Google TTS is on). Stored value clamped to 0.25–3.0 |
| Pitch | 1.0x | ✓ slider 0.5–2.0 | — | Built-in TTS only. Stored value clamped to 0.25–2.0 |

Google TTS is offered when:

- **Phone**: a TTS API key is saved and the Config Server is configured
- **Watch**: a TTS API key has been received and the server answers a ping

Both voice lists come from `GET https://texttospeech.googleapis.com/v1/voices?languageCode=<device language>`. The watch list is sorted by name and scrolls to the current voice on open.

### Google Cloud TTS Setup

1. Create a Google Cloud project and enable the **Cloud Text-to-Speech API**
2. Create an API key (restricting it to the Text-to-Speech API is recommended)
3. In the phone app, open **Connection** → **Other** → **Google Cloud TTS API Key (optional)** and save. The key is sent to the watch with the connection payload (`PATH_CONNECTION`), not with the settings DataItem.
4. In **Watch Settings → Voice**, enable **Read Aloud**, then **Google TTS**
5. Pick a voice

### Testing Voices

- **Phone** "Test Voice": syncs the current voice settings, then sends `PATH_TTS_TEST` to the watch. The phrase "This is a voice test." plays **on the watch**. Enabled only when Read Aloud is on.
- **Watch** "Test Voice": plays the same phrase locally with the current engine, rate and pitch. Enabled only when Read Aloud is on.

## TTS Engines

| Engine | Class | Max length | Network |
|--------|-------|-----------|---------|
| Built-in (Android `TextToSpeech`) | `TtsManager` | 200 chars | Depends on installed engine |
| Google Cloud TTS | `ServerTtsPlayer` | 300 chars | Required |

- **Built-in TTS** initializes lazily on first use (5s init timeout), applies speech rate and pitch, and waits for the utterance to finish (30s timeout).
- **Google Cloud TTS** posts to `texttospeech.googleapis.com/v1/text:synthesize?key=…` with MP3 encoding. The language code is taken from the voice name (`en-GB-Wavenet-A` → `en-GB`); with no voice name it falls back to `en-US`. The MP3 is written to the app cache (`server_tts.mp3`) and played with `MediaPlayer` (media usage, speech content type).
- Longer responses are not spoken. The text is still displayed.

## Sync Behavior

Voice settings are part of `WatchSettingsPayload`, stored in the DataItem `/openhab/watch-settings`:

1. User changes a voice setting on the phone's Watch Settings screen
2. Phone writes the full payload to the DataItem
3. Watch `onDataChanged` ignores its own writes (DataItem source node = watch); a phone write with changed settings is applied to `VoicePreferenceStore` and the tile is refreshed

Changes made on the watch's own Settings screen are written back to the DataItem, so the phone shows them the next time its Watch Settings screen opens (the open screen doesn't refresh live, see [H24 Phone Watch Settings live refresh](../handoffs/H24%20Phone%20Watch%20Settings%20live%20refresh.md)).

When server backup is enabled on the phone, settings are saved as `wearConfig` item metadata (debounced 2s after a change made on the phone).

## Error Scenarios

| Situation | What happens |
|-----------|--------------|
| HTTP 404 with empty body | "No voice interpreter configured" |
| HTTP 401 with empty body | "Authentication failed" |
| Server error with JSON body | `error.message` from the openHAB response is shown |
| Other HTTP error | "Command failed (HTTP n)" or the first 200 chars of a plain-text body |
| Network failure | Exception message (or "Command failed"); **Retry** starts listening again |
| No speech detected / speech timeout | Screen closes silently |
| Microphone permission denied | "Microphone permission denied" |
| Speech recognition unavailable | "Speech recognition not available" |
| Other recognizer errors | "Audio recording error", "Network error", "Network timeout", "Client error", or "Recognition error (n)" |
| Server returns empty response | "Done" is displayed |
| Watch has no speaker | TTS skipped, text shown |

## openHAB Server Setup

The watch uses `POST /rest/voice/interpreters` (default interpreter). Make sure:

1. At least one Human Language Interpreter is configured (Settings → Voice in the openHAB UI)
2. A default interpreter is set
3. Items you want to control have descriptive labels and/or semantic tags

Interpreter types in openHAB 5.x:

- **Built-in Interpreter**: basic commands like "turn on the light"
- **Rule-based Interpreter**: forwards text to an Item for custom rule processing
- **LLM-based Interpreters** (e.g. OpenAI, Gemini): free-form language with tool calling
