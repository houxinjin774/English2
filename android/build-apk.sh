#!/usr/bin/env bash
set -euo pipefail

android_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
repo_dir="$(dirname -- "$android_dir")"
output="${1:-$android_dir/build/English2-android.apk}"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
android_jar="${ANDROID_PLATFORM_JAR:-$sdk/platforms/android-35/android.jar}"
tools="${ANDROID_BUILD_TOOLS:-$sdk/build-tools/35.0.0}"

if [[ ! -f "$android_jar" ]]; then
    printf 'Android API 35 android.jar was not found. Set ANDROID_HOME or ANDROID_PLATFORM_JAR.\n' >&2
    exit 1
fi
for tool in aapt2 d8 zipalign apksigner; do
    if [[ ! -x "$tools/$tool" ]]; then
        printf 'Android Build Tools 35.0.0 were not found. Set ANDROID_HOME or ANDROID_BUILD_TOOLS.\n' >&2
        exit 1
    fi
done
if [[ -n "${ANDROID_ECJ_JAR:-}" ]]; then
    compiler=(java -jar "$ANDROID_ECJ_JAR" -source 8 -target 8)
else
    compiler=(javac --release 8)
fi

umask 077
stage="$(mktemp -d)"
trap 'rm -rf -- "$stage"' EXIT
mkdir -p "$stage/assets/web" "$stage/classes" "$stage/dex" "$stage/res/drawable-nodpi"
cp -R -- "$android_dir/res/." "$stage/res/"
cp -- "$repo_dir/icon-192.png" "$stage/res/drawable-nodpi/launcher.png"
for asset in kaoyan-english.html manifest.json icon-192.png icon-512.png icon-maskable-512.png; do
    cp -- "$repo_dir/$asset" "$stage/assets/web/"
done

"$tools/aapt2" compile --dir "$stage/res" -o "$stage/resources.zip"
"$tools/aapt2" link -o "$stage/unsigned.apk" -I "$android_jar" \
    --manifest "$android_dir/AndroidManifest.xml" -A "$stage/assets" "$stage/resources.zip"

mapfile -d '' sources < <(find "$android_dir/src" -name '*.java' -print0)
"${compiler[@]}" -encoding UTF-8 -classpath "$android_jar" \
    -nowarn -d "$stage/classes" "${sources[@]}"
mapfile -d '' classes < <(find "$stage/classes" -name '*.class' -print0)
"$tools/d8" --release --min-api 24 --lib "$android_jar" \
    --output "$stage/dex" "${classes[@]}"
zip -jq "$stage/unsigned.apk" "$stage/dex/classes.dex"
"$tools/zipalign" -f 4 "$stage/unsigned.apk" "$stage/aligned.apk"

if [[ -n "${ANDROID_KEYSTORE:-}" ]]; then
    : "${ANDROID_KEY_ALIAS:?Set the alias for ANDROID_KEYSTORE}"
    : "${ANDROID_KEYSTORE_PASSWORD:?Set the password for ANDROID_KEYSTORE}"
    signing=(--ks "$ANDROID_KEYSTORE" --ks-key-alias "$ANDROID_KEY_ALIAS"
        --ks-pass env:ANDROID_KEYSTORE_PASSWORD)
    if [[ -n "${ANDROID_KEY_PASSWORD:-}" ]]; then
        signing+=(--key-pass env:ANDROID_KEY_PASSWORD)
    fi
else
    key="${ANDROID_DEVELOPER_KEYSTORE:-${XDG_DATA_HOME:-$HOME/.local/share}/english2/android-developer.p12}"
    mkdir -p -- "$(dirname -- "$key")"
    if [[ ! -f "$key" ]]; then
        keytool -genkeypair -keystore "$key" -storetype PKCS12 -alias english2developer \
            -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
            -dname 'CN=English2 Developer'
    fi
    signing=(--ks "$key" --ks-key-alias english2developer --ks-pass pass:android)
fi

"$tools/apksigner" sign "${signing[@]}" --out "$stage/signed.apk" "$stage/aligned.apk"
"$tools/apksigner" verify --verbose "$stage/signed.apk"
mkdir -p -- "$(dirname -- "$output")"
mv -f -- "$stage/signed.apk" "$output"
printf 'APK: %s\n' "$output"
