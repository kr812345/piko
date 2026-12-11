# Handoff memo — Piko 0.1.2 release, then 0.2.0

Status: **Piko 0.1.2 is published** (both `piko-0.1.2.apk` and `piko.apk` on the v0.1.2 release). Branch `piko-0.2` has the thinking slice: pulsing “Thinking…” on the loader, elapsed time on the reply only (not stored in history, not including TTS), `versionName` 0.2.0 / `versionCode` 3. Still to do: model picker, Private/Internet, custom tools. Do not release 0.2.0. Do not re-interview.

Repo: `kr812345/piko` at `/home/krishna/Documents/Code/shipIt/piko`. Primary app is native Android in `android/` (`com.krishna.piko`). Ignore `mobile/` (Tauri shell) unless a path below names it. `HEAD` when this was written: `7376cb9` (“Serve the APK same-origin so Android downloads finish.”). Gradle still says `versionName` `0.1.0`, `versionCode` `1` (`android/app/build.gradle.kts`).

## Already shipped

GitHub releases, both **debug** APKs named only `piko.apk` (no signing secrets):

- v0.1.0 — `052e173`
- v0.1.1 — `0e3f878` (latest). `main` is ahead of this tag.

Stable URL today: `https://github.com/kr812345/piko/releases/latest/download/piko.apk`

Site copy of that file: `https://kr812345.github.io/piko/downloads/piko.apk` (Pages workflow downloads the asset named `piko.apk` only).

## Decisions (locked)

1. **First**, cut current `main` (before feature commits) as **Piko 0.1.2**. Set `versionName` `0.1.2`, `versionCode` `2`. Upload **two** identical assets: `piko-0.1.2.apk` and `piko.apk`. Keep the latest URL working. If signing secrets are missing, a labeled debug APK is acceptable. Do not invent a keystore.
2. **Then** implement the features below as **0.2.0** / `versionCode` `3` on a branch and open a PR. **Do not tag or release 0.2.0.**
3. **Private** is the default and the brain stays on-device (llama.cpp). **Internet** uses an OpenRouter key the user types in Settings. Never commit a key. Release builds must be able to use Internet mode; do not gate it on `BrainFlags.USE_REMOTE` (that flag stays the debug Ollama switch and stays off).
4. After the existing device check, show how many local LLMs fit, each with one plain sentence. Models that do not fit stay visible and cannot be downloaded. The user picks the one to download.
5. Settings lists built-in tools and can add a manual tool: name, when to use it, and steps. The model calls it; `run()` returns those steps plus the arguments so the second brain turn finishes the task. No shell, no arbitrary code, no network from a custom tool.

## Work order

### A. Release 0.1.2 (current main only)

- Bump version in `android/app/build.gradle.kts` only for this cut.
- `.github/workflows/release-apk.yml` already builds on tag `v*` or `workflow_dispatch`, stages `piko.apk`, and creates the GitHub release (`softprops/action-gh-release`). Also upload `piko-<version>.apk` (same bytes). Release name: `Piko 0.1.2`.
- `.github/workflows/pages.yml` fetches `-p piko.apk`. Also fetch or copy the versioned asset into `site/downloads/` so a site can link `piko-0.1.2.apk`. Keep `downloads/piko.apk` as the latest alias. `site/index.html` download buttons use `downloads/piko.apk`.
- Tag `v0.1.2` and push, or `gh workflow run release-apk.yml -f tag=v0.1.2`. Confirm both asset URLs. Then branch for 0.2.0 so the release commit is not mixed with features.

### B. Thinking time (0.2.0)

`MainActivity.ask` sets `busy`, appends the user bubble, calls `showTypingLoader()`, then `VoiceLoop.turn` (`MainActivity.kt` around 691–728 and 847–878). The loader is `res/layout/view_typing_loader.xml`: three dots only. No elapsed time.

- Keep the dots. Add a pulsing **Thinking…** label on that loader.
- Time only `VoiceLoop.turn` (not TTS). On the finished Piko bubble, show a quiet elapsed line such as `1.2 s`. Show it on errors too if a turn started.

### C. Model compatibility layer

Catalog LLMs (`ModelCatalog.brains`): Qwen3 4B Q4 (`runtimeRamMb` 2600, ~2.5 GB), Qwen3 1.7B Q4 (1500, ~1.1 GB), Qwen2.5 1.5B Q4 (1200, ~1.1 GB). Fit rules already live in `ModelSelector.candidate`: tools required, `runtimeRamMb` ≤ 80% of free RAM, file size leaves a 300 MB storage cushion, and the 4B model also needs ≥ 3500 MB free RAM. Unsupported ABI (`not` arm64-v8a or x86_64) fits nothing. `select()` still auto-picks one model; Settings and MainActivity use only `selection.llm` (`SettingsActivity.kt` line 62).

- Add a function that returns **every** brain with `fits: Boolean` and a one-line `advice` string. Reuse `candidate` rules. Do not change the existing `select()` results (tests in `ModelSelectorTest` must stay green).
- Advice, plain language: 4B is the best answers and the heaviest download, slower, needs a roomy phone. 1.7B is the middle. 1.5B is the fastest and lightest, with simpler answers. One sentence each, aimed at someone who does not train models.
- UI: show “N models fit this phone”, list each LLM with advice, mark the ones that do not fit as unavailable, download only the chosen id. Persist the choice. If the user has not chosen, keep today’s auto-pick.

### D. Private / Internet

`LlmProvider.reply(messages, tools, think, maxTokens)` is the seam. `MainActivity.provider()` returns `RemoteLlmProvider` only when `BuildConfig.DEBUG && BrainFlags.USE_REMOTE`, else the loaded `LlamaCppBrain`. `RemoteLlmProvider` POSTs OpenAI-style `/chat/completions` with **no** Authorization header. Endpoint today is host Ollama `http://10.0.2.2:11434/v1`.

- Settings toggle: Private (default) | Internet. Store under the existing SharedPreferences name `"piko"` (`ThemePrefs` already uses it). `AppDataCleaner.wipeLocalData` already clears those prefs; keep the key wipe.
- Internet: `https://openrouter.ai/api/v1`, `Authorization: Bearer <user key>`, model id from Settings. Before hardcoding free model ids, check OpenRouter’s current `:free` models and ship a short list plus one default. Empty key stays on Private and says the key is missing.
- Both modes go through `VoiceLoop`, so tools stay the same. Private must not open a brain socket.

### E. Tools in Settings

`ToolRegistry` is a fixed `listOf` (`hands/ToolRegistry.kt`). `schemas()` is the OpenAI tool array. `VoiceLoop.turn` calls at most one tool, then a second `reply`. Built-ins include clock, notes, memory, device, alarm, dial, message.

- Settings: list built-in name + one-line description (read-only).
- Add tool form: slug name, “use this when”, steps. Reject names that collide with built-ins. Persist JSON under `filesDir` (for example `custom-tools.json`). Delete must work. `AppDataCleaner` must delete that file.
- A custom tool’s `schema()` description is the “when”. `run()` returns the steps and the arguments. No execution beyond that.
- Merge custom tools into `ToolRegistry.schemas()` and `run()` so local and OpenRouter both see them. Extend the system prompt’s tool list so the model knows the new names.

## Checks

- `cd android && ./gradlew :app:testDebugUnitTest`
- Release workflow produced `piko-0.1.2.apk` and `piko.apk` on the v0.1.2 release.
- 0.2.0 PR only. Do not merge unless Krishna asks.

## Out of scope

Play Store. A baked-in API key. Custom tools that run code, shell, or HTTP. Changing llama.cpp pins. The Tauri app. Releasing 0.2.0.
