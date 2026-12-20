import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

val runMarkerFile = layout.buildDirectory.file("tmp/reportDeviceTestFailures/run-start.marker")

val reportDeviceTestFailures = tasks.register<ReportDeviceTestFailuresTask>("reportDeviceTestFailures") {
  resultsDir.set(layout.buildDirectory.dir("outputs/androidTest-results/connected/androidMain"))
  runStartMarker.set(runMarkerFile)
}

tasks.matching { it.name == "connectedAndroidDeviceTest" }.configureEach {
  doFirst(RecordDeviceTestRunStartAction(runMarkerFile))
  finalizedBy(reportDeviceTestFailures)
}

pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
  extensions.getByType<KotlinMultiplatformExtension>().targets
    .withType<KotlinMultiplatformAndroidLibraryTarget>()
    .configureEach {
      withDeviceTest {
        instrumentationRunner = ANDROID_TEST_RUNNER
        instrumentationRunnerArguments["timeout_msec"] = ANDROID_DEVICE_TEST_TIMEOUT_MSEC
      }
    }
}
