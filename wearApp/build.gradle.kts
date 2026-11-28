import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}

dependencies {
    // No :sharedUI: Wear OS needs androidx.wear.compose, not Compose Multiplatform's Material 3.
    implementation(project(":sharedLogic"))
    implementation(project(":kmpeer"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.play.services.wearable)
    // Pinned: play-services-wearable pulls androidx.fragment 1.1.0, which lacks the
    // ActivityResult APIs this app uses, and lint fails the build on it.
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.work.runtime)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.navigation)

    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.androidx.concurrentFutures)

    implementation(libs.wear.toolingPreview)
    // The JUnit variant: a plain Android module has no multiplatform runner to map kotlin.test.
    androidTestImplementation(libs.kotlin.testJunit)
    androidTestImplementation(libs.androidx.testRunner)
    androidTestImplementation(libs.androidx.testExt.junit)
    androidTestImplementation(libs.androidx.work.testing)
    androidTestImplementation(libs.androidx.composeUi.testJunit4)
    // Supplies the empty ComponentActivity createComposeRule() hosts; without it the rule
    // fails with "Activity not found".
    debugImplementation(libs.androidx.composeUi.testManifest)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

// Computed per module rather than read from the root project, which the configuration
// cache discourages.
val appVersionName: String = libs.versions.appVersion.get().removePrefix("v")
val appVersionCode: Int = appVersionName.split(".").let { (major, minor, patch) ->
    major.toInt() * 100_000 + minor.toInt() * 1_000 + patch.toInt() * 10
}

android {
    namespace = "com.halotap.app.wear"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        // Same applicationId as :androidApp: Play serves the phone and Wear APKs from one
        // listing only when they share it.
        applicationId = "com.halotap.app"
        minSdk = libs.versions.android.wearMinSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // +1: Play requires a distinct versionCode per APK under one applicationId. Patch codes
        // are spaced ten apart so this never reaches the next patch's phone code.
        versionCode = appVersionCode + 1
        versionName = appVersionName
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    // Signing credentials come only from the environment so none is ever committed; without
    // them the release build is unsigned.
    val keystorePath: String? = System.getenv("ANDROID_KEYSTORE_PATH")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}
