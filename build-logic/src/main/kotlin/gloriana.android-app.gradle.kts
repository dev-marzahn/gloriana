import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.gradle.internal.tasks.AndroidTestTask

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
    buildTypes {
      release {
        vcsInfo.include = false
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
  val deviceTestTaskName = "connectedDebugAndroidTest"
  configureDeviceTestFailureReport(
    taskName = deviceTestTaskName,
    resultsDir = provider { tasks.getByName(deviceTestTaskName) as AndroidTestTask }.flatMap { it.resultsDir },
  )
  configureDeviceTestWatchdog(
    taskName = deviceTestTaskName,
    targetPackages = debugTargetPackages,
    adbExecutable = androidComponents.sdkComponents.adb.map { it.asFile.absolutePath },
  )

  dependencies {
    "androidTestUtil"(catalog.library("androidx-test-orchestrator"))
    "androidTestUtil"(catalog.library("androidx-test-services"))
  }
}
