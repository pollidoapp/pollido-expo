#!/bin/sh
# Android SDK kaynağını bu pakete kopyalar: ./scripts/sync-android-sdk.sh 1.0.0
# Yayınlanmamış sürümü denemek için klasör verin: ./scripts/sync-android-sdk.sh ../pollido-android-sdk
set -eu
from="${1:?Etiket veya klasör verin, ör. 1.0.0}"
root="$(cd "$(dirname "$0")/.." && pwd)"
if [ -d "$from" ]; then
  sdk="$from"
else
  tmp="$(mktemp -d)"
  trap 'rm -rf "$tmp"' EXIT
  git clone -q --depth 1 --branch "$from" https://github.com/pollidoapp/pollido-android-sdk "$tmp/sdk"
  sdk="$tmp/sdk"
fi
src="$sdk/pollido/src/main"
main="$root/android/src/main"
rm -rf "$main/java/com/pollido/sdk" "$main/res"
cp -R "$src/java/com/pollido/sdk" "$main/java/com/pollido/sdk"
cp -R "$src/res" "$main/res"
cp "$sdk/pollido/consumer-rules.pro" "$root/android/consumer-rules.pro"
echo "Android SDK kopyalandı ($from)"
