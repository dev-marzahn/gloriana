import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.tasks.testing.Test

plugins {
  id("conventions.kmp-library")
  alias(conventions.plugins.kotlin.serialization)
  id("gloriana.device-tests")
  id("gloriana.compose")
  id("gloriana.koin")
  id("gloriana.detekt")
  id("gloriana.test-jvm")
  id("gloriana.jcef")
}

compose.resources {
  packageOfResClass = "dev.marzahn.gloriana.ui.resources"
  publicResClass = true
}

kotlin {
  android {
    namespace = "dev.marzahn.gloriana.ui"
    androidResources {
      enable = true
    }
  }

  sourceSets {
    commonMain.dependencies {
      api(projects.sharedLogic)
      implementation(conventions.kotlinx.coroutines.core)
      implementation(conventions.kotlinx.serialization.core)
      implementation(conventions.compose.runtime)
      implementation(conventions.compose.foundation)
      implementation(conventions.compose.ui)
      implementation(conventions.compose.components.resources)
      implementation(conventions.compose.material3)
      implementation(conventions.jetbrains.navigation3.ui)
      implementation(conventions.jetbrains.lifecycle.viewmodel.compose)
      implementation(conventions.jetbrains.lifecycle.runtime.compose)
      implementation(conventions.jetbrains.lifecycle.viewmodel.navigation3)
      implementation(conventions.koin.compose)
      implementation(conventions.koin.compose.viewmodel)
      implementation(conventions.koin.compose.navigation3)
      implementation(libs.jetbrains.markdown)
      implementation(libs.ksoup)
      implementation(conventions.coil.compose)
      implementation(libs.androidx.paging.compose)
    }
    androidMain.dependencies {
      implementation(conventions.androidx.activity.compose)
      implementation(libs.androidx.webkit)
    }
    jvmMain.dependencies {
      implementation(conventions.kotlinx.serialization.json)
    }
    jvmTest.dependencies {
      implementation(projects.logicTesting)
      implementation(libs.kotest.property)
      implementation(conventions.kotlinx.coroutines.test)
      implementation(compose.desktop.currentOs)
      implementation(conventions.compose.ui.test)
      implementation(conventions.kotlinx.coroutines.swing)
    }
    getByName("androidDeviceTest").dependencies {
      implementation(conventions.kotlin.test)
      implementation(conventions.androidx.test.runner)
      implementation(conventions.androidx.test.ext.junit)
      implementation(libs.androidx.test.espresso.core)
      implementation(conventions.compose.ui.test.junit4)
      implementation(conventions.kotlinx.serialization.json)
    }
  }
}

val catalogLibraries = extensions
  .getByType<VersionCatalogsExtension>()
  .flatMap { it.libraryAliases }
  .map { it.replace('.', '-') }
  .distinct()
  .sorted()
  .joinToString(",")

tasks.named<Test>("jvmTest") {
  systemProperty("gloriana.catalogLibraries", catalogLibraries)
}
