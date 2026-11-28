import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
}

kotlin {
    // watchOS for the Apple Watch app, and iOS for its iPhone companion. Compose Multiplatform
    // cannot render on watchOS, so both Apple UIs are SwiftUI and this framework is the logic
    // they drive. The iPhone app exists for one job -- setting the bring-your-own alert
    // channel, which nobody can type on a watch -- and the watch works without it.
    //   watchosArm64        - Apple Watch Series 4 and later (arm64_32)
    //   watchosDeviceArm64  - newer watch hardware built for arm64
    //   watchosSimulatorArm64 - simulator on Apple Silicon
    //   watchosX64          - simulator on Intel, which is what this project is developed on
    //   iosArm64            - iPhone
    //   iosSimulatorArm64 / iosX64 - simulator on Apple Silicon / Intel
    // Collected into an XCFramework as well as published individually.
    //
    // A device build targets arm64 *and* arm64_32 at once -- Series 9 and later against
    // everything from Series 4 -- and a single-architecture framework cannot satisfy both, so
    // an archive could never link. The XCFramework carries one fat slice per platform
    // variant, which is the only shape that works for a real submission.
    //
    // The individual frameworks stay, because they are what the fast path uses: a simulator
    // build needs one slice and linking four would make the inner loop several times slower
    // for nothing. watchApp/Scripts/build-kotlin-framework.sh picks between them.
    val xcframework = XCFramework("SharedLogic")
    listOf(
        watchosArm64(),
        watchosDeviceArm64(),
        watchosSimulatorArm64(),
        watchosX64(),
        iosArm64(),
        iosSimulatorArm64(),
        iosX64(),
    ).forEach { appleTarget ->
        appleTarget.binaries.framework {
            baseName = "SharedLogic"
            isStatic = true
            // kmpeer travels inside this framework rather than as a second one: two Kotlin
            // frameworks in one app would mean two Kotlin runtimes that cannot share objects.
            export(project(":kmpeer"))
            xcframework.add(this)
        }
    }
    android {
       namespace = "com.halotap.app.sharedLogic"
       compileSdk = libs.versions.android.compileSdk.get().toInt()
       minSdk = libs.versions.android.minSdk.get().toInt()
       compilerOptions {
           jvmTarget = JvmTarget.JVM_11
       }
       androidResources {
           enable = true
       }
       withHostTest {
           isIncludeAndroidResources = true
       }
       // The Keystore and SharedPreferences code cannot be tested on the JVM: there is no
       // real Android Keystore to encrypt against, and that crypto is exactly the part worth
       // proving. These run on a device or emulator.
       withDeviceTestBuilder {
           sourceSetTreeName = "test"
       }.configure {
           instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
       }
    }
    sourceSets {
        commonMain.dependencies {
            // Deliberately empty: no third-party dependencies.
        }
        // Apple only. Swift reaches kmpeer's SessionLink through this framework; the Android
        // apps depend on :kmpeer directly, so Android sharedLogic stays dependency-free.
        appleMain.dependencies {
            api(project(":kmpeer"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.androidx.testRunner)
            implementation(libs.androidx.testExt.junit)
        }
    }
}