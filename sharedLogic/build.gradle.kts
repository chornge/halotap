import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
}

kotlin {
    // A device build targets arm64 and arm64_32 at once, which only the XCFramework can satisfy;
    // the per-target frameworks stay for single-slice simulator builds.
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
            // Exported rather than shipped as a second framework: two Kotlin frameworks in one app
            // would carry two runtimes that cannot share objects.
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
       // Keystore crypto needs a real device or emulator; it cannot be tested on the JVM.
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
        // Apple only: Swift reaches kmpeer through this framework, while the Android apps depend
        // on :kmpeer directly.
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