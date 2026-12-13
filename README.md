# Loaf

Our family recipe app. Each recipe has a step-by-step view you can read first, then Start cooking for ticked-off steps and timers, plus adjustable quantities, grams or cups, and protein estimates.

Everyone can set up a profile with a photo, their diet (vegetarian, eggetarian, non-vegetarian, vegan or Jain), allergies (15 common ones, plus anything else they type in), spice level, how many people they usually cook for and a daily protein goal. Recipes then swap ingredients, warn about allergens and set quantities to match. Sign in with email and a password, or with a one-tap email link, to keep your profile and saved recipes on every device. You can also use Loaf without an account.

Choose System, Light or Dark in the Profile tab, plus one of six colour palettes (Crust, Sage, Ocean, Berry, Violet or Graphite). The choice stays on each device. When a new version is out, the Android app offers **Update now** and installs it from inside the app. The web app offers a **Reload** button.

**Open it:** https://sandheep2k24.github.io/Loaf/ (works once GitHub Pages is switched on: Settings → Pages → Deploy from a branch → `main` → `/docs`)

- **iPhone:** open the link in Safari, tap Share, then **Add to Home Screen**.
- **Android:** [download the Android app](https://github.com/SANDHEEP2K24/Loaf/raw/main/docs/download/Loaf.apk) and open the file to install it. It sends timer alerts even when Loaf is closed. You can also add the web page to your Home screen from Chrome's ⋮ menu.

New recipes appear automatically. Nobody needs to reinstall.

## What's in this repository

| Folder | Contents |
|---|---|
| `docs/` | The app itself, served by GitHub Pages (`index.html`, offline support, icons). |
| `docs/recipes/` | One JSON file per recipe. [How to add a recipe](docs/recipes/README.md). |
| `docs/recipes/images/` | Pictures for the recipes. The five first recipes have their own; the chicken and soya chunk recipes share original illustrations by dish type (curry, skewers, wings, soup and so on). Replace any of them with a real photo by saving `<recipe-id>.jpg` here. |
| `docs/download/Loaf.apk` | The latest Android app. |
| `tools/build.py` | Checks the recipes and bundles them. Run it after every recipe change. |
| `tools/firebase.json` | The Firebase web settings (`apiKey`, `projectId`) used for accounts. Leave them empty to run Loaf without accounts. |
| `firestore.rules` | Security rules for Firestore: each person can only read and change their own profile, including a small profile photo. Paste it into the Rules tab again whenever it changes. |
| `tools/themes.py` | Generates the colour palettes in `docs/index.html` and checks they are readable. Run it after changing a palette. |
| `tools/app.json` | The current Android version. The app offers an update when this number is higher than the installed version. |
| `android/` | The Android wrapper (a WebView with native timer alarms and notifications). Build it with `android/build-apk.sh`. |

## Releasing a new Android version

Only needed when the app's own code changes. New recipes don't need a new version.

1. Raise `versionCode` and `versionName` in `tools/app.json`.
2. Run `android/build-apk.sh`. It needs the signing key in `android/signing/`, which is kept out of Git on purpose.
3. Copy `android/out/Loaf-<version>.apk` to `docs/download/Loaf.apk`, then commit and push.

Phones running Loaf 2.2 or newer show the update on the home screen and in Profile, download it and open the Android installer. The first time, Android asks the person to allow Loaf to install updates. The APK is only fetched from this repository's addresses. Older versions open the download in the browser instead.

Keep the signing key safe and private. Android only installs an update when it is signed with the same key, and anyone who has the key could publish updates as Loaf.

## Accounts (Firebase)

Accounts use Firebase Authentication and Firestore on the free Spark plan. Firebase stores passwords as salted hashes; Loaf never sees or stores them.

1. In the [Firebase console](https://console.firebase.google.com/), create a project.
2. **Authentication → Sign-in method:** turn on **Email/Password**, including **Email link (passwordless sign-in)**.
3. **Authentication → Settings → Authorised domains:** add `sandheep2k24.github.io`.
4. **Firestore Database:** create it in production mode (region `asia-south1`), then paste `firestore.rules` into the **Rules** tab and publish.
5. **Project settings → Your apps:** add a web app and copy `apiKey` and `projectId` into `tools/firebase.json`.
6. Run `python3 tools/build.py`, then commit and push.

The `apiKey` is a public identifier, so it is safe in this repository. Don't restrict it to the website in Google Cloud, because the Android app sends no website address with its requests.
