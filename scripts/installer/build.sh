#!/bin/zsh
# Build the installer window and put it in ~/Applications. Needs Xcode. Run again after moving the repo.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
APP="$HOME/Applications/Zabankhan Installer.app"
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT

swiftc -parse-as-library -swift-version 5 -O -target arm64-apple-macosx14.0 \
  "$HERE/Installer.swift" -o "$TMP/ZabankhanInstaller"
mkdir "$TMP/icon.iconset"
for size in 128 256 512; do
  sips -z $size $size "$ROOT/iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/AppIcon.png" \
    --out "$TMP/icon.iconset/icon_${size}x${size}.png" >/dev/null
done
iconutil -c icns "$TMP/icon.iconset" -o "$TMP/AppIcon.icns"

rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp "$TMP/ZabankhanInstaller" "$APP/Contents/MacOS/"
cp "$TMP/AppIcon.icns" "$APP/Contents/Resources/"
PLIST="$APP/Contents/Info.plist"
plutil -create xml1 "$PLIST"
plutil -insert CFBundleIdentifier -string com.ziaee.zabankhan.installer "$PLIST"
plutil -insert CFBundleName -string "Zabankhan Installer" "$PLIST"
plutil -insert CFBundleExecutable -string ZabankhanInstaller "$PLIST"
plutil -insert CFBundlePackageType -string APPL "$PLIST"
plutil -insert CFBundleIconFile -string AppIcon "$PLIST"
plutil -insert CFBundleShortVersionString -string 1.0 "$PLIST"
plutil -insert LSMinimumSystemVersion -string 14.0 "$PLIST"
plutil -insert RepoRoot -string "$ROOT" "$PLIST"
# macOS asks once for local network access; adb needs it to reach the phone.
plutil -insert NSLocalNetworkUsageDescription -string "برای پیدا کردن گوشی و آیپد روی وای‌فای" "$PLIST"
plutil -insert NSBonjourServices -json '["_adb-tls-connect._tcp"]' "$PLIST"

# A stable identity keeps that permission across rebuilds; ad-hoc works but asks again.
IDENTITY=$(security find-identity -v -p codesigning | awk '/Apple Development/{print $2; exit}')
codesign -f -s "${IDENTITY:--}" "$APP"
echo "Installed $APP"
