UNAME_M := $(shell uname -m)

# Simulators only run slices of the host's architecture.
ifneq (,$(filter arm64 aarch64,$(UNAME_M)))
    KN_TEST_TARGET     := watchosSimulatorArm64
    KN_IOS_TEST_TARGET := iosSimulatorArm64
    WATCH_SIM_ARCH     := arm64
else
    KN_TEST_TARGET     := watchosX64
    KN_IOS_TEST_TARGET := iosX64
    WATCH_SIM_ARCH     := x86_64
endif

ANDROID_SDK ?= $(if $(ANDROID_HOME),$(ANDROID_HOME),$(HOME)/Library/Android/sdk)
ADB         := $(ANDROID_SDK)/platform-tools/adb
EMULATOR    := $(ANDROID_SDK)/emulator/emulator
AVDMANAGER  := $(ANDROID_SDK)/cmdline-tools/latest/bin/avdmanager
SDKMANAGER  := $(ANDROID_SDK)/cmdline-tools/latest/bin/sdkmanager

# Emulators run system images of the host's architecture.
ANDROID_ABI := $(if $(filter arm64 aarch64,$(UNAME_M)),arm64-v8a,x86_64)

AVD_NAME    ?= Halotap_Wear
WEAR_IMAGE  ?= system-images;android-34;android-wear;$(ANDROID_ABI)
WEAR_DEVICE ?= wearos_large_round

# A phone to pair with the Wear AVD. Pairing needs the Pixel Watch app, which only the Play
# Store provides, so the image must be a Play one.
PHONE_AVD_NAME ?= Halotap_Phone
PHONE_IMAGE    ?= system-images;android-34;google_apis_playstore;$(ANDROID_ABI)
PHONE_DEVICE   ?= pixel_6

# applicationId and namespace differ, so the activity cannot be shortened to ".MainActivity".
APP_ID        := com.halotap.app
WEAR_ACTIVITY := $(APP_ID)/$(APP_ID).wear.MainActivity

WATCH_DIR     := watchApp
WATCH_PROJECT := $(WATCH_DIR)/watchApp.xcodeproj
WATCH_TARGET  ?= Halotap
CONFIG        ?= Debug

# Pinned to the host arch: the pre-build script stages one Kotlin slice, chosen from ARCHS.
WATCH_SIM_FLAGS := ARCHS=$(WATCH_SIM_ARCH) ONLY_ACTIVE_ARCH=YES

# A simulator UDID to pin; empty picks one.
WATCH_DEST ?=

# Under watchApp/build, where CI looks for the .app and `make clean` removes it.
WATCH_DERIVED := build/DerivedData

# Simulator builds are signed ad-hoc: CODE_SIGNING_ALLOWED=NO strips the keychain entitlement,
# and the app then cannot store a PIN.
XCODEBUILD := xcodebuild -project watchApp.xcodeproj -scheme $(WATCH_TARGET) \
	-configuration $(CONFIG) -derivedDataPath $(WATCH_DERIVED) \
	CODE_SIGN_IDENTITY=- CODE_SIGNING_REQUIRED=NO

.DEFAULT_GOAL := help
.PHONY: help test test-shared test-android test-kmpeer test-device test-watch wear-build wear-install \
	wear-run wear-avd wear-emulator wear-logcat android-build android-avd android-emulator \
	wear-pair wear-pair-check lint \
	watch-project watch-build watch-build-device phone-build phone-build-device test-phone pair-check \
	phone-launch-check testflight \
	kmpeer-sample-android kmpeer-sample-wear-check kmpeer-sample-apple kmpeer-sample-check \
	clean sanity demo

