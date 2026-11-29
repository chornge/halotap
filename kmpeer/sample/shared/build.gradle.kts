import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
}

kotlin {
    val xcframework = XCFramework("KmpeerSample")
    listOf(
        iosArm64(),
        iosSimulatorArm64(),
        iosX64(),
        watchosArm64(),
        watchosDeviceArm64(),
        watchosSimulatorArm64(),
        watchosX64(),
    ).forEach { appleTarget ->
        appleTarget.binaries.framework {
            baseName = "KmpeerSample"
            isStatic = true
            export(project(":kmpeer"))
            xcframework.add(this)
        }
    }

    android {
        namespace = "io.github.chornge.kmpeer.sample.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        withHostTest {}
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":kmpeer"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
