# piko

Local voice agent. One device, no external APIs for the brain once the model is on disk.

Press Talk or **Ctrl+Alt+Space**, speak, press again to send. One brain turn, optional tool, then spoken reply.

## Layout

| Path | Role |
|---|---|
| `piko/` | Desktop Python voice agent (mic → ear → brain → hands → mouth) |
| `android/` | Native Android APK (Kotlin) — primary phone app |
| `mobile/` | Tauri v2 + Rust Android shell (HTML/CSS/JS WebView UI) |
| `shared/design-tokens/` | **Design system source of truth** (CSS, JS, JSON + `DESIGN.md`) |
| `site/` | Marketing / download page (uses the same tokens) |
| `scripts/` | Helpers (emulator, hotkey, local APK/site server) |
| `models/` | Local GGUF weights (gitignored) |

## Design system

Editorial minimal (mymind-inspired): off-white canvas `#F5F5F7`, charcoal ink, Cormorant Garamond + DM Sans, soft pastel hero wash, coral `#F45B36` actions, soft white cards.

- Spec & do/don’t: [`shared/design-tokens/DESIGN.md`](shared/design-tokens/DESIGN.md)
- CSS variables: `shared/design-tokens/tokens.css` (mirrored into `mobile/src/` and `site/`)
- JS theme: `shared/design-tokens/tokens.js`
- Android maps the same values in `android/app/src/main/res/values/`

When changing tokens, update `shared/design-tokens/` first, then copy `tokens.css` into `mobile/src/` and `site/`.

## Desktop agent

```bash
python -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
python -m piko text "what time is it"
python -m piko
```

Wake hotkey (Windows helper):

```bash
python -m piko install-hotkey
python -m piko hotkey
```

## Native Android APK

```bash
./scripts/fetch-llama-cpp.sh   # once (pinned ggml-org/llama.cpp)
cd android
./gradlew :app:assembleDebug
```

Output under `android/app/build/outputs/apk/`. For a signed release locally, add
`android/signing/keystore.properties` + keystore (see `android/signing/README.md`),
then `./gradlew :app:assembleRelease`.

## Tauri mobile

```bash
cd mobile
npx tauri android build --apk
```

Emulator helper: `./scripts/run-android-emulator.sh` (see `mobile/README.md`).

## Site

```bash
python scripts/serve-apk.py   # http://0.0.0.0:8080 → site/
```

Marketing pages live in `site/`. Download CTAs use same-origin
`downloads/piko.apk` (Pages copies the latest Release asset on deploy) so
Android Chrome does not hit GitHub’s multi-hop release redirect.

## Publish site + APK

### GitHub Pages (marketing site)

1. Push `main` (workflow: `.github/workflows/pages.yml`).
2. Enable Pages → **GitHub Actions** as the source:

```bash
gh api -X PUT "repos/<owner>/piko/pages" \
  -f build_type=workflow \
  -f source='{"branch":"main","path":"/"}'
```

Or: repo **Settings → Pages → Build and deployment → Source: GitHub Actions**.

Site URL (project pages): `https://<owner>.github.io/piko/`

### Cut an APK release

Tag or dispatch the release workflow (uploads a stable asset named `piko.apk`). The release uploads both `piko.apk` (latest alias) and `piko-<version>.apk` (for example `piko-0.1.2.apk`):

```bash
git tag v0.1.0 && git push origin v0.1.0
# or
gh workflow run release-apk.yml -f tag=v0.1.0
```

Site download (preferred on phones):

`https://<owner>.github.io/piko/downloads/piko.apk`

Release asset (source of truth / desktop):

`https://github.com/<owner>/piko/releases/latest/download/piko.apk`

- With signing secrets set → signed **release** APK.
- Without secrets → **debug** CI artifact (fine for sideload testing; not for Play).

Optional one-shot from a local build:

```bash
gh release create v0.1.0 ./path/to/piko.apk --title "v0.1.0" --generate-notes
```

## Pipeline (desktop)

```text
mic  ->  ear   ->  brain  ->  hands  ->  mouth
audio    text     reply      result    audio
```

`loop.py` orders the steps. Swap implementations in `config.py`.
