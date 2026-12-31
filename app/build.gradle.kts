// Eine fachliche Versionsnummer fuer Android und iOS (gradle.properties: appVersion, im Release aus dem Git-Tag).
val appVersion = providers.gradleProperty("appVersion").get()
val appVersionCode = appVersion.substringBefore('-').split('.').map { it.toInt() }
    .let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.ubodigat.ticketsystem"
    compileSdk {
        // Compose 1.13 (BOM 2026.12) verlangt mindestens API 37.1 zum Kompilieren; targetSdk bleibt 37.
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.ubodigat.ticketsystem"
        // Plan v2, Entscheidung 1: Android 11+, damit Firmen- und Scannergeraete (Android 11-13) unterstuetzt werden.
        minSdk = 30
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersion

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseKeystorePath = providers.environmentVariable("ANDROID_RELEASE_KEYSTORE_PATH").orNull
    signingConfigs {
        if (releaseKeystorePath != null) {
            create("production") {
                storeFile = file(releaseKeystorePath)
                storePassword = providers.environmentVariable("ANDROID_RELEASE_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("ANDROID_RELEASE_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("ANDROID_RELEASE_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = providers.gradleProperty("debugApplicationIdSuffix").orNull ?: ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            if (releaseKeystorePath != null) {
                signingConfig = signingConfigs.getByName("production")
            }
            proguardFiles("proguard-rules.pro")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":shared"))
    // Oberflaeche, Navigation, Kamera/Scanner kommen aus :shared; hier nur die Android-Huelle.
    implementation(libs.jb.compose.runtime)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.koin.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.biometric)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
