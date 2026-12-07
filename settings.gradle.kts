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
rootProject.name = "OniDocs"
include(":app")

// chromekit (git submodule at chromekit/): shared tokens, checker, fonts, and HUD.
include(":chromekit")
project(":chromekit").projectDir = file("chromekit/android")
