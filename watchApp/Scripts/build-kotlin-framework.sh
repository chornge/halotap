#!/bin/bash
#
# Builds the sharedLogic slice this Xcode build needs and stages it where the static
# FRAMEWORK_SEARCH_PATHS points. Staged per platform so the iPhone and watch builds in one run
# don't overwrite each other's framework.
#
# A watch device build targets arm64 and arm64_32 at once, so it needs the fat framework.
# Simulator builds link only the host architecture's slice, which is much faster.
set -euo pipefail

if [ "${CONFIGURATION}" = "Release" ]; then KT_BUILD=release; else KT_BUILD=debug; fi
capitalize() { printf '%s%s' "$(echo "${1:0:1}" | tr '[:lower:]' '[:upper:]')" "${1:1}"; }

case "${SDK_NAME}" in
  watchsimulator*)
    case "${ARCHS}" in
      *arm64*) KT_TARGET=watchosSimulatorArm64 ;;
      *)       KT_TARGET=watchosX64 ;;
    esac
    TASK=":sharedLogic:link$(capitalize "${KT_BUILD}")Framework$(capitalize "${KT_TARGET}")"
    FRAMEWORK="sharedLogic/build/bin/${KT_TARGET}/${KT_BUILD}Framework/SharedLogic.framework"
    SLICE="${KT_TARGET}"
    ;;
  watchos*)
    TASK=":sharedLogic:assemble$(capitalize "${KT_BUILD}")WatchosFatFrameworkForSharedLogicXCFramework"
    FRAMEWORK="sharedLogic/build/SharedLogicXCFrameworkTemp/fatframework/${KT_BUILD}/watchos/SharedLogic.framework"
    SLICE="watchos fat, arm64_32 and arm64"
    ;;
  iphonesimulator*)
    case "${ARCHS}" in
      *arm64*) KT_TARGET=iosSimulatorArm64 ;;
      *)       KT_TARGET=iosX64 ;;
    esac
    TASK=":sharedLogic:link$(capitalize "${KT_BUILD}")Framework$(capitalize "${KT_TARGET}")"
    FRAMEWORK="sharedLogic/build/bin/${KT_TARGET}/${KT_BUILD}Framework/SharedLogic.framework"
    SLICE="${KT_TARGET}"
    ;;
  iphoneos*)
    # Every iPhone the deployment target allows is arm64, so no fat framework is needed.
    TASK=":sharedLogic:link$(capitalize "${KT_BUILD}")FrameworkIosArm64"
    FRAMEWORK="sharedLogic/build/bin/iosArm64/${KT_BUILD}Framework/SharedLogic.framework"
    SLICE="iosArm64"
    ;;
  *)
    echo "error: build-kotlin-framework.sh does not handle SDK_NAME='${SDK_NAME}'" >&2
    exit 1
    ;;
esac

cd "${SRCROOT}/.."
echo "note: building ${TASK}"
./gradlew "${TASK}"

if [ ! -d "${FRAMEWORK}" ]; then
  echo "error: expected framework at ${FRAMEWORK} but it is missing" >&2
  exit 1
fi

STAGE="${SRCROOT}/build/kotlin-framework/${PLATFORM_NAME}"
mkdir -p "${STAGE}"
rm -rf "${STAGE}/SharedLogic.framework"
cp -R "${FRAMEWORK}" "${STAGE}/"
echo "note: staged ${SLICE} ${KT_BUILD} framework at ${STAGE}"
