#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Android SDK missing}"
: "${SEDAD_KEYSTORE_B64:?Missing secret SEDAD_KEYSTORE_B64}"
: "${SEDAD_KEYSTORE_PASSWORD:?Missing secret SEDAD_KEYSTORE_PASSWORD}"
: "${SEDAD_CERT_SHA256:?Missing variable SEDAD_CERT_SHA256}"
[[ "$SEDAD_CERT_SHA256" =~ ^[0-9a-fA-F]{64}$ ]]
bt="$ANDROID_HOME/build-tools/35.0.0"
unsigned=app/build/outputs/apk/release/app-release-unsigned.apk
test -s "$unsigned"
umask 077
scratch=$(mktemp -d)
trap 'rm -rf -- "$scratch"' EXIT
printf '%s' "$SEDAD_KEYSTORE_B64" | base64 -d > "$scratch/key.p12"
unset SEDAD_KEYSTORE_B64
mkdir -p dist
apk=dist/SedadExporter-0.3.2.apk
"$bt/zipalign" -f -P 16 4 "$unsigned" "$scratch/aligned.apk"
"$bt/apksigner" sign --ks "$scratch/key.p12" --ks-type PKCS12 --ks-key-alias sedad-release --ks-pass env:SEDAD_KEYSTORE_PASSWORD --key-pass env:SEDAD_KEYSTORE_PASSWORD --out "$apk" "$scratch/aligned.apk"
unset SEDAD_KEYSTORE_PASSWORD
rm -f "$scratch/key.p12"
"$bt/zipalign" -c -P 16 4 "$apk"
"$bt/apksigner" verify --verbose --print-certs "$apk" | tee dist/apk-signature.txt
"$bt/aapt" dump badging "$apk" > dist/apk-badging.txt
"$bt/aapt" dump permissions "$apk" > dist/apk-permissions.txt
"$bt/aapt" dump xmltree "$apk" AndroidManifest.xml > "$scratch/manifest.txt"
python3 tools/check-release-apk.py "$apk" dist/apk-signature.txt dist/apk-badging.txt dist/apk-permissions.txt "$scratch/manifest.txt" "$SEDAD_CERT_SHA256"
(cd dist && sha256sum SedadExporter-0.3.2.apk > SHA256SUMS.txt)