help:
	@echo "Halotap targets"
	@echo ""
	@echo "  Shared logic"
	@echo "    test                Shared and kmpeer tests on this host's simulators and the JVM"
	@echo "    test-shared         Shared tests on the watchOS simulator only"
	@echo "    test-android        Shared tests on the JVM only"
	@echo "    test-kmpeer         kmpeer's tests on the iOS and watchOS simulators and the JVM"
	@echo "    test-device         Wear, shared, kmpeer and phone app tests on a watch or emulator"
	@echo ""
	@echo "  Wear OS"
	@echo "    wear-avd            Install the Wear system image and create the '$(AVD_NAME)' AVD"
	@echo "    wear-emulator       Boot that AVD (blocks; run it in its own terminal)"
	@echo "    wear-build          Assemble the debug APK"
	@echo "    wear-install        Install it on the running watch or emulator"
	@echo "    wear-run            Install, then launch it"
	@echo "    wear-logcat         Follow this app's logs only"
	@echo ""
	@echo "  Wear OS with a phone (emulators)"
	@echo "    android-avd         Create the '$(PHONE_AVD_NAME)' phone AVD, with the Play Store"
	@echo "    android-emulator    Boot it (blocks; run it in its own terminal)"
	@echo "    wear-pair           Pair the running phone and watch emulators"
	@echo "    wear-pair-check     Phone settings reach a closed watch app, and survive a disconnect"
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
	@echo "    test-phone          iPhone app UI tests on the newest iPhone simulator"
	@echo "    pair-check          Send a channel from a paired iPhone simulator to its watch"
	@echo "    phone-launch-check  Launch the iPhone app on a new unpaired simulator; fails on a crash"
	@echo "    testflight          Build and upload to TestFlight (needs Xcode 26+ and fastlane/.env)"
	@echo ""
	@echo "  kmpeer sample (the README demo as four real apps)"
	@echo "    kmpeer-sample-android     Assemble the phone and Wear OS samples"
	@echo "    kmpeer-sample-wear-check  Both directions between paired emulators (run wear-pair first)"
	@echo "    kmpeer-sample-apple       Build the iPhone sample, watch app included"
	@echo "    kmpeer-sample-check       Both directions between a new pair of simulators"
	@echo ""
	@echo "  Other"
	@echo "    android-build       Assemble the phone companion (onboarding surface)"
	@echo "    lint                detekt over every module, then Android lint"
	@echo "    sanity              test, wear-build, watch-build, phone-build, in that order"
	@echo "    demo                Re-record docs/demo.gif from both running watches"
	@echo "    clean               Delete Gradle output and the generated Xcode project"

test: test-shared test-android test-kmpeer

test-shared:
	./gradlew :sharedLogic:$(KN_TEST_TARGET)Test

test-android:
	./gradlew :sharedLogic:testAndroidHostTest

test-kmpeer:
	./gradlew :kmpeer:$(KN_TEST_TARGET)Test :kmpeer:$(KN_IOS_TEST_TARGET)Test :kmpeer:testAndroidHostTest \
	  :kmpeer:sample:shared:testAndroidHostTest

# The phone app shares the Wear app's applicationId with a lower versionCode, so it installs only
# once the Wear app is gone.
test-device:
	./gradlew :sharedLogic:connectedAndroidDeviceTest :kmpeer:connectedAndroidDeviceTest \
	  :wearApp:connectedDebugAndroidTest
	-$(ADB) uninstall $(APP_ID) >/dev/null 2>&1
	./gradlew :androidApp:connectedDebugAndroidTest

# `echo no` declines avdmanager's custom hardware profile prompt.
wear-avd:
	$(SDKMANAGER) "$(WEAR_IMAGE)"
	echo no | $(AVDMANAGER) create avd --force -n "$(AVD_NAME)" -k "$(WEAR_IMAGE)" -d $(WEAR_DEVICE)

wear-emulator:
	$(EMULATOR) -avd $(AVD_NAME) -no-audio

# avdmanager leaves the Play Store off even on a Play image.
android-avd:
	$(SDKMANAGER) "$(PHONE_IMAGE)"
	echo no | $(AVDMANAGER) create avd --force -n "$(PHONE_AVD_NAME)" -k "$(PHONE_IMAGE)" -d $(PHONE_DEVICE)
	perl -pi -e 's/^PlayStore\.enabled=.*/PlayStore.enabled=true/' "$(HOME)/.android/avd/$(PHONE_AVD_NAME).avd/config.ini"

android-emulator:
	$(EMULATOR) -avd $(PHONE_AVD_NAME) -no-audio

# The first pairing needs the Pixel Watch app on the phone and its prompts answered there.
wear-pair:
	ADB=$(ADB) scripts/wear-pair.sh

# Debug builds: the phone's test receiver exists only there.
wear-pair-check:
	./gradlew :androidApp:assembleDebug :wearApp:assembleDebug
	ADB=$(ADB) scripts/wear-pair-check.sh androidApp/build/outputs/apk/debug/androidApp-debug.apk \
	  wearApp/build/outputs/apk/debug/wearApp-debug.apk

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
	./gradlew :wearApp:lintDebug :androidApp:lintDebug

# Regenerated only when an input changes: regenerating can make the next -showdestinations
# find no simulators. Directories are prerequisites so adding or removing a file regenerates;
# Scripts too, because xcodegen inlines the pre-build script into the project.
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

