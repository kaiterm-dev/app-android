@file:Suppress("UnstableApiUsage")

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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "KaiTerm"
val sharedRoot = providers.gradleProperty("kaiterm.shared.path").orNull?.let(::file) ?: file("../shared-library")
include(":KaiTerm")
include(":shared")
include(":native:ssh2")
project(":shared").projectDir = sharedRoot.resolve("shared")
project(":native").projectDir = sharedRoot.resolve("native")
project(":native:ssh2").projectDir = sharedRoot.resolve("native/ssh2")
