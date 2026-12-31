pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ticket-system"
// :core  = Geschaeftslogik ohne UI (Modelle, API, Sitzung, Repositories, Plattform-Schnittstellen)
// :shared = gemeinsame Compose-Oberflaeche, erzeugt das iOS-Framework TicketSystemShared
// :app    = Android-Huelle
include(":app", ":core", ":shared")
