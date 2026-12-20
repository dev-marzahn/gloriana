import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

val runMarkerFile = layout.buildDirectory.file("tmp/reportDeviceTestFailures/run-start.marker")
val deviceTestTargetPackages = objects.listProperty<String>().convention(emptyList())
val deviceTestAdbExecutable = objects.property<String>()

val reportDeviceTestFailures = tasks.register<ReportDeviceTestFailuresTask>("reportDeviceTestFailures") {
  resultsDir.set(layout.buildDirectory.dir("outputs/androidTest-results/connected/androidMain"))
  runStartMarker.set(runMarkerFile)
}

tasks.matching { it.name == "connectedAndroidDeviceTest" }.configureEach {
  doFirst(RecordDeviceTestRunStartAction(runMarkerFile))
  finalizedBy(reportDeviceTestFailures)
}

configureDeviceTestWatchdog(
  taskName = "connectedAndroidDeviceTest",
  targetPackages = deviceTestTargetPackages,
  adbExecutable = deviceTestAdbExecutable,
)

pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
  val androidComponents = extensions.getByType<KotlinMultiplatformAndroidComponentsExtension>()
  deviceTestAdbExecutable.set(androidComponents.sdkComponents.adb.map { it.asFile.absolutePath })
  androidComponents.onVariants { variant ->
    val testAppIds = variant.deviceTests.values.map { it.applicationId }
    if (testAppIds.isNotEmpty()) {
      deviceTestTargetPackages.set(
        provider { testAppIds.mapNotNull { it.orNull?.takeIf(String::isNotBlank) }.distinct() },
      )
    }
  }

  extensions.getByType<KotlinMultiplatformExtension>().targets
    .withType<KotlinMultiplatformAndroidLibraryTarget>()
    .configureEach {
      withDeviceTest {
        instrumentationRunner = ANDROID_TEST_RUNNER
        instrumentationRunnerArguments["timeout_msec"] = ANDROID_DEVICE_TEST_TIMEOUT_MSEC
      }
    }
}
