# Ghz Tuner App for Android

A native Android app (Capacitor) around the same web app that GitHub Pages serves from the repository root.
GitHub Actions (`.github/workflows/android.yml`) builds it on every push to `main` and puts the APK on the
**android-latest** release:

https://github.com/BigFox86/ghz-tuner-app/releases/latest/download/ghz-tuner.apk

## One-time setup (repository owner)

Settings > Secrets and variables > Actions > New repository secret:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | the signing key, base64 on one line |
| `ANDROID_KEYSTORE_PASSWORD` | its password (key alias `ghz`, key password the same) |

Without them the workflow only makes an unsigned-for-release test APK (debug key) and publishes nothing.
Keep a backup of the key: an APK signed with a different key will not install over the old one.

## Notes

- Phone dark mode is locked out: `android:forceDarkAllowed=false` on every theme and the WebView's
  algorithmic darkening / force dark switched off in `MainActivity`.
- `scripts/prepare-www.mjs` copies the site files into `www/` (leaving out the service worker); `npm run sync` then runs `cap sync`.
- `scripts/icons.py` makes the launcher icons and the black splash from `splash/logo/iii.webp`.
- The app's saved data (stations, lineups, tracks) lives inside the Android app, separate from the installed web app.
