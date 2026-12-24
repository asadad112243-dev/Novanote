# On-device inference (llama.cpp)

llama.cpp is built from source in the `:llama` module, using Arm's `llama.android` sample (`lib`) as the base.
Source tree: `llama.cpp/` at the repo root (a pruned copy: only src, include, ggml, common, vendor, cmake).

## Changes made to the upstream sample (`llama/src/main/cpp/ai_chat.cpp`)
- `load(path, nCtx)`: context length comes from the Models screen, clamped to the model's trained maximum.
- `processRawPrompt(prompt, maxTokens, temp, topP)`: stateless generation from a full prompt that NOVA already
  formatted in the model's own chat format (read from the GGUF). Special tokens are parsed; no BOS is added natively.
  Returns "does not fit" (code 3) instead of silently truncating, so the UI can ask for a larger context.
- Sampler is rebuilt per request with the requested temperature and top-p.
- minSdk lowered 33 -> 26 and ABI limited to arm64-v8a. Both are untested: check on an Android 8-12 phone.

## Building
Needs NDK 29.0.13113456 and CMake 3.31.6. **CodeAssist cannot build this.** Use Android Studio or the GitHub Actions
workflow (`.github/workflows/build.yml`, which installs both). First native build takes several minutes.

## Updating llama.cpp
Replace `llama.cpp/` with a newer pruned tree. The JNI code calls `llama_process`, `llama_memory_*` and `common_*`
helpers whose names change between releases; fix compile errors in `ai_chat.cpp` if any appear.

## Not done / known limits
- Not compiled or run on a device by the author; only the native file was syntax-checked against the headers.
- Every message re-processes the whole prompt (no KV-cache reuse), so long histories are slower.
- CPU only. GPU/NPU backends are off.
