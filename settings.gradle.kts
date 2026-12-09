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
rootProject.name = "FaouziTV"
include(":app")
// Version téléphone (+ télécommande de la Fire TV) : réutilise data/ et util/ de l'app TV sans les modifier
include(":phone")
