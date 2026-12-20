pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "kb-roulette-lab"

// Núcleo en Kotlin puro (sin APIs de Android): reutilizable por Android y por la futura app de Windows.
include(
    ":core-math",
    ":core-roulette",
    ":core-statistics",
    ":core-simulation",
    ":core-strategies",
    ":core-data",
    ":core-import-export",
)

// El módulo :android-app se incorpora en la Fase 2 (paños). Ver docs/SEGUIMIENTO.md.
