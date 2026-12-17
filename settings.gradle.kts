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

// PocoyiTUBE (YouTube general) en Kotlin nativo desde la 0.2.0.
// El proyecto Flutter de la 0.1.0 quedó descartado por Linejaque
// (2026-12-17: no reproducía y Shorts feo); sus archivos viejos en
// el repo son inertes, este build solo compila :app de la raíz.
rootProject.name = "PocoyiTUBE"
include(":app")
