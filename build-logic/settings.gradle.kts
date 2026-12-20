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
    maven("https://jitpack.io") {
      content { includeGroup("com.github.dev-marzahn.conventions") }
    }
  }
  versionCatalogs {
    create("libs") {
      from(files("../gradle/libs.versions.toml"))
    }
    create("conventions") {
      val conventionsVersion = "100.1.0"
      from("com.github.dev-marzahn.conventions:catalog:$conventionsVersion")
      library("shared-plugins", "com.github.dev-marzahn.conventions", "plugins").version(conventionsVersion)
      plugin("kotlin-allopen", "org.jetbrains.kotlin.plugin.allopen").versionRef("kotlin")
    }
  }
}
