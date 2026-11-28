# =============================================================================
# Halotap - build, test, and run automation for both watches
#
# Requirements:
#   * JDK 17+. Gradle itself comes from the wrapper checked into this repo.
#   * The Android SDK, for every wear-* target.
#   * Xcode and xcodegen (brew install xcodegen), for every watch-* and phone-* target.
#
# Any variable below can be overridden per invocation, e.g.
#   make wear-avd AVD_NAME=MyWatch
#   make watch-build CONFIG=Release
#
# Run `make help` to list targets.
# =============================================================================

# -----------------------------------------------------------------------------
# Host detection
# -----------------------------------------------------------------------------
UNAME_M := $(shell uname -m)

# Simulator binaries are host-architecture-specific: an Intel Mac cannot run an
# arm64 simulator slice and an Apple Silicon Mac cannot run the x64 one. So the
# Kotlin/Native target used for tests, and the arch handed to xcodebuild, both
# follow the host. This block is the only thing that changes when this repo
# moves to Apple Silicon -- which it will have to, since Kotlin/Native has
# deprecated both the macos_x64 host and the watchosX64 target.
ifneq (,$(filter arm64 aarch64,$(UNAME_M)))
    KN_TEST_TARGET     := watchosSimulatorArm64
    KN_IOS_TEST_TARGET := iosSimulatorArm64
    WATCH_SIM_ARCH     := arm64
else
    KN_TEST_TARGET     := watchosX64
    KN_IOS_TEST_TARGET := iosX64
    WATCH_SIM_ARCH     := x86_64
endif

# -----------------------------------------------------------------------------
# Android / Wear OS
# -----------------------------------------------------------------------------
ANDROID_SDK ?= $(if $(ANDROID_HOME),$(ANDROID_HOME),$(HOME)/Library/Android/sdk)
ADB         := $(ANDROID_SDK)/platform-tools/adb
EMULATOR    := $(ANDROID_SDK)/emulator/emulator
AVDMANAGER  := $(ANDROID_SDK)/cmdline-tools/latest/bin/avdmanager
SDKMANAGER  := $(ANDROID_SDK)/cmdline-tools/latest/bin/sdkmanager

AVD_NAME    ?= Halotap_Wear
WEAR_IMAGE  ?= system-images;android-34;android-wear;x86_64
WEAR_DEVICE ?= wearos_large_round

# applicationId and namespace differ on purpose -- :wearApp shares the
# applicationId with :androidApp so Play can serve both from one listing -- so
# the launch component cannot be shortened to ".MainActivity".
APP_ID        := com.halotap.app
WEAR_ACTIVITY := $(APP_ID)/$(APP_ID).wear.MainActivity

# -----------------------------------------------------------------------------
# Apple Watch
# -----------------------------------------------------------------------------
WATCH_DIR     := watchApp
WATCH_PROJECT := $(WATCH_DIR)/watchApp.xcodeproj
WATCH_TARGET  ?= Halotap
CONFIG        ?= Debug

# Driven by -scheme now that the watchOS simulator runtime matching Xcode's SDK is
# installed. It previously had to use -target, because a -scheme build resolves destinations
# first and that failed outright when no installed runtime matched. If this starts failing
# with "Found no destinations", the runtime is missing:
#   xcodebuild -downloadPlatform watchOS
#
# Signed ad-hoc rather than CODE_SIGNING_ALLOWED=NO. Disabling signing strips entitlements,
# and without a keychain access group every SecItemAdd fails with errSecMissingEntitlement --
# so the app silently cannot save a PIN at all.
# Pinned to one architecture, matching the host.
#
# The pre-build script stages exactly one Kotlin slice, chosen from ARCHS. The generated
# project leaves ONLY_ACTIVE_ARCH at NO, so an unconstrained build compiles arm64 *and*
# x86_64 and one slice cannot satisfy both -- which is how CI failed with "ignoring file
# SharedLogic... found architecture 'arm64', required architecture 'x86_64'". Pinning here
# keeps the Swift link and the staged slice in agreement whatever destination resolution does,
# so a surprising destination degrades to a wrong-but-building choice rather than a hard stop.
#
# Simulator only. watch-build-device targets real hardware, whose architecture is not the
# host's.
WATCH_SIM_FLAGS := ARCHS=$(WATCH_SIM_ARCH) ONLY_ACTIVE_ARCH=YES

