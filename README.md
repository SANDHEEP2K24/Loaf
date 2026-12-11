# Loaf

Our family recipe app. Each recipe has step-by-step cooking with timers, adjustable quantities, grams or cups, and protein estimates.

**Open it:** https://sandheep2k24.github.io/Loaf/ (works once GitHub Pages is switched on: Settings → Pages → Deploy from a branch → `main` → `/docs`)

- **iPhone:** open the link in Safari, tap Share, then **Add to Home Screen**.
- **Android:** [download the Android app](https://github.com/SANDHEEP2K24/Loaf/raw/main/docs/download/Loaf.apk) and open the file to install it. It sends timer alerts even when Loaf is closed. You can also add the web page to your Home screen from Chrome's ⋮ menu.

New recipes appear automatically. Nobody needs to reinstall.

## What's in this repository

| Folder | Contents |
|---|---|
| `docs/` | The app itself, served by GitHub Pages (`index.html`, offline support, icons). |
| `docs/recipes/` | One JSON file per recipe. [How to add a recipe](docs/recipes/README.md). |
| `docs/download/Loaf.apk` | The latest Android app. |
| `tools/build.py` | Checks the recipes and bundles them. Run it after every recipe change. |
| `tools/app.json` | The current Android version. The app offers an update when this number is higher than the installed version. |
| `android/` | The Android wrapper (a WebView with native timer alarms and notifications). Build it with `android/build-apk.sh`. |

## Releasing a new Android version

Only needed when the app's own code changes. New recipes don't need a new version.

1. Raise `versionCode` and `versionName` in `tools/app.json`.
2. Run `android/build-apk.sh`. It needs the signing key in `android/signing/`, which is kept out of Git on purpose.
3. Copy `android/out/Loaf-<version>.apk` to `docs/download/Loaf.apk`, then commit and push.

Keep the signing key safe and private. Android only installs an update when it is signed with the same key, and anyone who has the key could publish updates as Loaf.
