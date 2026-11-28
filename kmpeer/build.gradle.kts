import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
}

// A standalone library: it must never import com.halotap.*, and takes no third-party
// dependencies (kotlinx-coroutines included) beyond the platform transport.
kotlin {
    // The deprecated x64 simulator targets serve Intel hosts.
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
