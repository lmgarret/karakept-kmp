rootProject.name = "Karakept"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        // The foojay resolver is published only to the Plugin Portal. Without this, Gradle asks
        // Maven Central for it first, and an error from Central (it rate-limits CI runners with
        // HTTP 429) fails the build instead of falling through to the Portal.
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter {
                includeGroup("org.gradle.toolchains")
                includeGroup("org.gradle.toolchains.foojay-resolver-convention")
            }
        }
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    // Auto-provisions JVMs (including JetBrains Runtime) when a toolchain requests them.
    // Required for `hotRunDesktop` which needs JBR 21 for the hot-reload DCEVM agent.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(":composeApp")
include(":androidApp")
include(":api-client")
include(":core:model")
include(":core:data")
include(":core:testing")
include(":core:ui")
include(":feature:reader")
