#!/bin/bash
#
# Builds the KmpeerSample slice this Xcode build needs and stages it where FRAMEWORK_SEARCH_PATHS
# points. A watch device build targets arm64 and arm64_32 at once, so it needs the fat framework.
set -euo pipefail

if [ "${CONFIGURATION}" = "Release" ]; then KT_BUILD=release; else KT_BUILD=debug; fi
capitalize() { printf '%s%s' "$(echo "${1:0:1}" | tr '[:lower:]' '[:upper:]')" "${1:1}"; }
MODULE=kmpeer/sample/shared

case "${SDK_NAME}" in
  watchsimulator*) case "${ARCHS}" in *arm64*) KT_TARGET=watchosSimulatorArm64 ;; *) KT_TARGET=watchosX64 ;; esac ;;
  iphonesimulator*) case "${ARCHS}" in *arm64*) KT_TARGET=iosSimulatorArm64 ;; *) KT_TARGET=iosX64 ;; esac ;;
  iphoneos*) KT_TARGET=iosArm64 ;;
  watchos*) KT_TARGET="" ;;
  *) echo "error: build-kotlin-framework.sh does not handle SDK_NAME='${SDK_NAME}'" >&2; exit 1 ;;
esac

if [ -n "${KT_TARGET}" ]; then
  TASK=":kmpeer:sample:shared:link$(capitalize "${KT_BUILD}")Framework$(capitalize "${KT_TARGET}")"
  FRAMEWORK="${MODULE}/build/bin/${KT_TARGET}/${KT_BUILD}Framework/KmpeerSample.framework"
else
  TASK=":kmpeer:sample:shared:assemble$(capitalize "${KT_BUILD}")WatchosFatFrameworkForKmpeerSampleXCFramework"
  FRAMEWORK="${MODULE}/build/KmpeerSampleXCFrameworkTemp/fatframework/${KT_BUILD}/watchos/KmpeerSample.framework"
fi

cd "${SRCROOT}/../../.."
echo "note: building ${TASK}"
./gradlew "${TASK}"
[ -d "${FRAMEWORK}" ] || { echo "error: expected framework at ${FRAMEWORK} but it is missing" >&2; exit 1; }

STAGE="${SRCROOT}/build/kotlin-framework/${PLATFORM_NAME}"
mkdir -p "${STAGE}"
rm -rf "${STAGE}/KmpeerSample.framework"
cp -R "${FRAMEWORK}" "${STAGE}/"
