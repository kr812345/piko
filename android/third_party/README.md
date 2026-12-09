# Third-party native deps

## llama.cpp

Pinned revision: see `llama.cpp.rev` (ggml-org/llama.cpp).

Fetch / refresh into `llama.cpp/` (gitignored — not committed as an embedded repo):

```bash
./scripts/fetch-llama-cpp.sh
```

The release APK workflow runs the same fetch before `assembleRelease` / `assembleDebug`.
