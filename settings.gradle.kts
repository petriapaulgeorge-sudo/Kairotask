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

rootProject.name = "Kairotask"

include(":app")
include(":core:model")
include(":core:security")
include(":core:database")
include(":core:billing")
include(":core:engine")
include(":core:map")
include(":core:sync")
include(":core:ui")
include(":feature:onboarding")
include(":feature:dashboard")
include(":feature:calendar")
include(":feature:map")
include(":feature:system")
include(":feature:stats")
include(":feature:birthdays")
include(":wear")
