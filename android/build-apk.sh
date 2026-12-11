#!/usr/bin/env bash
# Builds and signs the Loaf Android app without Gradle.
# The app shows the web app from ../docs, so build after changing docs/index.html or any recipe.
# Needs these environment variables:
#   ANDROID_JAR  path to android.jar for API 35
#   AAPT2        path to the aapt2 binary
#   DX_JAR       path to dx-30.0.2.jar (from dex2jar's lib folder)
#   SIGNER_JAR   path to uber-apk-signer.jar (zipaligns and signs v1/v2/v3)
#   VERSION_CODE / VERSION_NAME  defaults come from ../tools/app.json
# Signing: android/signing/keystore.properties and the keystore it names (never commit these).
# Output: out/Loaf-<version>.apk
set -euo pipefail
cd "$(dirname "$0")"

APPJSON=../tools/app.json
VERSION_CODE="${VERSION_CODE:-$(python3 -c "import json;print(json.load(open('$APPJSON'))['versionCode'])")}"
VERSION_NAME="${VERSION_NAME:-$(python3 -c "import json;print(json.load(open('$APPJSON'))['versionName'])")}"
SRC=app/src/main
B=build
rm -rf "$B" && mkdir -p "$B"/{compiled,gen,classes,dex} out

# Bundle the web app and the recipes so the app works offline from the first launch.
python3 ../tools/build.py
mkdir -p "$SRC/assets/recipes"
cp ../docs/index.html "$SRC/assets/index.html"
cp ../docs/recipes/bundle.js "$SRC/assets/recipes/bundle.js"
rm -rf "$SRC/assets/recipes/images" && mkdir -p "$SRC/assets/recipes/images"
cp ../docs/recipes/images/* "$SRC/assets/recipes/images/" 2>/dev/null || true

"$AAPT2" compile --dir "$SRC/res" -o "$B/compiled/res.zip"
"$AAPT2" link -o "$B/unsigned.apk" -I "$ANDROID_JAR" \
  --manifest "$SRC/AndroidManifest.xml" -A "$SRC/assets" \
  --min-sdk-version 26 --target-sdk-version 35 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  --java "$B/gen" "$B/compiled/res.zip"

javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" -d "$B/classes" \
  $(find "$SRC/java" "$B/gen" -name '*.java')

java -cp "$DX_JAR" com.android.dx.command.Main --dex --min-sdk-version=26 \
  --output="$B/dex/classes.dex" "$B/classes"

(cd "$B/dex" && zip -q -X ../unsigned.apk classes.dex)

# shellcheck disable=SC1091
source signing/keystore.properties
java -jar "$SIGNER_JAR" -a "$B/unsigned.apk" -o "$B/signed" \
  --ks "$storeFile" --ksAlias "$keyAlias" \
  --ksPass "$storePassword" --ksKeyPass "$keyPassword" --allowResign

cp "$B"/signed/*.apk "out/Loaf-$VERSION_NAME.apk"
echo "Built out/Loaf-$VERSION_NAME.apk"
