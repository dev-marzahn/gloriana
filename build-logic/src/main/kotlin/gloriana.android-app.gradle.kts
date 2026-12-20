import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension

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

  val androidComponents = extensions.getByType<ApplicationAndroidComponentsExtension>()
  val debugTargetPackages = objects.listProperty<String>().convention(emptyList())
  androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) { variant ->
    val appId = variant.applicationId
    val testAppId = variant.androidTest?.applicationId
    if (testAppId != null) {
      debugTargetPackages.set(
        appId.zip(testAppId) { app, test -> listOf(app, test).filter(String::isNotBlank).distinct() },
      )
    } else {
      debugTargetPackages.set(appId.map { listOf(it).filter(String::isNotBlank) })
    }
  }
  configureDeviceTestWatchdog(
    taskName = "connectedDebugAndroidTest",
    targetPackages = debugTargetPackages,
    adbExecutable = androidComponents.sdkComponents.adb.map { it.asFile.absolutePath },
  )

  dependencies {
    "androidTestUtil"(catalog.library("androidx-test-orchestrator"))
    "androidTestUtil"(catalog.library("androidx-test-services"))
  }
}
