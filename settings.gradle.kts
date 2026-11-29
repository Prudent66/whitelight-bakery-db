pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "whitelight-bakery"

// Android app (existing files stay in app/); available to all six bakery roles.
include(":androidApp")
project(":androidApp").projectDir = file("app")

// Owner-only Compose Desktop dashboard, packaged as a Windows .exe.
include(":desktopApp")

// Platform-neutral models + Supabase REST repository used by both apps.
include(":shared")
