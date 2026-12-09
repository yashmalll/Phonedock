#!/usr/bin/env bash
set -euo pipefail
root=$(cd -- "$(dirname -- "$0")/.." && pwd)
sdk=${ANDROID_HOME:?Set ANDROID_HOME to an Android SDK with platform 35 and build-tools 35.0.0}
bt="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
out=${1:-"$root/dist/PhoneDock.apk"}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/classes" "$work/dex" "$(dirname "$out")"
"$bt/aapt2" compile --dir "$root/android/res" -o "$work/resources.zip"
"$bt/aapt2" link "$work/resources.zip" -I "$platform" --manifest "$root/android/AndroidManifest.xml" -o "$work/base.apk"
javac --release 8 -encoding UTF-8 -classpath "$platform" -d "$work/classes" "$root"/android/src/io/github/yashmalll/phonedock/*.java
jar cf "$work/classes.jar" -C "$work/classes" .
"$bt/d8" --min-api 24 --lib "$platform" --output "$work/dex" "$work/classes.jar"
python3 - "$work/base.apk" "$work/dex/classes.dex" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "a", compression=zipfile.ZIP_DEFLATED) as archive:
    archive.write(sys.argv[2], "classes.dex")
PY
"$bt/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
if [[ -n ${PHONEDOCK_KEYSTORE:-} ]]; then
    : "${PHONEDOCK_STORE_PASSWORD:?Set the keystore password}"
    alias_name=${PHONEDOCK_KEY_ALIAS:-phonedock}
else
    key_dir=${XDG_DATA_HOME:-"$HOME/.local/share"}/phonedock-build
    mkdir -p -m 700 "$key_dir"
    PHONEDOCK_KEYSTORE="$key_dir/development.p12"
    alias_name=phonedock
    if [[ ! -e "$PHONEDOCK_KEYSTORE" ]]; then
        (umask 077; python3 -c 'import secrets; print(secrets.token_hex(32))' > "$key_dir/password")
        keytool -genkeypair -storetype PKCS12 -keystore "$PHONEDOCK_KEYSTORE" -alias "$alias_name" -storepass:file "$key_dir/password" -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=PhoneDock Local Build"
    fi
    PHONEDOCK_STORE_PASSWORD=$(cat "$key_dir/password")
fi
export PHONEDOCK_STORE_PASSWORD
"$bt/apksigner" sign --v4-signing-enabled false --ks "$PHONEDOCK_KEYSTORE" --ks-key-alias "$alias_name" --ks-pass env:PHONEDOCK_STORE_PASSWORD --out "$work/signed.apk" "$work/aligned.apk"
"$bt/apksigner" verify --verbose "$work/signed.apk"
install -m 644 "$work/signed.apk" "$out"
