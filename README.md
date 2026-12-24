# NOVA NOTE

Offline Android study app: notebooks with a Markdown editor, a PDF library, on-device AI chat (llama.cpp),
flashcards with spaced repetition, and a book tutor with embedding-based search. Kotlin, Jetpack Compose, Room.
No INTERNET permission.

## Build with Android Studio
Follow [docs/ANDROID_STUDIO.md](docs/ANDROID_STUDIO.md) (needs NDK 29.0.13113456 and CMake 3.31.6 from the SDK Manager).
Short version: File > Open this folder, wait for Gradle sync, press Run on an arm64 phone.

## No Android Studio? Build the APK in the cloud
1. Create a new GitHub repository and upload everything in this folder (keep the `.github` folder).
2. Open the Actions tab > Build APK > Run workflow.
3. When it finishes, download `nova-note-debug-apk` from the run page and install `app-debug.apk` on your phone.
The workflow also runs the unit tests. If the build fails, open the failed step and send me the error text.

## What works
- Onboarding, Home, bottom navigation (Home, Notebook, Library, AI Studio, Study)
- Create/delete notebooks and pages, local search across titles and content
- Markdown editor with toolbar, rich Preview from a block model, debounced autosave
- Phase 2 layer: LocalModelRuntime contract, GGUF import into private storage, memory check, load/unload, Model Manager screen, streaming chat
- Library: import PDFs, page-by-page text extraction with progress, read/select text in-app (PdfBox-Android)
- Ask a document: AI Studio can be scoped to a PDF; hybrid keyword + embedding search cites page numbers
- Study: flashcards (SM-2 spaced repetition), review sessions, multiple-choice quizzes; cards from note structure (offline) or from the AI model once it's real
- Unit tests for Markdown parsing, chunking and retrieval (`./gradlew test` or run in Android Studio)
- Inference runs through `LlamaCppRuntime` -> `:llama` module (llama.cpp built from source; needs NDK + CMake, see docs/LLAMA_CPP_INTEGRATION.md). `DevRuntime` remains for UI work without a model. GGUF files are read by `GgufReader` (arch, context length, quantization, chat template); prompts use the model's own format.
- PDF text goes through `PdfTextCleaner` (ligatures, Urdu/Arabic presentation forms, soft hyphens, symbol bullets; unmappable glyphs are dropped and unreadable pages are skipped)

## Not built yet
OCR for scanned PDFs, rich-text editing, folders and tags, trash, Hilt and module split, FTS5 search.

## Book study (v5)
Embedding-based search, multi-request summaries, topic flashcards, personalization and a tutor. See [docs/BOOK_STUDY.md](docs/BOOK_STUDY.md).