# Override to pin a particular simulator; otherwise Scripts/watch-destination.sh asks
# xcodebuild which ones exist and takes the newest.
WATCH_DEST ?=

# Build output goes under watchApp/build instead of Xcode's shared DerivedData. Two reasons:
# CI has to be able to find the .app to assert the shared framework really got linked into it,
# and `make clean` can then actually remove the build, which it could not before.
WATCH_DERIVED := build/DerivedData

XCODEBUILD := xcodebuild -project watchApp.xcodeproj -scheme $(WATCH_TARGET) \
	-configuration $(CONFIG) -derivedDataPath $(WATCH_DERIVED) \
	CODE_SIGN_IDENTITY=- CODE_SIGNING_REQUIRED=NO

.DEFAULT_GOAL := help
.PHONY: help test test-shared test-android test-kmpeer test-device test-watch wear-build wear-install \
	wear-run wear-avd wear-emulator wear-logcat android-build lint \
	watch-project watch-build watch-build-device phone-build phone-build-device pair-check \
	clean sanity

# -----------------------------------------------------------------------------
# Help
# -----------------------------------------------------------------------------
help:
	@echo "Halotap targets"
	@echo ""
	@echo "  Shared logic"
	@echo "    test                Run the shared tests on this host ($(KN_TEST_TARGET)) and the JVM"
	@echo "    test-shared         Shared tests on the watchOS simulator only"
	@echo "    test-android        Shared tests on the JVM only"
	@echo "    test-kmpeer         kmpeer's tests on the iOS and watchOS simulators and the JVM"
	@echo "    test-device         Wear unit and UI tests on a connected watch"
	@echo ""
	@echo "  Wear OS"
	@echo "    wear-avd            Install the Wear system image and create the '$(AVD_NAME)' AVD"
	@echo "    wear-emulator       Boot that AVD (blocks; run it in its own terminal)"
	@echo "    wear-build          Assemble the debug APK"
	@echo "    wear-install        Install it on the running watch or emulator"
	@echo "    wear-run            Install, then launch it"
	@echo "    wear-logcat         Follow this app's logs only"
	@echo ""
	@echo "  Apple Watch"
	@echo "    watch-project       Regenerate the Xcode project from project.yml"
	@echo "    watch-build         Build for the watch simulator ($(WATCH_SIM_ARCH))"
	@echo "    test-watch          Watch unit and UI tests on the watch simulator"
	@echo "    watch-build-device  Build the arm64_32 device slice"
	@echo ""
	@echo "  iPhone companion (sets the alert channel; embeds the watch app)"
	@echo "    phone-build         Build for the iPhone simulator ($(WATCH_SIM_ARCH)), watch app included"
	@echo "    phone-build-device  Build the iPhone and watch device slices"
	@echo "    pair-check          Send a channel from a paired iPhone simulator to its watch"
	@echo ""
	@echo "  Other"
	@echo "    android-build       Assemble the phone companion (onboarding surface)"
	@echo "    lint                detekt over every module, then Android lint"
	@echo "    sanity              test, wear-build, watch-build, phone-build, in that order"
	@echo "    demo                Re-record docs/demo.gif from both running watches"
	@echo "    clean               Delete Gradle output and the generated Xcode project"

# -----------------------------------------------------------------------------
# Shared logic
# -----------------------------------------------------------------------------
test: test-shared test-android test-kmpeer

test-shared:
	./gradlew :sharedLogic:$(KN_TEST_TARGET)Test

test-android:
	./gradlew :sharedLogic:testAndroidHostTest

# kmpeer on both Apple simulators, because its iPhone and watch delegates are different code,
# and on the JVM for the portable-value contract. The property-list tests are the ones that
# matter most: they round-trip payloads through the same binary format WatchConnectivity uses.
test-kmpeer:
	./gradlew :kmpeer:$(KN_TEST_TARGET)Test :kmpeer:$(KN_IOS_TEST_TARGET)Test :kmpeer:testAndroidHostTest

# Needs a connected watch or a running emulator (`make wear-avd && make wear-emulator`).
# These cover the Android Keystore encryption, the armed marker, and the alarm and escalation
# worker path -- none of which can be tested on the JVM: there is no real Keystore there, and
# no WorkManager. CI runs this on a Wear emulator in the `android-device` job.
test-device:
	./gradlew :sharedLogic:connectedAndroidDeviceTest :wearApp:connectedDebugAndroidTest

