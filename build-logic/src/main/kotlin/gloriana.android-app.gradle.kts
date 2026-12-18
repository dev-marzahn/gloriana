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
  dependenciesInfo {
    includeInApk = false
    includeInBundle = false
  }
  testOptions {
    execution = "ANDROIDX_TEST_ORCHESTRATOR"
  }
  val releaseSigningConfig = ReleaseSigning.from(providers, isolated.rootProject.projectDirectory.asFile)?.let {
    signingConfigs.create("release") {
      storeFile = it.storeFile
      storePassword = it.storePassword
      keyAlias = it.keyAlias
      keyPassword = it.keyPassword
    }
  }
  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      vcsInfo.include = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
      signingConfig = releaseSigningConfig
    }
  }
  compileOptions {
    sourceCompatibility = JvmLevel.java
    targetCompatibility = JvmLevel.java
  }
  lint {
    failOnWarningsInShippedCode()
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

tasks.named { it == "testDebugUnitTest" }.configureEach {
  (this as Test).useJUnitPlatform {
    excludeTags(TestTiers.HEAVY_TAG, TestTiers.JCEF_LIVE_TAG)
  }
}

private val androidFastTest = tasks.register(TestTiers.FAST_TEST_TASK) {
  group = "verification"
  description = "Runs the fast-tier Android unit tests."
  dependsOn("testDebugUnitTest")
}

registerFastCheckTask(
  fastTest = androidFastTest,
  extraDeps = listOf("lint", "compileDebugKotlin", "compileReleaseKotlin"),
)
