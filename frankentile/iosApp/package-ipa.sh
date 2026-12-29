#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0 OR Unlicense
set -euo pipefail

IOS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${IOS_DIR}/.." && pwd)"

FRAMEWORK_DIR="${ROOT_DIR}/composeApp/build/bin/iosArm64/releaseFramework/ComposeApp.framework"
if [ ! -d "${FRAMEWORK_DIR}" ]; then
  echo "Missing iOS release framework at ${FRAMEWORK_DIR}. Run ':composeApp:linkReleaseFrameworkIosArm64' first." >&2
  exit 1
fi

VERSION_NAME="$(grep -E '^frankentile\.versionName=' "${ROOT_DIR}/gradle.properties" | head -n 1 | cut -d= -f2- | tr -d '[:space:]')"
if [ -z "${VERSION_NAME}" ]; then
  echo "Failed to read frankentile.versionName from ${ROOT_DIR}/gradle.properties" >&2
  exit 1
fi

VERSION_CODE="${FRANKENTILE_VERSION_CODE:-$(git -C "${ROOT_DIR}" rev-list --count HEAD 2>/dev/null | tr -d '[:space:]')}"
if ! [[ "${VERSION_CODE}" =~ ^[0-9]+$ ]] || [ "${VERSION_CODE}" -le 0 ]; then
  echo "Invalid resolved iOS versionCode: '${VERSION_CODE}'" >&2
  exit 1
fi

OUT_IPA_RAW="${1:-${IOS_DIR}/build/FrankenTile-${VERSION_NAME}-ios-unsigned.ipa}"
mkdir -p "$(dirname "${OUT_IPA_RAW}")"
OUT_IPA="$(cd "$(dirname "${OUT_IPA_RAW}")" && pwd)/$(basename "${OUT_IPA_RAW}")"
rm -f "${OUT_IPA}"

DERIVED_DATA="${IOS_DIR}/build/DerivedData"
STAGE_DIR="${IOS_DIR}/build/ipa-stage"
rm -rf "${DERIVED_DATA}" "${STAGE_DIR}"

plutil -lint "${IOS_DIR}/Info.plist" >/dev/null

xcodebuild \
  -project "${IOS_DIR}/FrankenTile.xcodeproj" \
  -scheme FrankenTile \
  -configuration Release \
  -sdk iphoneos \
  -destination 'generic/platform=iOS' \
  -derivedDataPath "${DERIVED_DATA}" \
  CODE_SIGNING_ALLOWED=NO \
  CODE_SIGNING_REQUIRED=NO \
  CODE_SIGN_IDENTITY="" \
  DEVELOPMENT_TEAM="" \
  build

APP_PATH="${DERIVED_DATA}/Build/Products/Release-iphoneos/FrankenTile.app"
if [ ! -d "${APP_PATH}" ]; then
  echo "Built FrankenTile.app not found at ${APP_PATH}" >&2
  exit 1
fi

test -x "${APP_PATH}/FrankenTile"
archs="$(lipo -archs "${APP_PATH}/FrankenTile")"
echo "Built binary architectures: ${archs}"
case " ${archs} " in
  *" arm64 "*) ;;
  *)
    echo "Expected arm64 device slice in FrankenTile binary, got: ${archs}" >&2
    exit 1
    ;;
esac

test -f "${APP_PATH}/PkgInfo"
test -f "${APP_PATH}/Assets.car"

# Remove any residual code signature artifacts so sideloaders (AltStore/SideStore/Sideloadly) re-sign cleanly.
rm -rf "${APP_PATH}/_CodeSignature" "${APP_PATH}/embedded.mobileprovision"

/usr/libexec/PlistBuddy -c "Set :CFBundleShortVersionString ${VERSION_NAME}" "${APP_PATH}/Info.plist"
/usr/libexec/PlistBuddy -c "Set :CFBundleVersion ${VERSION_CODE}" "${APP_PATH}/Info.plist"
plutil -lint "${APP_PATH}/Info.plist" >/dev/null

actual_short="$(/usr/libexec/PlistBuddy -c "Print :CFBundleShortVersionString" "${APP_PATH}/Info.plist")"
actual_build="$(/usr/libexec/PlistBuddy -c "Print :CFBundleVersion" "${APP_PATH}/Info.plist")"
actual_exec="$(/usr/libexec/PlistBuddy -c "Print :CFBundleExecutable" "${APP_PATH}/Info.plist")"
actual_pkg="$(/usr/libexec/PlistBuddy -c "Print :CFBundlePackageType" "${APP_PATH}/Info.plist")"
actual_id="$(/usr/libexec/PlistBuddy -c "Print :CFBundleIdentifier" "${APP_PATH}/Info.plist")"
test "${actual_short}" = "${VERSION_NAME}"
test "${actual_build}" = "${VERSION_CODE}"
test "${actual_exec}" = "FrankenTile"
test "${actual_pkg}" = "APPL"
test "${actual_id}" = "net.hordeslop.frankentile"

mkdir -p "${STAGE_DIR}/Payload"
ditto "${APP_PATH}" "${STAGE_DIR}/Payload/FrankenTile.app"
(
  cd "${STAGE_DIR}"
  zip -qry "${OUT_IPA}" Payload
)

unzip -l "${OUT_IPA}" | grep -q "Payload/FrankenTile.app/FrankenTile"
unzip -l "${OUT_IPA}" | grep -q "Payload/FrankenTile.app/Info.plist"
echo "Packaged AltStore-ready unsigned IPA: ${OUT_IPA} (version ${VERSION_NAME} / build ${VERSION_CODE})"
