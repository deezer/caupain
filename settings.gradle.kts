@file:Suppress("UnstableApiUsage")

rootProject.name = "caupain"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

include(":core")
include(":cli")
include(":cli-config")
include(":github-action")
include(":gradle-plugin")
include(":tools")
