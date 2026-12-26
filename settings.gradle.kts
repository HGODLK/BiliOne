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

rootProject.name = "Biliss"
include(":core:bili")
include(":core:motion")
include(":core:settings")
include(":core:player")
include(":core:design")
include(":core:danmaku")
include(":core:navigation")
include(":core:playerui")
include(":feature:home")
include(":feature:video")
include(":feature:comment")
include(":feature:dynamic")
include(":feature:account")
include(":feature:live")
include(":feature:bangumi")
include(":feature:settings")
include(":core:offline")
include(":feature:offline")
include(":feature:article")
include(":feature:library")
include(":feature:space")
include(":feature:search")
include(":feature:controller")
include(":app")
