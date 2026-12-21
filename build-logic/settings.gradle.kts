rootProject.name = "build-logic"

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
    gradlePluginPortal()
    exclusiveContent {
      forRepository {
        maven("https://jitpack.io")
      }
      filter {
        includeGroup("com.github.dev-marzahn.conventions")
      }
    }
  }
  versionCatalogs {
    create("libs") {
      from(files("../gradle/libs.versions.toml"))
    }
    create("conventions") {
      val catalog = "com.github.dev-marzahn.conventions:catalog:101.0.1"
      from(catalog)
      library("shared-plugins", "com.github.dev-marzahn.conventions", "plugins").version(catalog.substringAfterLast(':'))
      plugin("kotlin-allopen", "org.jetbrains.kotlin.plugin.allopen").versionRef("kotlin")
    }
  }
}
