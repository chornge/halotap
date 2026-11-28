import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
}

// kmpeer — pronounced "compeer": an equal or close companion.
//
// Latest-state sync between a phone app and its watch app: the Wearable Data Layer on Android
// and WatchConnectivity on Apple, behind one Kotlin API. It lives in Halotap's repo until it
// has proven itself on both platforms, so it must never import com.halotap.* -- extracting it
// is meant to be a move, not a rewrite.
//
// Deliberately free of third-party dependencies, kotlinx-coroutines included: `suspend` is
// stdlib, and every platform callback here maps onto a continuation directly. The one
// dependency is the platform's own transport, play-services-wearable, on Android.
kotlin {
    // iOS for the phone side and watchOS for the watch side, each with the same simulator
    // pair: arm64 for Apple Silicon hosts, x64 for Intel ones (deprecated, but it is what
    // this project is developed on).
    iosArm64()
    iosSimulatorArm64()
    iosX64()
    watchosArm64()
    watchosDeviceArm64()
    watchosSimulatorArm64()
    watchosX64()

    android {
        namespace = "io.github.chornge.kmpeer"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        withHostTest {}
    }

    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        androidMain.dependencies {
            implementation(libs.play.services.wearable)
        }
    }
}
