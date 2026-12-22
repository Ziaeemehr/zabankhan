#!/bin/zsh
# Build and install zabankhan on a device.
# Usage: scripts/install.sh <android|ipad|mac> <debug|release|latest> [play]
#   ipad latest: download the newest GitHub release IPA, re-sign it with the local profiles, install (no build).
#   android: flavor defaults to play. Pick the phone with ANDROID_SERIAL if several are connected.
#   ipad:    DEVICE_ID overrides the iPad id.
#   mac:     runs the iPad app on this Apple Silicon Mac (Designed for iPad), installed in ~/Applications.
# iPad: builds without the device (generic/platform=iOS), then installs over USB or Wi-Fi via devicectl.
# iPad: free Apple ID profiles expire after 7 days, so reinstall weekly.
# Reinstalling over an existing app keeps its data. Do not delete the app first.
set -euo pipefail

usage() {
  cat >&2 <<'HELP'
Usage: scripts/install.sh <android|ipad|mac> <debug|release|latest> [play]

Targets:
  android   Install on the connected Android phone (adb).
  ipad      Build with Xcode and install on the iPad.
  mac       Build the iPad app for this Mac and install it in ~/Applications.

Builds:
  debug     Package com.ziaee.zabankhan.debug (iOS: .dev). Separate app and data.
  release   Package com.ziaee.zabankhan, minified, signed with the release key.
  latest    iPad only. Download the newest published release IPA from GitHub,
            re-sign it with this Mac's development profiles and install. No build.
            Needs valid profiles: run 'ipad release' once if they expired.

Android flavors (ignored for ipad and mac):
  play      Default. Uses Google Play services (Google Drive backup).
            Same package name as play: installing one replaces the other.

Environment:
  ANDROID_SERIAL  Use this adb device as is (skips Wi-Fi connect).
  PHONE_IP        Phone Wi-Fi IP or IP:port shown in Wireless debugging.
                  If unset, discover the phone and prefer its last known IP.
  DEVICE_ID       iPad id (default 00008122-0019308201B9801C). Works over Wi-Fi
                  once the iPad is paired and "Connect via network" is on in Xcode.

Examples:
  scripts/install.sh android debug
  scripts/install.sh ipad release
  scripts/install.sh ipad latest
  scripts/install.sh mac debug
HELP
  exit 1
}
[[ ${1:-} == -h || ${1:-} == --help ]] && usage
[[ $# -ge 2 ]] || usage
TARGET=$1 BUILD=$2 FLAVOR=${3:-play}
[[ $BUILD == debug || $BUILD == release || ($BUILD == latest && $TARGET == ipad) ]] || usage
[[ $FLAVOR == play ]] || usage

export JAVA_HOME=/opt/homebrew/opt/openjdk@17
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

case $TARGET in
  android)
    # Release needs ~/.android/zabankhan-release.properties; without it the APK is unsigned and install fails.
    cd "$ROOT"
    IP_FILE=~/.android/zabankhan-phone-ip
    # Remember the phone's Wi-Fi IP when installing over USB.
    if [[ -z ${ANDROID_SERIAL:-} && -z ${PHONE_IP:-} ]] && USB_SERIAL=$(adb -d get-serialno 2>/dev/null); then
      export ANDROID_SERIAL=$USB_SERIAL
      if IP=$(adb -s "$USB_SERIAL" shell ip -f inet addr show wlan0 2>/dev/null | awk '/inet /{sub(/\/.*/,"",$2); print $2}') && [[ -n $IP ]]; then
        echo "$IP" > "$IP_FILE"
      fi
      # Enable adb over TCP so a later run works without USB (resets on phone reboot).
      adb -s "$USB_SERIAL" tcpip 5555 >&2 || true
      adb -s "$USB_SERIAL" wait-for-device
    fi
    if [[ -z ${ANDROID_SERIAL:-} ]]; then
      # Start a separate server for Wi-Fi so discovery and connections work even
      # when the default ADB server was started in a sandbox.
      if [[ -z ${ADB_SERVER_SOCKET:-} && -z ${ANDROID_ADB_SERVER_PORT:-} ]]; then
        export ANDROID_ADB_SERVER_PORT=5038
      fi
      adb start-server
      IP=${PHONE_IP:-$(cat "$IP_FILE" 2>/dev/null || echo 192.168.1.71)}
      if [[ $IP == *:* ]]; then
        PHONE=$IP
      else
        # A freshly started adb daemon may take a moment to discover the phone.
        for attempt in 1 2 3; do
          CONNECTED=$(adb devices | awk '$2 == "device" {printf "%s ", $1}')
          SERVICES=$(adb mdns services 2>/dev/null || true)
          # Match IP:port connections and ADB's mDNS transport aliases.
          PHONE=$(awk -v ip="$IP" -v allow_other="${PHONE_IP:+no}" -v connected="$CONNECTED" '
            BEGIN {
              n = split(connected, devices, " ")
              for (i = 1; i <= n; i++) online[devices[i]] = 1
            }
            $2 == "_adb-tls-connect._tcp" && !seen[$3]++ {
              alias = $1 "._adb-tls-connect._tcp"
              serial = (alias in online) ? alias : $3
              if (index($3, ip ":") == 1) preferred = serial
              candidate = serial
              count++
            }
            END {
              for (serial in online) {
                if (index(serial, ip ":") == 1) { print serial; exit }
              }
              if (preferred) print preferred
              else if (count == 1 && allow_other != "no") print candidate
            }
          ' <<< "$SERVICES")
          [[ -n $PHONE ]] && break
          [[ $attempt == 3 ]] || sleep 1
        done
        PHONE=${PHONE:-"$IP:5555"}
      fi
      if [[ $(adb -s "$PHONE" get-state 2>/dev/null) != device ]]; then
        adb connect "$PHONE" >&2 || true
      fi
      if [[ $(adb -s "$PHONE" get-state 2>/dev/null) != device ]]; then
        echo "Cannot connect to $PHONE. On the phone, open Wireless debugging and use its IP address and port:" >&2
        echo "  PHONE_IP=<ip:port> $0 android $BUILD" >&2
        echo "Or plug in USB once and run this script: it enables adb over Wi-Fi (tcpip 5555) and saves the IP." >&2
        echo "Keep the phone and Mac on the same Wi-Fi network. adb must run outside any sandbox." >&2
        exit 1
      fi
      export ANDROID_SERIAL=$PHONE
    fi
    ./gradlew ":composeApp:install${(C)FLAVOR}${(C)BUILD}"
    ;;
  ipad)
    DEVICE_ID="${DEVICE_ID:-00008122-0019308201B9801C}"
    if [[ $BUILD == latest ]]; then
      WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
      cd "$WORK"
      TAG=$(gh release view -R "$(cd "$ROOT" && gh repo view --json nameWithOwner -q .nameWithOwner)" --json tagName -q .tagName)
      gh release download "$TAG" -R "$(cd "$ROOT" && gh repo view --json nameWithOwner -q .nameWithOwner)" -p '*ios-unsigned.ipa' -p SHA256SUMS
      grep ios-unsigned.ipa SHA256SUMS | shasum -a 256 -c -
      unzip -q ./*ios-unsigned.ipa
      APP=Payload/Zabankhan.app
      IDENTITY=$(security find-identity -v -p codesigning | awk '/Apple Development/{print $2; exit}')
      [[ -n $IDENTITY ]] || { echo "No Apple Development signing identity found." >&2; exit 1; }
      # Find a non-expired local profile for a bundle id, copy it in and sign with its entitlements.
      resign() {
        local bundle=$1 id prof found=""
        id=$(/usr/libexec/PlistBuddy -c 'Print CFBundleIdentifier' "$bundle/Info.plist")
        for prof in ~/Library/Developer/Xcode/UserData/Provisioning\ Profiles/*.mobileprovision(N) ~/Library/MobileDevice/Provisioning\ Profiles/*.mobileprovision(N); do
          security cms -D -i "$prof" > p.plist 2>/dev/null || continue
          [[ $(/usr/libexec/PlistBuddy -c 'Print Entitlements:application-identifier' p.plist) == *.$id ]] || continue
          [[ $(date -j -f '%a %b %d %T %Z %Y' "$(/usr/libexec/PlistBuddy -c 'Print ExpirationDate' p.plist)" +%s) -gt $(date +%s) ]] || continue
          found=$prof; break
        done
        [[ -n $found ]] || { echo "No valid profile for $id. Run: $0 ipad release" >&2; exit 1; }
        cp "$found" "$bundle/embedded.mobileprovision"
        /usr/libexec/PlistBuddy -x -c 'Print Entitlements' p.plist > ent.plist
        codesign -f -s "$IDENTITY" --entitlements ent.plist "$bundle"
      }
      find "$APP" \( -name '*.framework' -o -name '*.dylib' \) -print0 | xargs -0 -r -n1 codesign -f -s "$IDENTITY"
      for ext in "$APP"/PlugIns/*.appex(N); do resign "$ext"; done
      resign "$APP"
      codesign -v --deep "$APP"
      xcrun devicectl device install app --device "$DEVICE_ID" "$APP"
      echo "Installed $TAG. Profiles expire: re-run before $(/usr/libexec/PlistBuddy -c 'Print ExpirationDate' p.plist)"
      exit 0
    fi
    CONFIG=${(C)BUILD}
    cd "$ROOT/iosApp"
    xcodegen generate
    xcodebuild \
      -project iosApp.xcodeproj \
      -scheme iosApp \
      -configuration "$CONFIG" \
      -destination "generic/platform=iOS" \
      -derivedDataPath "build/ipad-$BUILD" \
      -allowProvisioningUpdates \
      build
    xcrun devicectl device install app \
      --device "$DEVICE_ID" \
      "build/ipad-$BUILD/Build/Products/$CONFIG-iphoneos/Zabankhan.app"
    echo "Installed. Next reinstall due: $(date -v+6d '+%Y-%m-%d')"
    ;;
  mac)
    CONFIG=${(C)BUILD}
    APP_NAME=Zabankhan; [[ $BUILD == debug ]] && APP_NAME="Zabankhan Dev"
    DEST="$HOME/Applications/$APP_NAME.app"
    cd "$ROOT/iosApp"
    xcodegen generate
    xcodebuild \
      -project iosApp.xcodeproj \
      -scheme iosApp \
      -configuration "$CONFIG" \
      -destination "platform=macOS,variant=Designed for iPad" \
      -derivedDataPath "build/mac-$BUILD" \
      -allowProvisioningUpdates \
      build || exit 1
    APP_PATH="build/mac-$BUILD/Build/Products/$CONFIG-iphoneos/Zabankhan.app"
    if [[ ! -d "$APP_PATH" ]]; then
      echo "Build did not produce $APP_PATH" >&2
      exit 1
    fi
    # macOS opens an iOS app only inside a Wrapper bundle, the same layout Xcode uses.
    pkill -f -- "${DEST//./\\.}/" || true
    rm -rf "$DEST"
    mkdir -p "$DEST/Wrapper"
    cp -R "$APP_PATH" "$DEST/Wrapper/"
    ln -s Wrapper/Zabankhan.app "$DEST/WrappedBundle"
    open "$DEST"
    echo "Installed $DEST. Next reinstall due: $(date -v+6d '+%Y-%m-%d')"
    ;;
  *) usage ;;
esac
