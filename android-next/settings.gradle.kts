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
rootProject.name = "RDBScannerNext"
include(":app")
include(":core:common", ":core:ui", ":core:database")
include(":feature:camera", ":feature:scanner", ":feature:enhance", ":feature:pdf", ":feature:ocr")
