#!/bin/sh
# iOS SDK kaynağını verilen etiketten bu pakete kopyalar: ./scripts/sync-ios-sdk.sh 1.1.0
set -eu
tag="${1:?Etiket verin, ör. 1.1.0}"
root="$(cd "$(dirname "$0")/.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
git clone -q --depth 1 --branch "$tag" https://github.com/pollidoapp/pollido-ios-sdk "$tmp/sdk"
rm -rf "$root/ios/PollidoSDK" "$root/ios/PollidoNotificationService"
cp -R "$tmp/sdk/Sources/PollidoSDK" "$root/ios/PollidoSDK"
cp -R "$tmp/sdk/Sources/PollidoNotificationService" "$root/ios/PollidoNotificationService"
echo "iOS SDK $tag kopyalandı"
