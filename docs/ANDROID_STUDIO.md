# Building NOVA NOTE in Android Studio

## 1. Install once
- **Android Studio Ladybug (2024.2.1) or newer.** Its bundled JDK is fine (the project targets Java 17).
- In **Settings > Languages & Frameworks > Android SDK**:
  - *SDK Platforms*: Android 15 (API 35).
  - *SDK Tools* (tick "Show Package Details"): **NDK (Side by side) 29.0.13113456**, **CMake 3.31.6**, Android SDK Build-Tools.
  Studio will also offer to install anything missing when you sync.
- About 4 GB of free disk, 8 GB of RAM or more recommended (the llama.cpp native build is heavy).

## 2. Open and run
1. **File > Open**, choose the `NOVA-NOTE` folder (the one containing `settings.gradle.kts`).
2. Wait for **Gradle sync** (first time downloads Gradle 8.9 and libraries).
3. Pick the `app` run configuration and your device, then press Run.
   - First build compiles llama.cpp from source: expect **10 to 25 minutes**. Later builds are fast.
   - Use a real arm64 phone with USB debugging for speed. Emulator: see below.

## 3. After the app starts
1. **AI Studio > model chip > Import model**: choose a chat GGUF (for example Qwen3 1.7B Q4_K_M).
2. Import an embedding GGUF (`bge-small-en-v1.5` Q8_0) and tap **Use for search**.
3. Library > import a PDF > open it > **Build search index**.
See `docs/BOOK_STUDY.md` for everything the book tools do.

## Emulator on a PC (optional)
Edit `gradle.properties` and set `novaAbis=arm64-v8a,x86_64`, then sync. Use an x86_64 system image.
This path is untested, and emulators are slow for language models; a real phone is much better.

## Tests
Right-click `app/src/test` > **Run Tests**, or run `Gradle > app > Tasks > verification > testDebugUnitTest`.

## Common problems
| Message | Fix |
|---|---|
| `NDK ... did not have a source.properties` or NDK not found | Install NDK 29.0.13113456 in SDK Tools |
| `CMake '3.31.6' was not found` | Install CMake 3.31.6 in SDK Tools |
| `Unsupported class file major version` | File > Settings > Build > Gradle > Gradle JDK = 17 or the bundled JBR |
| Out of memory while building | Raise `org.gradle.jvmargs -Xmx` in `gradle.properties` |
| Model fails with "unsupported architecture" | The GGUF's model family is newer than the bundled llama.cpp |
| Sync fails on `ksp` / Room | Check internet access; versions are in `gradle/libs.versions.toml` |
