#!/bin/zsh
# Build and install zabankhan on a device.
# Usage: scripts/install.sh <android|ipad|mac> <debug|release|latest> [play]
#        scripts/install.sh status [ipad]
#        scripts/install.sh pair <name> <password>
#   android latest: download the newest GitHub release APK and install it (no build).
#   ipad latest: download the newest GitHub release IPA, re-sign it with the local profiles, install (no build).
#   android: flavor defaults to play. Tries Wi-Fi first, then USB. Pick a device with ANDROID_SERIAL.
#   pair: wait for the phone to scan the QR code WIFI:T:ADB;S:<name>;P:<password>;; and pair with it.
#   status: print which devices are reachable. Read by the Mac app (scripts/installer).
#   ipad:    DEVICE_ID overrides the iPad id.
#   mac:     the desktop app, installed in /Applications. debug is a separate app "Zabankhan Dev" with its own data.
#   mac latest: download the newest GitHub release DMG and install it (no build).
# iPad: builds without the device (generic/platform=iOS), then installs over USB or Wi-Fi via devicectl.
# iPad: free Apple ID profiles expire after 7 days, so reinstall weekly.
# Reinstalling over an existing app keeps its data. Do not delete the app first.
set -euo pipefail

usage() {
  cat >&2 <<'HELP'
Usage: scripts/install.sh <android|ipad|mac> <debug|release|latest> [play]
       scripts/install.sh status [ipad]            (ipad: skip the slower phone check)
       scripts/install.sh pair <name> <password>   (used by the installer's QR code)

Targets:
  android   Install on the Android phone (adb): Wi-Fi first, USB as fallback.
  ipad      Build with Xcode and install on the iPad.
  mac       Install the desktop app on this Mac, in /Applications.

Builds:
  debug     Package com.ziaee.zabankhan.debug (iOS: .dev). Separate app and data.
            mac: "Zabankhan Dev", also a separate app and data.
  release   Package com.ziaee.zabankhan, minified, signed with the release key.
  latest    Download the newest published release from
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
  scripts/install.sh mac latest
HELP
  exit 1
}
[[ ${1:-} == -h || ${1:-} == --help ]] && usage
[[ $# -ge 2 || ${1:-} == status ]] || usage
TARGET=$1 BUILD=${2:-} FLAVOR=${3:-play}
[[ $TARGET == status || ($TARGET == pair && $# == 3) || $BUILD == debug || $BUILD == release || $BUILD == latest ]] || usage
[[ $FLAVOR == play || $TARGET == pair ]] || usage

export JAVA_HOME=/opt/homebrew/opt/openjdk@17
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

IP_FILE=~/.android/zabankhan-phone-ip
DEVICE_ID="${DEVICE_ID:-00008122-0019308201B9801C}"

# Print the IP:port of each phone with Wireless debugging on. The port changes on every phone reboot.
# $1: another service type, $2: only this service name.
# dns-sd belongs to macOS, so it still works when adb has no access to the local network.
discover_phones() {
  local name at type=${1:-_adb-tls-connect._tcp}
  for name in $(perl -e 'alarm 2; exec @ARGV' dns-sd -B "$type" local. 2>/dev/null | awk -v only="${2:-}" '$2 == "Add" && (only == "" || $NF == only) {print $NF}' | sort -u); do
    at=$(perl -e 'alarm 2; exec @ARGV' dns-sd -L "$name" "$type" local. 2>/dev/null |
      sed -n 's/.*can be reached at \([^ ]*\).*/\1/p' | head -1) || true
    [[ -n $at ]] || continue
    dscacheutil -q host -a name "${${at%:*}%.}" | awk -v port="${at##*:}" '/^ip_address:/{print $2 ":" port; exit}'
  done
}

# Set PHONE to the phone's Wi-Fi serial. Fails if it cannot be reached.
FOUND=
connect_wifi() {
  adb start-server >&2 || return 1
  local IP=${PHONE_IP:-$(cat "$IP_FILE" 2>/dev/null || echo 192.168.1.71)}
  local HOST=${IP%:*}
  PHONE=$(adb devices | awk -v ip="$HOST:" '$2 == "device" && index($1, ip) == 1 {print $1; exit}')
  [[ -z $PHONE ]] || return 0
  [[ -n $FOUND ]] || FOUND=$(discover_phones)
  # The discovered port beats a typed one, which may be from before a reboot.
  PHONE=$(print -r -- "$FOUND" | awk -v ip="$HOST:" 'index($0, ip) == 1 {print; exit}')
  if [[ -z $PHONE && -z ${PHONE_IP:-} && $(print -r -- "$FOUND" | grep -c :) == 1 ]]; then PHONE=$FOUND; fi
  if [[ -z $PHONE ]]; then
    PHONE=$IP
    [[ $IP == *:* ]] || PHONE="$IP:5555"
  fi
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
  connect_wifi && return 0
  # The phone answers but adb cannot reach it: this server was started without local network access.
  # A new one gets the access of the program that runs this script.
  nc -z -G 3 "${PHONE%:*}" "${PHONE##*:}" 2>/dev/null || return 1
  echo "Restarting adb: macOS blocks it from the local network." >&2
  adb kill-server >&2 || true
  connect_wifi
}

# Set here, not in the function: zsh runs a function's EXIT trap when the function returns.
WORK=
trap '[[ -z $WORK ]] || { hdiutil detach -quiet "$WORK/dmg" 2>/dev/null || true; rm -rf "$WORK"; }' EXIT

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

# Packaging refuses the Homebrew JDK, so keep a Temurin one. Downloaded once.
use_packaging_jdk() {
  local jdk=~/Library/Java/JavaVirtualMachines/temurin-17.0.21.1.jdk
  if [[ ! -x $jdk/Contents/Home/bin/jpackage ]]; then
    echo "Downloading the Temurin JDK for packaging (once)..."
    WORK=$(mktemp -d)
    curl -fL --retry 3 -sS -o "$WORK/jdk.tar.gz" \
      "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_aarch64_mac_hotspot_17.0.21.1_2.tar.gz"
    echo "2a88ccb044a8fb00957be93245da6357c11b55717511509d147cbcc5d93b2109  $WORK/jdk.tar.gz" | shasum -a 256 -c -
    mkdir "$WORK/jdk"
    tar -xzf "$WORK/jdk.tar.gz" -C "$WORK/jdk" --strip-components 1
    mkdir -p "${jdk:h}"
    rm -rf "$jdk"
    mv "$WORK/jdk" "$jdk"
  fi
  export JAVA_HOME=$jdk/Contents/Home
}

# Put app bundle $1 at $2 and open it. The app's data is elsewhere and stays.
install_mac_app() {
  local src=$1 dest=$2 id
  codesign --verify --deep "$src"
  # Copy first, so a failed copy leaves the installed app alone.
  rm -rf "$dest.new"
  ditto "$src" "$dest.new"
  id=$(/usr/libexec/PlistBuddy -c 'Print CFBundleIdentifier' "$src/Contents/Info.plist")
  if pgrep -f "^$dest/Contents/MacOS/" >/dev/null; then
    echo "Closing the running app..."
    # Unlike "tell application to quit", this needs no Automation permission.
    osascript -l JavaScript -e "ObjC.import('AppKit');
      \$.NSRunningApplication.runningApplicationsWithBundleIdentifier('$id').js.forEach(a => a.terminate)" >/dev/null
    # It backs up and syncs for up to 15 s before it ends.
    for _ in {1..40}; do
      pgrep -f "^$dest/Contents/MacOS/" >/dev/null || break
      sleep 1
    done
    if pgrep -f "^$dest/Contents/MacOS/" >/dev/null; then
      rm -rf "$dest.new"
      echo "The app is still open. Quit it and try again." >&2
      exit 1
    fi
  fi
  rm -rf "$dest"
  mv "$dest.new" "$dest"
  open "$dest"
  echo "Installed $dest."
}

case $TARGET in
  status)
    if [[ $BUILD == ipad ]]; then :
    elif connect_phone 2>/dev/null; then echo "android wifi"
    elif find_usb; then echo "android usb"
    else echo "android off"; fi
    if xcrun devicectl list devices 2>/dev/null | grep -F "$DEVICE_ID" | grep -qE '[[:space:]](available|connected)'; then
      echo "ipad on"
    else
      echo "ipad off"
    fi
    ;;
  pair)
    # A new server gets local network access from the program that runs this script.
    export ANDROID_ADB_SERVER_PORT=5038
    adb kill-server >/dev/null 2>&1 || true
    adb start-server
    AT=
    for _ in {1..45}; do # 2 s each
      AT=$(discover_phones _adb-tls-pairing._tcp "$2" | head -1)
      [[ -z $AT ]] || break
    done
    [[ -n $AT ]] || { echo "The QR code was not scanned." >&2; exit 1; }
    # adb pair also exits with 0 when pairing fails.
    adb pair "$AT" "$3" | tee /dev/stderr | grep -q "Successfully paired" || exit 1
    PHONE_IP=${AT%:*}
    for _ in 1 2 3; do
      FOUND=
      connect_wifi && { echo "$PHONE_IP" > "$IP_FILE"; echo "Connected to $PHONE."; exit 0; }
    done
    echo "Paired, but cannot connect to $PHONE_IP." >&2
    exit 1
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
    if [[ $BUILD == latest ]]; then
      download_latest -macos-arm64.dmg
      mkdir dmg
      hdiutil attach -quiet -nobrowse -readonly -mountpoint "$WORK/dmg" ./*-macos-arm64.dmg
      install_mac_app dmg/Zabankhan.app /Applications/Zabankhan.app
      echo "Installed $TAG."
      exit 0
    fi
    cd "$ROOT"
    use_packaging_jdk
    NAME=Zabankhan DEV=()
    [[ $BUILD == release ]] || { NAME="Zabankhan Dev"; DEV=(-PzabankhanDesktopDev) }
    ./gradlew :composeApp:createDistributable $DEV --console=plain
    install_mac_app "composeApp/build/compose/binaries/main/app/$NAME.app" "/Applications/$NAME.app"
    ;;
  *) usage ;;
esac