# -----------------------------------------------------------------------------
# Wear OS
# -----------------------------------------------------------------------------
# sdkmanager is a no-op when the image is already present, so this is safe to
# re-run. --force replaces an existing AVD of the same name, and `echo no`
# declines avdmanager's custom-hardware-profile prompt.
wear-avd:
	$(SDKMANAGER) "$(WEAR_IMAGE)"
	echo no | $(AVDMANAGER) create avd --force -n "$(AVD_NAME)" -k "$(WEAR_IMAGE)" -d $(WEAR_DEVICE)

wear-emulator:
	$(EMULATOR) -avd $(AVD_NAME) -no-audio

wear-build:
	./gradlew :wearApp:assembleDebug

wear-install:
	./gradlew :wearApp:installDebug

wear-run: wear-install
	$(ADB) shell am start -n $(WEAR_ACTIVITY)

wear-logcat:
	$(ADB) logcat --pid=$$($(ADB) shell pidof -s $(APP_ID))

android-build:
	./gradlew :androidApp:assembleDebug

lint:
	./gradlew detekt
	./gradlew :wearApp:lintDebug

# -----------------------------------------------------------------------------
# Apple Watch
# -----------------------------------------------------------------------------
# The project is generated, not committed, so a watch-* target has to produce it before it
# can build. Driven by file dependencies rather than regenerated every time: xcodegen rewriting
# the project is what makes the very next `xcodebuild -showdestinations` occasionally report no
# simulators at all, which failed the watch tests in CI moments after the build had succeeded
# against one. Regenerating only when something it reads has changed removes that trigger, and
# saves the work besides.
#
# Sources, Tests, UITests, Complication, Scripts and the iPhone app's Sources are listed as
# directories on purpose. Scripts because xcodegen copies the pre-build script into the
# project inline, so an edit to it does nothing until the project is regenerated. project.yml globs them, so a file
# being added or removed has to regenerate the project or it would never be compiled -- and a
# directory's timestamp moves when its contents are added or removed, though not when an
# existing file is merely edited, which is exactly the distinction wanted here.
WATCH_PBXPROJ  := $(WATCH_PROJECT)/project.pbxproj
WATCH_XCCONFIG := $(WATCH_DIR)/Configuration/Version.xcconfig

$(WATCH_XCCONFIG): gradle/libs.versions.toml build.gradle.kts
	./gradlew generateWatchVersionConfig

$(WATCH_PBXPROJ): $(WATCH_DIR)/project.yml $(WATCH_XCCONFIG) $(WATCH_DIR)/Sources $(WATCH_DIR)/Tests \
		$(WATCH_DIR)/UITests $(WATCH_DIR)/Complication $(WATCH_DIR)/Scripts iosApp/Sources
	cd $(WATCH_DIR) && xcodegen generate

watch-project: $(WATCH_PBXPROJ)

watch-build: watch-project
	@dest="$(WATCH_DEST)"; \
	[ -n "$$dest" ] || dest=$$($(WATCH_DIR)/Scripts/watch-destination.sh $(WATCH_TARGET)); \
	[ -n "$$dest" ] || { \
		echo "error: no watchOS simulator destination. Install a runtime with:"; \
		echo "           xcodebuild -downloadPlatform watchOS"; exit 1; }; \
	echo "note: watchOS simulator $$dest, arch $(WATCH_SIM_ARCH)"; \
	cd $(WATCH_DIR) && $(XCODEBUILD) -destination "id=$$dest" $(WATCH_SIM_FLAGS) build

