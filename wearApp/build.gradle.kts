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
    // Only :sharedLogic, deliberately. :sharedUI is Compose Multiplatform, whose Material 3 is
    // built for round-rectangle screens; Wear OS needs androidx.wear.compose instead, so the
    // watch draws its own UI over the shared state machine.
    implementation(project(":sharedLogic"))
    // Phone<->watch sync over the Data Layer. Halotap's own module for now, extracted later.
    implementation(project(":kmpeer"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.play.services.wearable)
    // play-services-wearable drags in androidx.fragment 1.1.0, which predates the
    // ActivityResult APIs this app registers in onCreate. Lint fails the build on it
    // rather than letting it break at runtime.
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.work.runtime)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.navigation)

    // The tile, which is the fast way in: one swipe from the watch face rather than finding an
    // icon in a launcher in the dark. ProtoLayout rather than Compose because the system
    // renders a tile in its own process.
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.androidx.concurrentFutures)

    implementation(libs.wear.toolingPreview)
    // The JUnit variant: a plain Android module has no multiplatform test runner,
    // so kotlin.test needs to be mapped onto JUnit4 explicitly.
    androidTestImplementation(libs.kotlin.testJunit)
    androidTestImplementation(libs.androidx.testRunner)
    androidTestImplementation(libs.androidx.testExt.junit)
    // TestListenableWorkerBuilder, so the escalation worker can be driven directly rather
    // than through WorkManager's scheduler. The alarm and worker path is the app's headline
    // durability claim and had no test of its own at all.
    androidTestImplementation(libs.androidx.work.testing)
    // The screens are the app: every state the user can be in is a composable, and the one
    // invariant that has broken twice -- a duress code must be indistinguishable from a real
    // disarm -- is only observable by looking at what gets drawn.
    androidTestImplementation(libs.androidx.composeUi.testJunit4)
    // Supplies the empty ComponentActivity that createComposeRule() hosts the content in.
    // Without it the rule fails at startup with "Activity not found".
    debugImplementation(libs.androidx.composeUi.testManifest)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

// Derived from the single `appVersion` entry in gradle/libs.versions.toml. Computed here
// rather than read from the root project, which the configuration cache discourages.
val appVersionName: String = libs.versions.appVersion.get().removePrefix("v")
val appVersionCode: Int = appVersionName.split(".").let { (major, minor, patch) ->
    major.toInt() * 100_000 + minor.toInt() * 1_000 + patch.toInt() * 10
}

android {
    namespace = "com.halotap.app.wear"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        // Same applicationId as :androidApp on purpose. Play delivers a Wear APK and a phone
        // APK from one listing only when they share it, differing by version code.
        applicationId = "com.halotap.app"
        minSdk = libs.versions.android.wearMinSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // Both derived from `appVersion` in gradle/libs.versions.toml, which is the only
        // place the version is declared. 0.1.0 -> 1000, 0.2.1 -> 2010, 1.0.0 -> 100000.
        // Patches are spaced ten apart so the wear +1 below cannot collide with the
        // next patch's phone code -- under the old x100 spacing, wear 0.2.0 and phone
        // 0.2.1 were both 201, which Play rejects as a duplicate for one applicationId.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = appVersionCode + 1
        versionName = appVersionName
        // +1 so the Wear APK never collides with the phone APK: Play requires every
        // APK in one release to carry a distinct versionCode, and these two share an
        // applicationId on purpose.
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    // Release signing comes from the environment so that no keystore or password is ever
    // committed. Absent -- which is every local build -- the release type stays unsigned and
    // `assembleRelease` still works; only the publishing pipeline needs real credentials.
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
