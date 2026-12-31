// Gemeinsame Compose-Oberflaeche (Compose Multiplatform) fuer Android und iOS.
// Erzeugt das iOS-Framework "TicketSystemShared", das :core mit exportiert.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "com.ubodigat.ticketsystem.shared"
        compileSdk {
            version = release(37) {
                minorApiLevel = 1
            }
        }
        minSdk = 30
        withHostTest {}
        androidResources { enable = true }
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "TicketSystemShared"
            isStatic = true
            export(project(":core"))
        }
    }

    compilerOptions {
        optIn.addAll(
            "kotlin.time.ExperimentalTime",
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "androidx.compose.ui.ExperimentalComposeUiApi",
            "kotlin.uuid.ExperimentalUuidApi",
        )
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            implementation(libs.jb.compose.runtime)
            implementation(libs.jb.compose.foundation)
            implementation(libs.jb.compose.ui)
            implementation(libs.jb.compose.ui.backhandler)
            implementation(libs.jb.compose.material3)
            implementation(libs.jb.compose.adaptive.navigation.suite)
            implementation(libs.jb.compose.components.resources)
            implementation(libs.jb.compose.ui.tooling.preview)
            implementation(libs.jb.adaptive.navigation3)
            implementation(libs.jb.navigation3.ui)
            implementation(libs.jb.lifecycle.runtime.compose)
            implementation(libs.jb.lifecycle.viewmodel.compose)
            implementation(libs.jb.lifecycle.viewmodel.navigation3)
            implementation(libs.jb.savedstate.compose)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
        }
        androidMain.dependencies {
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.biometric)
            implementation(libs.androidx.camera.core)
            implementation(libs.androidx.camera.camera2)
            implementation(libs.androidx.camera.lifecycle)
            implementation(libs.androidx.camera.view)
            // Gebuendeltes Modell: funktioniert ohne Google-Play-Dienste (Self-Hosting, Geraete ohne GMS).
            implementation(libs.mlkit.barcode.scanning)
            implementation(libs.koin.android)
        }
        matching { it.name.startsWith("ios") }.configureEach {
            languageSettings.optIn("kotlinx.cinterop.ExperimentalForeignApi")
            languageSettings.optIn("kotlinx.cinterop.BetaInteropApi")
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    packageOfResClass = "com.ubodigat.ticketsystem.shared.resources"
    publicResClass = true
}
