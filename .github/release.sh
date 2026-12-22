#!/usr/bin/env bash
# Legt ein Release an, wenn es die Version aus app/build.gradle.kts noch nicht gibt.
# Aufruf: release.sh <unsignierte APK> [probe]. Mit "probe" passiert alles bis auf das Anlegen.
set -euo pipefail
unsigniert=$1
probe=${2:-}

# Fingerabdruck vom Signaturschlüssel. Mit einem anderen könnte niemand mehr drüberinstallieren.
SCHLUESSEL=c9b57817a6b460bf45acf5068d094659ed7237680acdb42fe60d3a17876df12d

v=$(grep -oP 'versionName = "\K[0-9]+\.[0-9]+\.[0-9]+(?=")' app/build.gradle.kts)
if gh api "repos/$GITHUB_REPOSITORY/releases/tags/v$v" >/dev/null 2>&1; then
  echo "v$v ist schon veröffentlicht, nichts zu tun."
  exit 0
fi

bt=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
apk="$tmp/Kratzkonto-$v.apk"
if [ -n "${KRATZ_KEYSTORE_B64:-}" ] && [ -n "${KRATZ_PASSWORT:-}" ]; then
  echo "Signiere die gerade getestete APK."
  (umask 077; base64 -d <<<"$KRATZ_KEYSTORE_B64" > "$tmp/s.jks")
  "$bt/apksigner" sign --ks "$tmp/s.jks" --ks-key-alias kratzkonto --ks-pass env:KRATZ_PASSWORT --out "$apk" "$unsigniert"
elif [ -f "release/Kratzkonto-$v.apk" ]; then
  echo "Keine Secrets hinterlegt, nehme die fertig signierte APK aus release/."
  cp "release/Kratzkonto-$v.apk" "$apk"
else
  echo "::error::Für v$v fehlen die Secrets KRATZ_KEYSTORE_B64 und KRATZ_PASSWORT, und release/Kratzkonto-$v.apk gibt es auch nicht."
  exit 1
fi

zertifikat=$("$bt/apksigner" verify --print-certs "$apk")
inhalt=$("$bt/aapt2" dump badging "$apk")
grep -q "SHA-256 digest: $SCHLUESSEL" <<<"$zertifikat" || { echo "::error::Falscher Signaturschlüssel"; exit 1; }
grep -q "^package: name='de.timofiedler.kratzkonto' .*versionName='$v'" <<<"$inhalt" || { echo "::error::Falsche APK"; exit 1; }
sha256sum "$apk"

if [ -f "release/$v.md" ]; then notizen=(--notes-file "release/$v.md"); else notizen=(--generate-notes); fi
if [ -n "$probe" ]; then
  echo "Probe: v$v wäre bereit."
else
  gh release create "v$v" "$apk" --target "$GITHUB_SHA" --title "Kratzkonto $v" --latest "${notizen[@]}"
fi
