// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false

    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.compose.multiplatform) apply false
}

/**
 * Schreibt die gemeinsame Versionsnummer fuer Xcode (iosApp/Version.xcconfig). Wird vor `xcodegen generate`
 * aufgerufen, damit Android und iOS immer dieselbe fachliche Version tragen.
 */
tasks.register("writeIosVersion") {
    val version = providers.gradleProperty("appVersion")
    val target = layout.projectDirectory.file("iosApp/Version.xcconfig")
    inputs.property("version", version)
    outputs.file(target)
    doLast {
        val name = version.get()
        val build = name.substringBefore('-').split('.').map { it.toInt() }
            .let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }
        target.asFile.writeText(
            "// Automatisch erzeugt von ./gradlew writeIosVersion - nicht von Hand aendern.\n" +
                "MARKETING_VERSION = ${name.substringBefore('-')}\nCURRENT_PROJECT_VERSION = $build\n",
        )
    }
}
