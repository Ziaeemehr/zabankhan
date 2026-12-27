#!/bin/zsh
# Build and install zabankhan on a device.
# Usage: scripts/install.sh <android|ipad|mac> <debug|release|latest> [play]
#        scripts/install.sh status
#   android latest: download the newest GitHub release APK and install it (no build).
#   ipad latest: download the newest GitHub release IPA, re-sign it with the local profiles, install (no build).
#   android: flavor defaults to play. Tries Wi-Fi first, then USB. Pick a device with ANDROID_SERIAL.
#   status: print which devices are reachable. Read by the Mac app (scripts/installer).
#   ipad:    DEVICE_ID overrides the iPad id.
#   mac:     runs the iPad app on this Apple Silicon Mac (Designed for iPad), installed in ~/Applications.
# iPad: builds without the device (generic/platform=iOS), then installs over USB or Wi-Fi via devicectl.
# iPad: free Apple ID profiles expire after 7 days, so reinstall weekly.
# Reinstalling over an existing app keeps its data. Do not delete the app first.
set -euo pipefail

usage() {
  cat >&2 <<'HELP'
Usage: scripts/install.sh <android|ipad|mac> <debug|release|latest> [play]
       scripts/install.sh status

Targets:
  android   Install on the Android phone (adb): Wi-Fi first, USB as fallback.
  ipad      Build with Xcode and install on the iPad.
  mac       Build the iPad app for this Mac and install it in ~/Applications.

Builds:
  debug     Package com.ziaee.zabankhan.debug (iOS: .dev). Separate app and data.
  release   Package com.ziaee.zabankhan, minified, signed with the release key.
  latest    android and ipad only. Download the newest published release from
            GitHub and install it. No build.
            iPad: re-signed with this Mac's development profiles. Expired ones
            are renewed first (needs the Apple account signed in to Xcode).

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
  scripts/install.sh android latest
  scripts/install.sh ipad release
  scripts/install.sh ipad latest
  scripts/install.sh mac debug
HELP
  exit 1
}
[[ ${1:-} == -h || ${1:-} == --help ]] && usage
[[ $# -ge 2 || ${1:-} == status ]] || usage
TARGET=$1 BUILD=${2:-} FLAVOR=${3:-play}
[[ $TARGET == status || $BUILD == debug || $BUILD == release || ($BUILD == latest && $TARGET != mac) ]] || usage
[[ $FLAVOR == play ]] || usage

export JAVA_HOME=/opt/homebrew/opt/openjdk@17
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

IP_FILE=~/.android/zabankhan-phone-ip
DEVICE_ID="${DEVICE_ID:-00008122-0019308201B9801C}"

# Set PHONE to the phone's Wi-Fi serial. Fails if it cannot be reached.
connect_wifi() {
  adb start-server >&2 || return 1
  local IP=${PHONE_IP:-$(cat "$IP_FILE" 2>/dev/null || echo 192.168.1.71)}
  local attempt CONNECTED SERVICES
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
  [[ $(adb -s "$PHONE" get-state 2>/dev/null) == device ]] && return 0
  # Drop a stale "offline" entry left when the phone slept, or connect does nothing.
  adb disconnect "$PHONE" >/dev/null 2>&1 || true
  # adb itself waits over 30 s for an unreachable address; stop after 6.
  perl -e 'alarm 6; exec @ARGV' adb connect "$PHONE" >&2 || true
  [[ $(adb -s "$PHONE" get-state 2>/dev/null) == device ]]
}

# Set PHONE to the USB serial. A cable is held by one adb server only, so also ask the default one.
find_usb() {
  PHONE=$(adb -d get-serialno 2>/dev/null) && return 0
  [[ -n $OWN_ADB_SERVER ]] || return 1
  unset ANDROID_ADB_SERVER_PORT
  PHONE=$(adb -d get-serialno 2>/dev/null)
}

# Try the default adb server, then a separate one: either can lose access to the
# local network (started in a sandbox, or blocked by macOS) while the other works.
OWN_ADB_SERVER=
connect_phone() {
  connect_wifi && return 0
  [[ -z ${ADB_SERVER_SOCKET:-} && -z ${ANDROID_ADB_SERVER_PORT:-} ]] || return 1
  export ANDROID_ADB_SERVER_PORT=5038
  OWN_ADB_SERVER=1
  connect_wifi
}

# Set here, not in the function: zsh runs a function's EXIT trap when the function returns.
WORK=
trap '[[ -z $WORK ]] || rm -rf "$WORK"' EXIT

# Download the newest release file matching $1 into a temporary folder, verify it and cd there. Sets TAG.
download_latest() {
  local repo
  repo=$(cd "$ROOT" && gh repo view --json nameWithOwner -q .nameWithOwner)
  WORK=$(mktemp -d)
  cd "$WORK"
  TAG=$(gh release view -R "$repo" --json tagName -q .tagName)
  echo "Downloading $TAG from GitHub..."
  gh release download "$TAG" -R "$repo" -p "*$1" -p SHA256SUMS
  [[ -n $(print -r -- *$1(N)) ]] || { echo "Release $TAG has no $1 file yet." >&2; exit 1; }
  grep -F -- "$1" SHA256SUMS | shasum -a 256 -c -
}

# Get a new profile for bundle id $1: Xcode only renews one while building, so build an empty app with that id.
renew_profile() {
  local team
  team=$(awk '/DEVELOPMENT_TEAM:/{print $2; exit}' "$ROOT/iosApp/project.yml")
  echo "Renewing the Apple profile for $1..."
  rm -rf renew
  mkdir renew
  cp "$ROOT/iosApp/iosApp/iosApp.entitlements" renew/
  echo '@main struct Stub { static func main() {} }' > renew/Stub.swift
  cat > renew/project.yml <<YML
name: Stub
targets:
  Stub:
    type: application
    platform: iOS
    deploymentTarget: "16.0"
    sources: [Stub.swift]
    settings:
      PRODUCT_BUNDLE_IDENTIFIER: $1
      DEVELOPMENT_TEAM: $team
      CODE_SIGN_STYLE: Automatic
      CODE_SIGN_ENTITLEMENTS: iosApp.entitlements
      GENERATE_INFOPLIST_FILE: YES
      SWIFT_VERSION: "5.0"
YML
  xcodegen generate -q --spec renew/project.yml &&
    xcodebuild -quiet -project renew/Stub.xcodeproj -scheme Stub -configuration Release \
      -destination "generic/platform=iOS" -derivedDataPath renew/dd -allowProvisioningUpdates \
      CONFIGURATION_BUILD_DIR="$PWD/renew/out" build &&
    [[ -f renew/out/Stub.app/embedded.mobileprovision ]]
}

case $TARGET in
  status)
    if connect_phone 2>/dev/null; then echo "android wifi"
    elif find_usb; then echo "android usb"
    else echo "android off"; fi
    if xcrun devicectl list devices 2>/dev/null | grep -F "$DEVICE_ID" | grep -qE '[[:space:]](available|connected)'; then
      echo "ipad on"
    else
      echo "ipad off"
    fi
    ;;
  android)
    cd "$ROOT"
    if [[ -z ${ANDROID_SERIAL:-} ]]; then
      if connect_phone; then
        echo "Using $PHONE over Wi-Fi."
      elif [[ -z ${PHONE_IP:-} ]] && find_usb; then
        echo "Wi-Fi not available. Using $PHONE over USB."
        # Remember the Wi-Fi IP and enable adb over TCP so a later run works without USB (resets on phone reboot).
        IP=$(adb -s "$PHONE" shell ip -f inet addr show wlan0 2>/dev/null | awk '/inet /{sub(/\/.*/,"",$2); print $2}') || true
        [[ -z $IP ]] || echo "$IP" > "$IP_FILE"
        adb -s "$PHONE" tcpip 5555 >&2 || true
        adb -s "$PHONE" wait-for-device
      else
        echo "Cannot connect to the phone. On the phone, open Wireless debugging and use its IP address and port:" >&2
        echo "  PHONE_IP=<ip:port> $0 android $BUILD" >&2
        echo "Or plug in USB and run this script: it also enables adb over Wi-Fi (tcpip 5555) and saves the IP." >&2
        echo "Keep the phone and Mac on the same Wi-Fi network. adb must run outside any sandbox." >&2
        exit 1
      fi
      export ANDROID_SERIAL=$PHONE
    fi
    if [[ $BUILD == latest ]]; then
      download_latest -play.apk
      adb install -r ./*-play.apk
      echo "Installed $TAG."
      exit 0
    fi
    # Release needs ~/.android/zabankhan-release.properties; without it the APK is unsigned and install fails.
    ./gradlew ":composeApp:install${(C)FLAVOR}${(C)BUILD}"
    ;;
  ipad)
    if [[ $BUILD == latest ]]; then
      download_latest -ios-unsigned.ipa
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
        if [[ -z $found ]]; then
          renew_profile "$id" || { echo "No valid profile for $id. Run: $0 ipad release" >&2; exit 1; }
          found=renew/out/Stub.app/embedded.mobileprovision
          security cms -D -i "$found" > p.plist
        fi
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
