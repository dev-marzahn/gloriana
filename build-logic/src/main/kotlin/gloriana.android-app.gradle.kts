import com.android.build.api.dsl.ApplicationExtension

pluginManager.withPlugin("com.android.application") {
  extensions.configure<ApplicationExtension> {
    defaultConfig {
      testInstrumentationRunner = ANDROID_TEST_RUNNER
      testInstrumentationRunnerArguments["clearPackageData"] = "true"
      testInstrumentationRunnerArguments["timeout_msec"] = ANDROID_DEVICE_TEST_TIMEOUT_MSEC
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
        vcsInfo.include = false
        signingConfig = releaseSigningConfig
      }
    }
  }

  dependencies {
    "androidTestUtil"(catalog.library("androidx-test-orchestrator"))
    "androidTestUtil"(catalog.library("androidx-test-services"))
  }
}
