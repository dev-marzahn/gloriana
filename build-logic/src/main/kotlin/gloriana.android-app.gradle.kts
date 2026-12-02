plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.plugin.compose")
}

private val sdk = androidSdk

android {
  compileSdk = sdk.compile

  defaultConfig {
    minSdk = sdk.min
    targetSdk = sdk.target
    testInstrumentationRunner = ANDROID_TEST_RUNNER
    testInstrumentationRunnerArguments["clearPackageData"] = "true"
  }
  testOptions {
    execution = "ANDROIDX_TEST_ORCHESTRATOR"
  }
  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
    }
  }
  compileOptions {
    sourceCompatibility = JvmLevel.java
    targetCompatibility = JvmLevel.java
  }
  lint {
    failOnWarnings()
  }
}

kotlin {
  compilerOptions {
    targetJvmLevel()
    failOnWarnings()
  }
}

dependencies {
  "androidTestUtil"(catalog.library("androidx-test-orchestrator"))
  "androidTestUtil"(catalog.library("androidx-test-services"))
}

runTestsOnJUnitPlatform(configurations.testImplementation, configurations.testRuntimeOnly)
