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

rootProject.name = "cybr-remote"

include(
    ":core:model",
    ":core:network",
    ":core:data",
    ":core:design",
    ":feature:home",
    ":feature:chat",
    ":feature:files",
    ":feature:terminal",
    ":feature:settings",
    ":feature:media",
    ":app",
)
