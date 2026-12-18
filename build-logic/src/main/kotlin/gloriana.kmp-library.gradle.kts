import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
  id("org.jetbrains.kotlin.multiplatform")
  id("com.android.kotlin.multiplatform.library")
  id("com.android.lint")
}

private val sdk = androidSdk

lint {
  failOnWarningsInShippedCode()
}

tasks.named { it.startsWith("lint") && ("Jvm" in it || "AndroidDeviceTest" in it) }.configureEach {
  enabled = false
}

kotlin {
  @OptIn(ExperimentalKotlinGradlePluginApi::class)
  applyDefaultHierarchyTemplate {
    common {
      group("jvmShared") {
        withJvm()
        withCompilations { it.target.platformType == KotlinPlatformType.androidJvm }
      }
    }
  }

  jvm {
    compilerOptions {
      compileAgainstJvmLevel()
    }
  }

  android {
    compileSdk = sdk.compile
    minSdk = sdk.min
    if (project.file("src/androidDeviceTest").exists()) {
      withDeviceTest {
        instrumentationRunner = ANDROID_TEST_RUNNER
      }
    }
    compilerOptions {
      targetJvmLevel()
    }
  }

  compilerOptions {
    failOnWarnings()
  }
}

private val jvmTest = kotlin.sourceSets.named("jvmTest").get()
runTestsOnJUnitPlatform(
  configurations.named(jvmTest.implementationConfigurationName),
  configurations.named(jvmTest.runtimeOnlyConfigurationName),
)

private val jvmTestCompilation = kotlin.jvm().compilations.named("test")
registerTieredTests(
  sourceClassesDirs = jvmTestCompilation.map { it.output.classesDirs },
  sourceClasspath = listOf(
    jvmTestCompilation.map { it.output.allOutputs },
    jvmTestCompilation.map { it.runtimeDependencyFiles },
  ),
  extraFastCheckDeps = listOf(
    tasks.named("lint"),
    tasks.named("compileAndroidMain"),
    tasks.named("compileKotlinJvm"),
  ),
)
