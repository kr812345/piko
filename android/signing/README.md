# Android release signing

Place `keystore.properties` and the `.jks` / `.keystore` file here for local
signed `assembleRelease` builds. These files are gitignored — never commit them.

Example `keystore.properties`:

```properties
storeFile=piko-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

## CI (GitHub Actions)

`release-apk.yml` builds a **signed release** when these repository secrets are set:

| Secret | Purpose |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | `base64 -w0 path/to/piko-release.jks` |
| `SIGNING_STORE_PASSWORD` | Keystore password |
| `SIGNING_KEY_ALIAS` | Key alias |
| `SIGNING_KEY_PASSWORD` | Key password |

Without those secrets, CI ships a clearly labeled **debug** APK named `piko.apk`.
Play Store / public distribution should use a signed release.
