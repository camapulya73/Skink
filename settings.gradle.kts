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
        // GeckoView is NOT on Maven Central, it lives in Mozilla's own repository
        maven("https://maven.mozilla.org/maven2/")
    }
}
rootProject.name = "Skink"
include(":app")
