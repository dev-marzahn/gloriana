rootProject.name = "gloriana"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
  includeBuild("build-logic")
  repositories {
    exclusiveContent {
      forRepository {
        maven(
          if (providers.gradleProperty("conventionsRepo").orNull == "jitpack") {
            "https://jitpack.io"
          } else {
            "https://dev-marzahn.github.io/conventions/maven"
          },
        )
      }
      filter {
        includeGroup("com.github.dev-marzahn.conventions")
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
  resolutionStrategy {
    eachPlugin {
      if (requested.id.namespace == "conventions") {
        useModule("com.github.dev-marzahn.conventions:plugins:107.0.0")
      }
    }
  }
}

dependencyResolutionManagement {
  repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
  repositories {
    google {
      mavenContent {
        includeGroupAndSubgroups("androidx")
        includeGroupAndSubgroups("com.android")
        includeGroupAndSubgroups("com.google")
      }
    }
    mavenCentral()
    exclusiveContent {
      forRepository {
        maven(
          if (providers.gradleProperty("conventionsRepo").orNull == "jitpack") {
            "https://jitpack.io"
          } else {
            "https://dev-marzahn.github.io/conventions/maven"
          },
        )
      }
      filter {
        includeGroup("com.github.dev-marzahn.conventions")
      }
    }
  }
  versionCatalogs {
    create("conventions") {
      from("com.github.dev-marzahn.conventions:catalog:107.0.0")
      followSharedVersions()
    }
  }
}

fun VersionCatalogBuilder.followSharedVersions() {
  library("kotlin-test-junit5", "org.jetbrains.kotlin", "kotlin-test-junit5").versionRef("kotlin")
  library("kotlinx-serialization-core", "org.jetbrains.kotlinx", "kotlinx-serialization-core")
    .versionRef("kotlinx-serialization")
  library("ktor-server-core", "io.ktor", "ktor-server-core").versionRef("ktor")
  library("ktor-server-cio", "io.ktor", "ktor-server-cio").versionRef("ktor")
  library("ktor-server-test-host", "io.ktor", "ktor-server-test-host").versionRef("ktor")
  library("tink", "com.google.crypto.tink", "tink").versionRef("tink")
  library("compose-ui-test-junit4", "org.jetbrains.compose.ui", "ui-test-junit4").versionRef("compose-multiplatform")
  library("jetbrains-lifecycle-viewmodel-savedstate", "org.jetbrains.androidx.lifecycle", "lifecycle-viewmodel-savedstate")
    .versionRef("jetbrains-lifecycle")
  library("koin-test", "io.insert-koin", "koin-test").versionRef("koin")
  library("detekt-api", "dev.detekt", "detekt-api").versionRef("detekt")
  library("detekt-test", "dev.detekt", "detekt-test").versionRef("detekt")
}

include(":sharedLogic")
include(":sharedUI")
include(":logicTesting")
include(":androidApp")
include(":smoke-test")
include(":desktopApp")
include(":stubHost")
include(":detektRules")