# Needs the watchOS simulator runtime matching Xcode's SDK:
#   xcodebuild -downloadPlatform watchOS
# Signed ad-hoc, because unsigned builds have no keychain entitlement and every settings
# save is then silently dropped -- which is exactly the bug these tests caught.
test-watch: watch-project
	@dest="$(WATCH_DEST)"; \
	[ -n "$$dest" ] || dest=$$($(WATCH_DIR)/Scripts/watch-destination.sh $(WATCH_TARGET)); \
	[ -n "$$dest" ] || { \
		echo "error: no watchOS simulator destination. Install a runtime with:"; \
		echo "           xcodebuild -downloadPlatform watchOS"; exit 1; }; \
	echo "note: watchOS simulator $$dest, arch $(WATCH_SIM_ARCH)"; \
	cd $(WATCH_DIR) && xcodebuild test -project watchApp.xcodeproj -scheme $(WATCH_TARGET) \
	  -derivedDataPath $(WATCH_DERIVED) $(WATCH_SIM_FLAGS) \
	  -destination "id=$$dest" CODE_SIGN_IDENTITY=- CODE_SIGNING_REQUIRED=NO

# A compile check against real watch hardware, not a shippable archive.
#
# CODE_SIGNING_ALLOWED=NO rather than the ad-hoc signing the simulator targets use: ad-hoc is
# refused on the device SDK, by Xcode 26 explicitly and by Xcode 16 via the entitlements that
# need a development certificate. Entitlement coverage lives in test-watch, which signs
# ad-hoc on the simulator and is the suite that caught the keychain bug.
#
# Both device architectures, unpinned: the pre-build script now stages the fat slice the
# Kotlin plugin assembles for its XCFramework, so arm64 and arm64_32 both link. That is the
# same shape a real archive needs, which is the point of checking it here.
watch-build-device: watch-project
	cd $(WATCH_DIR) && xcodebuild -project watchApp.xcodeproj -scheme $(WATCH_TARGET) \
	  -configuration $(CONFIG) -derivedDataPath $(WATCH_DERIVED) \
	  -destination 'generic/platform=watchOS' \
	  CODE_SIGNING_ALLOWED=NO build

# -----------------------------------------------------------------------------
# iPhone companion
# -----------------------------------------------------------------------------
# Lives in the same Xcode project as the watch app because it embeds it: building the iPhone
# app builds the watch app too, each with its own Kotlin slice (see the pre-build script).
PHONE_TARGET := HalotapPhone
PHONE_APP    := $(WATCH_DIR)/$(WATCH_DERIVED)/Build/Products/$(CONFIG)-iphonesimulator/$(PHONE_TARGET).app

# A generic simulator destination, so no particular iPhone simulator has to exist; the
# architecture is still pinned to the host's, as for the watch.
phone-build: watch-project
	cd $(WATCH_DIR) && xcodebuild -project watchApp.xcodeproj -scheme $(PHONE_TARGET) \
	  -configuration $(CONFIG) -derivedDataPath $(WATCH_DERIVED) \
	  -destination 'generic/platform=iOS Simulator' $(WATCH_SIM_FLAGS) \
	  CODE_SIGN_IDENTITY=- CODE_SIGNING_REQUIRED=NO build

# A compile check of both device builds, iPhone and the watch app inside it. Unsigned for the
# same reason as watch-build-device.
phone-build-device: watch-project
	cd $(WATCH_DIR) && xcodebuild -project watchApp.xcodeproj -scheme $(PHONE_TARGET) \
	  -configuration $(CONFIG) -derivedDataPath $(WATCH_DERIVED) \
	  -destination 'generic/platform=iOS' CODE_SIGNING_ALLOWED=NO build

# The one end-to-end check of the iPhone -> watch path short of real hardware: installs both
# apps on a paired iPhone and watch simulator, saves a webhook on the iPhone, and waits for the
# watch to log that it applied it. Uses the first connected pair unless PAIR_PHONE and
# PAIR_WATCH name one; create a pair with `xcrun simctl pair <watch-udid> <phone-udid>`.
pair-check: phone-build
	$(WATCH_DIR)/Scripts/pair-check.sh "$(PHONE_APP)" "$(PAIR_PHONE)" "$(PAIR_WATCH)"

# -----------------------------------------------------------------------------
# Housekeeping
# -----------------------------------------------------------------------------
sanity: test wear-build watch-build phone-build

# Needs both watches booted with Halotap installed and a PIN of 1234, plus
# ffmpeg, ImageMagick and Pillow. Records each watch separately and aligns the
# two on the moment they arm; see the script for why they are not driven at once.
demo:
	scripts/record-demo.sh

clean:
	./gradlew clean
	rm -rf $(WATCH_PROJECT) $(WATCH_DIR)/build $(WATCH_DIR)/Info.plist iosApp/Info.plist