# Device builds are compile checks, unsigned because the device SDK refuses ad-hoc signing.
watch-build-device: watch-project
	cd $(WATCH_DIR) && xcodebuild -project watchApp.xcodeproj -scheme $(WATCH_TARGET) \
	  -configuration $(CONFIG) -derivedDataPath $(WATCH_DERIVED) \
	  -destination 'generic/platform=watchOS' \
	  CODE_SIGNING_ALLOWED=NO build

PHONE_TARGET := HalotapPhone
PHONE_APP    := $(WATCH_DIR)/$(WATCH_DERIVED)/Build/Products/$(CONFIG)-iphonesimulator/$(PHONE_TARGET).app

phone-build: watch-project
	cd $(WATCH_DIR) && xcodebuild -project watchApp.xcodeproj -scheme $(PHONE_TARGET) \
	  -configuration $(CONFIG) -derivedDataPath $(WATCH_DERIVED) \
	  -destination 'generic/platform=iOS Simulator' $(WATCH_SIM_FLAGS) \
	  CODE_SIGN_IDENTITY=- CODE_SIGNING_REQUIRED=NO build

phone-build-device: watch-project
	cd $(WATCH_DIR) && xcodebuild -project watchApp.xcodeproj -scheme $(PHONE_TARGET) \
	  -configuration $(CONFIG) -derivedDataPath $(WATCH_DERIVED) \
	  -destination 'generic/platform=iOS' CODE_SIGNING_ALLOWED=NO build

# PAIR_PHONE and PAIR_WATCH pick a simulator pair; empty uses the first connected one, and
# PAIR_NEW=1 creates a throwaway pair.
# Paired or not: the tests accept either, since only the status line differs.
test-phone: watch-project
	@dest=$$($(WATCH_DIR)/Scripts/watch-destination.sh $(PHONE_TARGET) iOS); \
	[ -n "$$dest" ] || { \
		echo "error: no iPhone simulator destination. Install a runtime with:"; \
		echo "           xcodebuild -downloadPlatform iOS"; exit 1; }; \
	echo "note: iPhone simulator $$dest, arch $(WATCH_SIM_ARCH)"; \
	cd $(WATCH_DIR) && xcodebuild test -project watchApp.xcodeproj -scheme $(PHONE_TARGET) \
	  -derivedDataPath $(WATCH_DERIVED) $(WATCH_SIM_FLAGS) \
	  -destination "id=$$dest" CODE_SIGN_IDENTITY=- CODE_SIGNING_REQUIRED=NO

pair-check: phone-build
	PAIR_CHECK_NEW_PAIR="$(PAIR_NEW)" \
	  $(WATCH_DIR)/Scripts/pair-check.sh "$(PHONE_APP)" "$(PAIR_PHONE)" "$(PAIR_WATCH)"

# CI runs it with CONFIG=Release, the configuration TestFlight ships.
phone-launch-check: phone-build
	$(WATCH_DIR)/Scripts/launch-check.sh "$(PHONE_APP)"

testflight:
	bundle exec fastlane ios beta $(if $(GROUPS),groups:"$(GROUPS)")

sanity: test wear-build watch-build phone-build

demo:
	scripts/record-demo.sh

SAMPLE_DIR := kmpeer/sample/apple
SAMPLE_APP := $(SAMPLE_DIR)/build/DerivedData/Build/Products/Debug-iphonesimulator/KmpeerSamplePhone.app

kmpeer-sample-android:
	./gradlew :kmpeer:sample:android:assembleDebug :kmpeer:sample:wear:assembleDebug

kmpeer-sample-wear-check: kmpeer-sample-android
	ADB=$(ADB) kmpeer/sample/scripts/android-pair-check.sh \
	  kmpeer/sample/android/build/outputs/apk/debug/android-debug.apk \
	  kmpeer/sample/wear/build/outputs/apk/debug/wear-debug.apk

kmpeer-sample-apple:
	cd $(SAMPLE_DIR) && xcodegen generate --quiet
	cd $(SAMPLE_DIR) && xcodebuild -project KmpeerSample.xcodeproj -scheme KmpeerSamplePhone \
	  -derivedDataPath build/DerivedData -destination 'generic/platform=iOS Simulator' \
	  $(WATCH_SIM_FLAGS) CODE_SIGN_IDENTITY=- CODE_SIGNING_REQUIRED=NO build

kmpeer-sample-check: kmpeer-sample-apple
	kmpeer/sample/scripts/apple-pair-check.sh "$(SAMPLE_APP)"

clean:
	./gradlew clean
	rm -rf $(WATCH_PROJECT) $(WATCH_DIR)/build $(WATCH_DIR)/Info.plist iosApp/Info.plist
	rm -rf $(SAMPLE_DIR)/KmpeerSample.xcodeproj $(SAMPLE_DIR)/build
