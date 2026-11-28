plugins {
    // Declared here unapplied so subprojects share one plugin classloader.
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.detekt)
}

subprojects {
    apply(plugin = "io.gitlab.arturbosch.detekt")

    detekt {
        parallel = true
        buildUponDefaultConfig = true
        config.setFrom(rootProject.files("config/detekt.yml"))
        baseline = rootProject.file("config/detekt-baseline.xml")
        // All of src/, so the non-JVM source sets are analysed too.
        source.setFrom(files("src"))
    }
}
val generateWatchVersionConfig by tasks.registering {
    description = "Write watchApp/Configuration/Version.xcconfig from appVersion"
    group = "build"

    // Apple requires a bare number.
    val appVersion = libs.versions.appVersion.get().removePrefix("v")
    // Must match the Android versionCode formula. Patches are ten apart so the Wear +1 never
    // collides with the next patch.
    val buildNumber = appVersion.split(".").let { (major, minor, patch) ->
        major.toInt() * 100_000 + minor.toInt() * 1_000 + patch.toInt() * 10
    }
    val output = layout.projectDirectory.file("watchApp/Configuration/Version.xcconfig")

    inputs.property("appVersion", appVersion)
    outputs.file(output)

    doLast {
        val file = output.asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            // Generated from `appVersion` in gradle/libs.versions.toml. Do not edit.
            // Regenerate with: ./gradlew generateWatchVersionConfig
            MARKETING_VERSION = $appVersion
            CURRENT_PROJECT_VERSION = $buildNumber
            """.trimIndent() + "\n",
        )
    }
}
