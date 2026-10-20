pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("""com\.android.*""")
                includeGroupByRegex("""com\.google.*""")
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
        google {
            content {
                includeGroupByRegex("""com\.android.*""")
                includeGroupByRegex("""com\.google.*""")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "thelpy"

// Modules: SPEC §2.1; allowed dependencies: docs/agent/MODULES.md.
include(":app")

include(":core:model")
include(":core:common")
include(":core:designsystem")
include(":core:network")
include(":core:database")
include(":core:datastore")
include(":core:sensors")
include(":core:sensing")
include(":core:data")
include(":core:notifications")
include(":core:testing-jvm")
include(":core:testing")

include(":feature:onboarding")
include(":feature:today")
include(":feature:rating")
include(":feature:moments")
include(":feature:tasks")
include(":feature:notes")
include(":feature:help")
include(":feature:settings")

// `:wear` (Wear OS app, package pl.thelpy.wear) is reserved for the team and not built by the agent.
// Uncomment once the team adds the module (applicationId and signing requirements: BLOCKERS.md B-002).
// include(":wear")
