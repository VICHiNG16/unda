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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "undertone"

include(
    ":app",
    ":core:model",
    ":core:domain",
    ":core:testing",
    ":core:data",
    ":core:detection",
    ":core:player",
    ":core:ui",
    ":feature:onboarding",
    ":feature:feed",
    ":feature:chat",
    ":feature:friends",
    ":feature:profile",
    ":feature:settings",
    ":feature:detectionlab",
)
