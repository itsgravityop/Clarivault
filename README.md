# Clarivault (Android)

A lightweight, calm, offline-first Markdown note, daily journal, and task manager for Android — built with Kotlin, Jetpack Compose, Material 3, and local **GGUF** inference via `llama.cpp` (tested with **Qwen 3.5**, **Gemma 3**, and **Ministral**).

Zero network permissions are declared in `AndroidManifest.xml`. Everything stays on your phone.

## Download APK

- **Latest (`v0.5.0`, `arm64-v8a`):** [**Download Clarivault-v0.5.0.apk**](https://github.com/itsgravityop/Clarivault/raw/main/releases/Clarivault-v0.5.0.apk)
  - Android 8.0+ (`minSdk = 26`, `targetSdk = 34`, package ID `app.clarivault`)
  - Includes native `llama.cpp` (`arm64-v8a`). Bring your own `.gguf` model file on-device via **Settings → Pick .gguf model file from phone…**.

## Features

- **Tasks (landing screen)**
  - Centered **Today / Scheduled** switch at the top
  - **Today** shows today's tasks and undated tasks; future-dated tasks live under **Scheduled** grouped by date
  - Add, edit (text, date, `#tag`), toggle done, swipe right or long-press to delete (configurable in Settings)
  - Stored in plain Markdown inside `Tasks/Tasks.md` (`- [ ] Task text 📅 YYYY-MM-DD #tag`)
- **Daily Journal**
  - Single-date view (`Daily/YYYY-MM-DD.md`) with a calm **"Start today's journaling"** empty state
  - Monthly **Calendar** dialog with entry dots and **Jump to Today**
  - Mood chips and a single animated **Write / Read** toggle button
- **Notes, Hashtags & Recycle Bin**
  - Works with a built-in vault folder or any user-selected folder via Android SAF (`OpenDocumentTree`), displaying the selected path in Settings
  - Separate **Title** and **Body** inputs with zero pre-written text when creating a new note
  - Newest-first sorting by `updatedAt` timestamp and clickable checkboxes directly in **Read** mode
  - Inline `+ tag` input inside notes + **# Tags** manager sheet (filter, rename, delete across the vault)
  - **Recycle Bin** (`Trash/` folder) with **Restore**, **Delete forever**, and **Empty Bin**
  - Lightweight SQLite search index (`VaultIndexDb`) with automatic `FTS5` → `FTS4` → `PLAIN` fallback
- **Offline AI Companion (`llama.cpp` + GGUF)**
  - Direct SAF `ParcelFileDescriptor` loading (`llama_model_load_from_file_ptr`) with GGUF magic-header validation — no duplicate multi-GB copy
  - Automatic chat template formatting for **Gemma 3**, **Qwen 3 / 3.5** (empty `<think>` prefill + streaming `<think>` filter), and standard ChatML/Mistral models
  - UTF-8 safe JNI string bridging (handles 4-byte emojis, symbols, and split multi-byte tokens without crashing)
  - Conversational note, journal, task, and template generation via GBNF grammar-constrained JSON output
  - Configurable **Confirm first** or **Auto-save + Undo**, **model keep-alive timer**, **New Chat** button (plus automatic reset on model switch), **Your Nickname**, and editable **AI System Prompts** under Settings → Advanced
- **4-Digit PIN Lock**
  - Salted **SHA-256** hash stored in DataStore Preferences (never plaintext)
  - Toggle on/off, change PIN, and **Lock Now** from Settings
- **Themes & Typography**
  - **Night Ink** (default), **Warm Paper**, **Soft Sage**, and **System** themes
  - Adjustable font size and line spacing sliders
  - Offline crash logger (`filesDir/last_crash.txt`)

## Project Structure

```text
Clarivault/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── releases/
│   └── Clarivault-v0.5.0.apk
└── app/
    ├── build.gradle.kts
    └── src/main/
        ├── AndroidManifest.xml
        ├── cpp/
        │   ├── CMakeLists.txt
        │   └── llama_jni.cpp
        └── java/app/clarivault/
            ├── ClarivaultApp.kt
            ├── MainActivity.kt
            ├── data/   (Models, MarkdownCodec, VaultRepository, VaultIndexDb, SettingsStore)
            ├── ai/     (LlamaEngine, AiToolGrammar, LocalAiController)
            └── ui/     (theme, components, tasks, journal, notes, ai, settings, lock, MainViewModel)
```

## Building from Source

1. Install **Android SDK (API 34)**, **Android NDK 28.2.13676358**, and **CMake 3.22.1**.
2. Clone a recent **`llama.cpp`** checkout (excluded from git by `.gitignore`):
   ```bash
   git clone --depth 1 https://github.com/ggml-org/llama.cpp.git app/src/main/cpp/llama.cpp
   ```
3. Build the debug APK (`arm64-v8a`):
   ```bash
   gradle assembleDebug
   ```
   *(To build the UI without compiling native `llama.cpp`, set `enableLlamaNative=false` in `gradle.properties`.)*
4. On your phone, open **Clarivault → Settings → Pick .gguf model file from phone…** and select a compatible `.gguf` file (e.g., Qwen 3.5 4B, Gemma 3 4B/1B, or Ministral 3B).

## Current Version

- **v0.5.0** (`versionCode = 12`, package ID `app.clarivault`, `minSdk = 26`, `targetSdk = 34`, `arm64-v8a`) — full package rename to `app.clarivault`, new launcher icon, and direct APK download in `releases/`.

## Planned Next Additions

- Folder picker (`Notes` / `Ideas`) inside the Note editor
- Windows desktop companion + encrypted same-Wi-Fi LAN sync
- Images & PDF attachments inside `Attachments/`
- `[[wikilink]]` navigation
