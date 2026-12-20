import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReportDeviceTestFailuresTest {
  @Test
  fun failureDetailsAreSanitizedAndParameterValuesOmitted(@TempDir tempDir: File) {
    File(tempDir, "TEST-emulator-37.xml").writeText(
      """
      <?xml version='1.0' encoding='UTF-8' ?>
      <testsuites tests="3" failures="1" errors="1" skipped="1">
        <testsuite name="dev.marzahn.gloriana.ui.SampleDeviceTest">
          <testcase name="passingTest" classname="dev.marzahn.gloriana.ui.SampleDeviceTest" time="0.1" />
          <testcase name="skippedTest" classname="dev.marzahn.gloriana.ui.SampleDeviceTest" time="0.0">
            <skipped />
          </testcase>
          <testcase name="liveResize[0: api_key=sk-secret-value]" classname="dev.marzahn.gloriana.ui.rendering.web.live.AndroidLivePageHeightDeviceTest" time="1.2">
            <failure>androidx.compose.ui.test.ComposeTimeoutException: Condition not met for private chat transcript sk-secret-value
      	at androidx.compose.ui.test.AndroidComposeUiTestEnvironment.waitUntil(AndroidComposeUiTestEnvironment.kt:412)
      	at dev.marzahn.gloriana.ui.rendering.web.live.LiveWebMessageDriver.awaitHeight(LiveWebMessageDriver.kt:142)
      	at dev.marzahn.gloriana.ui.rendering.web.live.AndroidLivePageHeightDeviceTest.liveResize(AndroidLivePageHeightDeviceTest.kt:101)
            </failure>
          </testcase>
          <testcase name="brokenInput(chat=hello secret)" classname="bad class; rm -rf /" time="0.2">
            <error type="java.lang.IllegalStateException">java.lang.IllegalStateException: raw secret payload
      	at java.base/java.lang.Thread.run(Thread.java:1583)
            </error>
          </testcase>
          <testcase name="secretHeaderFallback" classname="dev.marzahn.gloriana.ui.SecurityTest" time="0.1">
            <failure>BearerSecret123: request failed</failure>
          </testcase>
          <testcase name="frameShapedMessageBeforeTrace" classname="dev.marzahn.gloriana.ui.SecurityTest" time="0.1">
            <failure>java.lang.AssertionError: unexpected output
      at dev.marzahn.gloriana.ui.X.y(PrivateChat.kt:7)
      	at dev.marzahn.gloriana.ui.X.z(PrivateChatTab.kt:9)
      trailing message text
      	at org.junit.Assert.fail(Assert.java:89)
      	at dev.marzahn.gloriana.ui.SecurityTest.frameShapedMessageBeforeTrace(SecurityTest.kt:55)
            </failure>
          </testcase>
          <testcase name="frameShapedLineFlushAgainstTrace" classname="dev.marzahn.gloriana.ui.SecurityTest" time="0.1">
            <failure>java.lang.AssertionError: unexpected output
      	at dev.marzahn.gloriana.ui.X.z(FlushFrame.kt:9)
      	at org.junit.Assert.fail(Assert.java:89)
      	at dev.marzahn.gloriana.ui.SecurityTest.frameShapedLineFlushAgainstTrace(SecurityTest.kt:62)
            </failure>
          </testcase>
          <testcase name="frameWithoutExceptionHeader" classname="dev.marzahn.gloriana.ui.SecurityTest" time="0.1">
            <failure>plain message without header
      	at dev.marzahn.gloriana.ui.X.y(PrivateChat.kt:12)
            </failure>
          </testcase>
        </testsuite>
      </testsuites>
      """.trimIndent(),
    )

    val summary = DeviceTestFailureReportParser.parseDirectory(tempDir, Instant.EPOCH)
    val lines = summary.failures.map(SanitizedDeviceTestFailure::format)

    assertEquals(emptyList(), summary.unreadableReportErrors)
    assertEquals(
      listOf(
        "Device test failure: dev.marzahn.gloriana.ui.rendering.web.live.AndroidLivePageHeightDeviceTest#liveResize (androidx.compose.ui.test.ComposeTimeoutException) at LiveWebMessageDriver.kt:142",
        "Device test failure: <invalid-class>#brokenInput (java.lang.IllegalStateException)",
        "Device test failure: dev.marzahn.gloriana.ui.SecurityTest#secretHeaderFallback (UnknownFailure)",
        "Device test failure: dev.marzahn.gloriana.ui.SecurityTest#frameShapedMessageBeforeTrace (java.lang.AssertionError) at SecurityTest.kt:55",
        "Device test failure: dev.marzahn.gloriana.ui.SecurityTest#frameShapedLineFlushAgainstTrace (java.lang.AssertionError) at FlushFrame.kt:9",
        "Device test failure: dev.marzahn.gloriana.ui.SecurityTest#frameWithoutExceptionHeader (UnknownFailure)",
      ),
      lines,
    )
  }

  @Test
  fun missingDirectoryAndMalformedOrDoctypeXmlDoNotThrowOrLeakInput(@TempDir tempDir: File) {
    val missingDir = File(tempDir, "does-not-exist")
    val missingSummary = DeviceTestFailureReportParser.parseDirectory(missingDir, Instant.EPOCH)
    assertEquals(emptyList(), missingSummary.failures)
    assertEquals(emptyList(), missingSummary.unreadableReportErrors)

    val reportsDir = File(tempDir, "reports").apply { mkdirs() }
    File(reportsDir, "TEST-malformed.xml").writeText("<broken secret=\"sk-leaked-token\">private chat line")
    File(reportsDir, "TEST-doctype.xml").writeText(
      """
      <!DOCTYPE foo [<!ENTITY secret "sk-xxe-token">]>
      <testsuites><testsuite><testcase name="a" classname="a.B"><failure>&secret;</failure></testcase></testsuite></testsuites>
      """.trimIndent(),
    )

    val summary = DeviceTestFailureReportParser.parseDirectory(reportsDir, Instant.EPOCH)

    assertEquals(emptyList(), summary.failures)
    assertEquals(2, summary.unreadableReportErrors.size)
    val joined = summary.unreadableReportErrors.joinToString("\n")
    assertFalse(joined.contains("sk-leaked-token"))
    assertFalse(joined.contains("sk-xxe-token"))
    assertFalse(joined.contains("private chat line"))
    assertFalse(joined.contains("<broken"))
  }

  @Test
  fun finalizerWiresToConnectedAndroidDeviceTestPreservesFailureAndReusesConfigurationCache(@TempDir tempDir: File) {
    val projectDir = File(tempDir, "device-test-fixture").apply { mkdirs() }
    File(projectDir, "settings.gradle.kts").writeText("""rootProject.name = "device-test-fixture"""")
    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("gloriana.device-tests")
      }

      val resultsDir = layout.buildDirectory.dir("outputs/androidTest-results/connected/androidMain")
      val mode = providers.gradleProperty("fixtureMode").orElse("pass")

      tasks.register("connectedAndroidDeviceTest") {
        val outDir = resultsDir
        val runMode = mode
        doLast {
          val dir = outDir.get().asFile
          val currentMode = runMode.get()
          if (currentMode != "stale") {
            dir.deleteRecursively()
          }
          when (currentMode) {
            "pass" -> {
              dir.mkdirs()
              dir.resolve("TEST-ci.xml").writeText(
                "<testsuites><testsuite><testcase name=\"ok\" classname=\"dev.marzahn.gloriana.ui.OkTest\"/><testcase name=\"skip\" classname=\"dev.marzahn.gloriana.ui.OkTest\"><skipped/></testcase></testsuite></testsuites>",
              )
            }
            "fail" -> {
              dir.mkdirs()
              dir.resolve("TEST-ci.xml").writeText(
                "<testsuites><testsuite><testcase name=\"taps[param=sk-secret]\" classname=\"dev.marzahn.gloriana.ui.FailTest\"><failure>java.lang.AssertionError: secret chat text\n\tat dev.marzahn.gloriana.ui.FailTest.taps(FailTest.kt:42)</failure></testcase></testsuite></testsuites>",
              )
              throw GradleException("ORIGINAL_DEVICE_TEST_FAILURE")
            }
            "stale" -> {
              throw GradleException("ORIGINAL_STALE_RUN_FAILURE")
            }
            "malformed" -> {
              dir.mkdirs()
              dir.resolve("TEST-ci.xml").writeText("<unclosed token=\"sk-secret-xml\">chat text")
              throw GradleException("ORIGINAL_MALFORMED_RUN_FAILURE")
            }
            "missing" -> {
              throw GradleException("ORIGINAL_MISSING_REPORT_FAILURE")
            }
          }
        }
      }
      """.trimIndent(),
    )

    val firstPass = runFixture(projectDir, "pass").build()
    assertEquals(TaskOutcome.SUCCESS, firstPass.task(":reportDeviceTestFailures")?.outcome)
    assertFalse(firstPass.output.contains("Device test failure:"))
    assertFalse(firstPass.output.contains("Device test report unreadable"))

    val secondPass = runFixture(projectDir, "pass").build()
    assertTrue(secondPass.output.contains("Reusing configuration cache."))
    assertEquals(TaskOutcome.SUCCESS, secondPass.task(":reportDeviceTestFailures")?.outcome)

    val failRun = runFixture(projectDir, "fail").buildAndFail()
    assertEquals(TaskOutcome.FAILED, failRun.task(":connectedAndroidDeviceTest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, failRun.task(":reportDeviceTestFailures")?.outcome)
    assertTrue(failRun.output.contains("ORIGINAL_DEVICE_TEST_FAILURE"))
    assertTrue(
      failRun.output.contains(
        "Device test failure: dev.marzahn.gloriana.ui.FailTest#taps (java.lang.AssertionError) at FailTest.kt:42",
      ),
    )
    assertFalse(failRun.output.contains("sk-secret"))
    assertFalse(failRun.output.contains("secret chat text"))

    val staleRun = runFixture(projectDir, "stale").buildAndFail()
    assertEquals(TaskOutcome.FAILED, staleRun.task(":connectedAndroidDeviceTest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, staleRun.task(":reportDeviceTestFailures")?.outcome)
    assertTrue(staleRun.output.contains("ORIGINAL_STALE_RUN_FAILURE"))
    assertFalse(staleRun.output.contains("Device test failure:"))
    assertFalse(staleRun.output.contains("Device test report unreadable"))

    val malformedRun = runFixture(projectDir, "malformed").buildAndFail()
    assertEquals(TaskOutcome.FAILED, malformedRun.task(":connectedAndroidDeviceTest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, malformedRun.task(":reportDeviceTestFailures")?.outcome)
    assertTrue(malformedRun.output.contains("ORIGINAL_MALFORMED_RUN_FAILURE"))
    assertTrue(malformedRun.output.contains("Device test report unreadable (SAXParseException)"))
    assertFalse(malformedRun.output.contains("sk-secret-xml"))
    assertFalse(malformedRun.output.contains("chat text"))
    assertFalse(malformedRun.output.contains("[Fatal Error]"))

    val missingRun = runFixture(projectDir, "missing").buildAndFail()
    assertEquals(TaskOutcome.FAILED, missingRun.task(":connectedAndroidDeviceTest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, missingRun.task(":reportDeviceTestFailures")?.outcome)
    assertTrue(missingRun.output.contains("ORIGINAL_MISSING_REPORT_FAILURE"))
    assertFalse(missingRun.output.contains("Device test failure:"))
    assertFalse(missingRun.output.contains("Device test report unreadable"))
  }

  private fun runFixture(projectDir: File, mode: String): GradleRunner =
    GradleRunner.create()
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withArguments("connectedAndroidDeviceTest", "-PfixtureMode=$mode", "--configuration-cache")
}
