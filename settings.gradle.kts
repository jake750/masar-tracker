pluginManagement {
    includeBuild("build-logic")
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
rootProject.name = "Masar"

include(":core:model")
include(":core:tracking")
include(":core:designsystem")
include(":core:data")
include(":core:map")
include(":feature:record")
include(":feature:activities")
include(":feature:progress")
include(":feature:challenges")
include(":feature:settings")
include(":feature:onboarding")
include(":app")
include(":wear")
