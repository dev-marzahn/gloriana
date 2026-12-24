import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.io.TempDir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeviceTestWatchdogTest {
  private class FakeWatchdogScheduler : WatchdogScheduler {
    private val actions = mutableListOf<() -> Unit>()
    val cancelledCount = AtomicInteger(0)
    val interruptRequested = AtomicBoolean(false)

    override fun schedule(delaySeconds: Long, action: () -> Unit): ScheduledHandle {
      actions += action
      return object : ScheduledHandle {
        override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
          cancelledCount.incrementAndGet()
          if (mayInterruptIfRunning) {
            interruptRequested.set(true)
          }
          return true
        }
      }
    }

    fun triggerNext() {
      actions.removeFirst().invoke()
    }
  }

  @Test
  fun parserDropsPrivateTextCustomHeadersAndUnknownLinesAcrossAllDumpSources() {
    val logcatParser = LogcatTailParser(maxLines = 20)
    listOf(
      "12-20 12:38:21.417  3766  3783 I TestRunner: started: liveResize(dev.marzahn.gloriana.ui.SampleTest)",
      "12-20 12:38:21.418  3766  3783 E TestRunner: java.lang.AssertionError: expected:<private chat text>",
      "12-20 12:38:21.419  3766  3783 E TestRunner: Caused by: java.lang.IllegalStateException: X-Custom=secret-hdr",
      "12-20 12:38:21.420  3766  3783 E TestRunner: at dev.marzahn.gloriana.ui.SampleTest.liveResize(SampleTest.kt:42)",
      "12-20 12:38:21.421  3766  3783 D GlorianaChat: User said: private roleplay message",
      """12-20 12:38:21.422  3766  3783 I chromium: [INFO:CONSOLE(1)] "private chat text"""",
      "12-20 12:38:21.423  1438  3242 I ActivityManager: Start proc 3766:dev.marzahn.gloriana.ui.test/u0a76 for instrumentation dev.marzahn.gloriana.ui.test/androidx.test.runner.AndroidJUnitRunner",
      "12-20 12:38:21.424  3766  3783 W cr_WebView: load stalled with Bearer secret-token-99",
      "12-20 12:38:21.425  1438  1465 I PackageManager.DexOptimizer: Running dexopt on dev.marzahn.gloriana.ui.test",
    ).forEach(logcatParser::accept)

    val logcatOutput = logcatParser.lines().joinToString("\n")
    assertTrue(logcatOutput.contains("TestRunner: started: liveResize(dev.marzahn.gloriana.ui.SampleTest)"))
    assertTrue(logcatOutput.contains("TestRunner: java.lang.AssertionError"))
    assertTrue(logcatOutput.contains("TestRunner: Caused by: java.lang.IllegalStateException"))
    assertTrue(logcatOutput.contains("TestRunner: at dev.marzahn.gloriana.ui.SampleTest.liveResize(SampleTest.kt:42)"))
    assertTrue(logcatOutput.contains("ActivityManager: Start proc 3766:dev.marzahn.gloriana.ui.test"))
    assertTrue(logcatOutput.contains("PackageManager.DexOptimizer: Running dexopt on dev.marzahn.gloriana.ui.test"))
    assertFalse(logcatOutput.contains("private chat text"))
    assertFalse(logcatOutput.contains("X-Custom"))
    assertFalse(logcatOutput.contains("secret-hdr"))
    assertFalse(logcatOutput.contains("private roleplay message"))
    assertFalse(logcatOutput.contains("secret-token-99"))
    assertFalse(logcatOutput.contains("CONSOLE"))

    val processesParser = ActivityProcessesParser(listOf("dev.marzahn.gloriana.ui"))
    listOf(
      "  *APP* UID 10071 ProcessRecord{84396e1 2864:com.google.android.youtube/u0a71}",
      "    curProcState=5",
      "  *APP* UID 10076 ProcessRecord{1234567 3766:dev.marzahn.gloriana.ui.test/u0a76}",
      "    curProcState=0 repProcState=0 notResponding=true",
      "    instr=ActiveInstrumentation{22deea {dev.marzahn.gloriana.ui.test/androidx.test.runner.AndroidJUnitRunner} 1 procs}",
      "    unknownSecretLine=Bearer top-secret-value",
      "  Active Instrumentation:",
      "    Instrumentation #0: ActiveInstrumentation{abc dev.marzahn.gloriana.ui.test/androidx.test.runner.AndroidJUnitRunner}",
      "      mArguments=Bundle[{X-Custom=private-value, api_key=sk-1234567890}]",
      "      mTargetProcesses=[dev.marzahn.gloriana.ui.test]",
      "      arbitraryIndentedText=private chat message",
    ).forEach(processesParser::accept)

    val processesOutput = processesParser.lines().joinToString("\n")
    assertTrue(processesOutput.contains("process=dev.marzahn.gloriana.ui.test pid=3766"))
    assertTrue(processesOutput.contains("curProcState=0 repProcState=0 notResponding=true"))
    assertTrue(processesOutput.contains("instr=dev.marzahn.gloriana.ui.test/androidx.test.runner.AndroidJUnitRunner procs=1"))
    assertTrue(processesOutput.contains("Active Instrumentation:"))
    assertTrue(processesOutput.contains("Instrumentation #0: dev.marzahn.gloriana.ui.test/androidx.test.runner.AndroidJUnitRunner"))
    assertTrue(processesOutput.contains("targets=[dev.marzahn.gloriana.ui.test]"))
    assertFalse(processesOutput.contains("youtube"))
    assertFalse(processesOutput.contains("X-Custom"))
    assertFalse(processesOutput.contains("private-value"))
    assertFalse(processesOutput.contains("sk-1234567890"))
    assertFalse(processesOutput.contains("top-secret-value"))
    assertFalse(processesOutput.contains("private chat message"))

    val activityParser = ActivityStateParser()
    listOf(
      "Display #0 (activities from top to bottom):",
      "  Run #0: ActivityRecord{abc u0 dev.marzahn.gloriana.ui.test/androidx.activity.ComponentActivity t184}",
      "  mResumedActivity: ActivityRecord{abc u0 dev.marzahn.gloriana.ui.test/androidx.activity.ComponentActivity t184}",
      "  Intent { act=MAIN extras=Bundle[{X-Custom=secret-payload}] }",
      "  state=RESUMED",
    ).forEach(activityParser::accept)

    val activityOutput = activityParser.lines().joinToString("\n")
    assertTrue(activityOutput.contains("Display #0"))
    assertTrue(activityOutput.contains("mResumedActivity: dev.marzahn.gloriana.ui.test/androidx.activity.ComponentActivity t184"))
    assertTrue(activityOutput.contains("state=RESUMED"))
    assertFalse(activityOutput.contains("secret-payload"))
    assertFalse(activityOutput.contains("Intent"))

    val anrParser = AnrTraceParser()
    listOf(
      "----- pid 3766 at 2026-12-20 12:38:21 -----",
      "Cmd line: dev.marzahn.gloriana.ui.test",
      "DALVIK THREADS (2):",
      """"main" prio=5 tid=1 Waiting""",
      "  | state=S schedstat=( 0 0 0 )",
      "  at java.lang.Object.wait(Native Method)",
      "  arbitrary secret note: private chat text",
    ).forEach(anrParser::accept)

    val anrOutput = anrParser.lines().joinToString("\n")
    assertTrue(anrOutput.contains("Cmd line: dev.marzahn.gloriana.ui.test"))
    assertTrue(anrOutput.contains(""""main" tid=1 Waiting"""))
    assertTrue(anrOutput.contains("at java.lang.Object.wait(Native Method)"))
    assertFalse(anrOutput.contains("private chat text"))
  }

  @Test
  fun logcatTailParserKeepsStalledTestAfterLargeUnrelatedPrefix() {
    val parser = LogcatTailParser(maxLines = 5)
    val unrelatedLine = "12-20 12:00:00.000  1000  1000 D NoiseTag: " + "x".repeat(200)
    repeat(12_000) {
      parser.accept(unrelatedLine)
    }
    parser.accept("12-20 12:38:21.417  3766  3783 I TestRunner: started: stalledTest(dev.marzahn.gloriana.ui.StalledTest)")

    val result = parser.lines()
    assertEquals(1, result.size)
    assertTrue(result.single().contains("TestRunner: started: stalledTest(dev.marzahn.gloriana.ui.StalledTest)"))
  }

  @Test
  fun multipleOnlineDevicesWithoutSerialFailsClosedWithAmbiguityDiagnostic() {
    val recordedCommands = mutableListOf<List<String>>()
    val runner = DeviceCommandRunner { command, _, onLine ->
      recordedCommands += command
      onLine("List of devices attached")
      onLine("emulator-5554 device model:a")
      onLine("emulator-5556 device model:b")
      CommandOutcome.Completed(0)
    }

    val emitted = mutableListOf<String>()
    val collector = DeviceTestDiagnosticsCollector(
      runner = runner,
      adbExecutable = "/fake/adb",
      preferredSerial = null,
      targetPackages = listOf("dev.marzahn.gloriana.ui.test"),
    )
    val stopped = collector.collectAndStopTargets(
      taskPath = ":sharedUI:connectedAndroidDeviceTest",
      timeoutSeconds = 600L,
      emit = emitted::add,
    )

    val output = emitted.joinToString("\n")
    assertFalse(stopped)
    assertEquals(1, recordedCommands.size)
    assertTrue(output.contains("multiple online devices (emulator-5554, emulator-5556) with ANDROID_SERIAL unset"))
  }

  @Test
  fun preferredSerialSelectsMatchingDeviceAmongMultipleOnlineDevices() {
    val recordedCommands = mutableListOf<List<String>>()
    val runner = DeviceCommandRunner { command, _, onLine ->
      recordedCommands += command
      if (command.endsWith("devices", "-l")) {
        onLine("List of devices attached")
        onLine("emulator-5554 device model:a")
        onLine("emulator-5556 device model:b")
      }
      CommandOutcome.Completed(0)
    }

    val collector = DeviceTestDiagnosticsCollector(
      runner = runner,
      adbExecutable = "/fake/adb",
      preferredSerial = "emulator-5556",
      targetPackages = listOf("dev.marzahn.gloriana.ui.test"),
    )
    val stopped = collector.collectAndStopTargets(
      taskPath = ":sharedUI:connectedAndroidDeviceTest",
      timeoutSeconds = 600L,
      emit = {},
    )

    assertTrue(stopped)
    assertTrue(
      recordedCommands.any { it == listOf("/fake/adb", "-s", "emulator-5556", "shell", "am force-stop dev.marzahn.gloriana.ui.test") },
    )
    assertFalse(recordedCommands.any { it.contains("emulator-5554") })
  }

  @Test
  fun collectorEmitsEachSectionImmediatelyAndEnforcesSingleDeadlineWithFakeClock() {
    val nowMs = AtomicLong(0L)
    val clock = MonotonicClock { nowMs.get() }
    val emitted = mutableListOf<String>()
    val emittedAtDumpsysStart = AtomicInteger(0)
    val recordedTimeouts = mutableListOf<Long>()

    val runner = DeviceCommandRunner { command, timeoutMs, onLine ->
      recordedTimeouts += timeoutMs
      val joined = command.joinToString(" ")
      when {
        joined.endsWith("devices -l") -> {
          nowMs.addAndGet(2_000L)
          onLine("List of devices attached")
          onLine("emulator-5554 device model:test")
          CommandOutcome.Completed(0)
        }
        joined.contains("ps -A") -> {
          nowMs.addAndGet(5_000L)
          onLine("u0_a94 4267 1230 100 100 epoll 0 S dev.marzahn.gloriana.ui.test")
          CommandOutcome.Completed(0)
        }
        joined.contains("dumpsys activity processes") -> {
          emittedAtDumpsysStart.set(emitted.size)
          nowMs.addAndGet(8_000L)
          CommandOutcome.TimedOut
        }
        joined.contains("am force-stop") -> {
          nowMs.addAndGet(1_000L)
          CommandOutcome.Completed(1)
        }
        else -> CommandOutcome.Completed(0)
      }
    }

    val collector = DeviceTestDiagnosticsCollector(
      runner = runner,
      adbExecutable = "/fake/adb",
      preferredSerial = null,
      targetPackages = listOf("dev.marzahn.gloriana.ui.test"),
      clock = clock,
      collectionDeadlineMs = 15_000L,
      stopDeadlineMs = 5_000L,
    )
    collector.collectAndStopTargets(
      taskPath = ":sharedUI:connectedAndroidDeviceTest",
      timeoutSeconds = 600L,
      emit = emitted::add,
    )

    val output = emitted.joinToString("\n")
    assertTrue(emittedAtDumpsysStart.get() >= 5)
    assertEquals(8_000L, recordedTimeouts[2])
    assertTrue(output.contains("--- Device test watchdog: dumpsys activity processes (timed out) ---"))
    assertTrue(output.contains("(skipped: collection deadline reached)"))
    assertTrue(output.contains("force-stop results (dev.marzahn.gloriana.ui.test=exit(1))"))
  }

  @Test
  fun anrSectionDistinguishesEmptyDirectoryFromUnavailableDirectory() {
    val emptyRunner = DeviceCommandRunner { command, _, onLine ->
      if (command.endsWith("devices", "-l")) {
        onLine("emulator-5554 device")
      }
      CommandOutcome.Completed(0)
    }
    val emptyOutput = mutableListOf<String>()
    DeviceTestDiagnosticsCollector(
      runner = emptyRunner,
      adbExecutable = "/fake/adb",
      preferredSerial = null,
      targetPackages = listOf("dev.marzahn.gloriana.ui.test"),
    ).collectAndStopTargets(":sharedUI:connectedAndroidDeviceTest", 600L, emit = emptyOutput::add)
    assertTrue(emptyOutput.joinToString("\n").contains("(empty directory)"))

    val deniedRunner = DeviceCommandRunner { command, _, onLine ->
      val joined = command.joinToString(" ")
      if (joined.endsWith("devices -l")) {
        onLine("emulator-5554 device")
        CommandOutcome.Completed(0)
      } else if (joined.contains("ls -1t /data/anr")) {
        CommandOutcome.Completed(1)
      } else {
        CommandOutcome.Completed(0)
      }
    }
    val deniedOutput = mutableListOf<String>()
    DeviceTestDiagnosticsCollector(
      runner = deniedRunner,
      adbExecutable = "/fake/adb",
      preferredSerial = null,
      targetPackages = listOf("dev.marzahn.gloriana.ui.test"),
    ).collectAndStopTargets(":sharedUI:connectedAndroidDeviceTest", 600L, emit = deniedOutput::add)
    assertTrue(deniedOutput.joinToString("\n").contains("(unavailable: exit 1)"))
  }

  @Test
  fun controllerTriggersDeterministicallyUnderFakeSchedulerAndMarksTaskTriggered() {
    val scheduler = FakeWatchdogScheduler()
    val emitted = mutableListOf<String>()
    val recordedCommands = mutableListOf<List<String>>()
    val runner = DeviceCommandRunner { command, _, onLine ->
      recordedCommands += command
      val joined = command.joinToString(" ")
      when {
        joined.endsWith("devices -l") -> {
          onLine("emulator-5554 device model:test")
          CommandOutcome.Completed(0)
        }
        joined.contains("logcat -d -t ") -> {
          onLine("12-20 12:38:21.417  3766  3783 I TestRunner: started: stalledTest(dev.marzahn.gloriana.ui.StalledTest)")
          CommandOutcome.Completed(0)
        }
        else -> CommandOutcome.Completed(0)
      }
    }

    val controller = DeviceTestWatchdogController(scheduler = scheduler, runner = runner)
    controller.arm(
      taskPath = ":sharedUI:connectedAndroidDeviceTest",
      config = WatchdogTaskConfig(
        timeoutSeconds = 600L,
        adbExecutable = "/fake/adb",
        preferredSerial = null,
        targetPackages = listOf("dev.marzahn.gloriana.ui.test"),
      ),
      emit = emitted::add,
    )

    scheduler.triggerNext()
    val triggered = controller.finishAndConsumeTriggered(":sharedUI:connectedAndroidDeviceTest")

    assertTrue(triggered)
    assertFalse(Thread.currentThread().isInterrupted)
    assertTrue(recordedCommands.any { it.last().contains("logcat -d -t ") })
    val output = emitted.joinToString("\n")
    assertTrue(output.contains("Device test watchdog: :sharedUI:connectedAndroidDeviceTest exceeded 600s"))
    assertTrue(output.contains("TestRunner: started: stalledTest(dev.marzahn.gloriana.ui.StalledTest)"))
    assertTrue(output.contains("force-stop results (dev.marzahn.gloriana.ui.test=ok)"))
  }

  @Test
  fun emptyTargetPackagesFallsBackToDefaultPackagePrefixForDiagnostics() {
    val recordedCommands = mutableListOf<List<String>>()
    val runner = DeviceCommandRunner { command, _, onLine ->
      recordedCommands += command
      val joined = command.joinToString(" ")
      when {
        joined.endsWith("devices -l") -> {
          onLine("emulator-5554 device model:test")
          CommandOutcome.Completed(0)
        }
        joined.contains("ps -A") -> {
          onLine("u0_a94 4267 1230 100 100 epoll 0 S dev.marzahn.gloriana.ui.test")
          onLine("u0_a95 5000 1230 100 100 epoll 0 S com.example.other")
          CommandOutcome.Completed(0)
        }
        joined.contains("dumpsys activity processes") -> {
          onLine("  *APP* UID 10094 ProcessRecord{1234 4267:dev.marzahn.gloriana.ui.test/u0a94}")
          onLine("    curProcState=0")
          onLine("  *APP* UID 10095 ProcessRecord{5678 5000:com.example.other/u0a95}")
          onLine("    curProcState=5")
          CommandOutcome.Completed(0)
        }
        else -> CommandOutcome.Completed(0)
      }
    }

    val emitted = mutableListOf<String>()
    val stopped = DeviceTestDiagnosticsCollector(
      runner = runner,
      adbExecutable = "/fake/adb",
      preferredSerial = null,
      targetPackages = emptyList(),
    ).collectAndStopTargets(
      taskPath = ":sharedUI:connectedAndroidDeviceTest",
      timeoutSeconds = 600L,
      emit = emitted::add,
    )

    val output = emitted.joinToString("\n")
    assertTrue(stopped)
    assertTrue(output.contains("pid=4267 ppid=1230 state=S name=dev.marzahn.gloriana.ui.test"))
    assertTrue(output.contains("process=dev.marzahn.gloriana.ui.test pid=4267"))
    assertFalse(output.contains("com.example.other"))
    assertFalse(recordedCommands.any { it.joinToString(" ").contains("am force-stop") })
  }

  @Test
  fun controllerCompletingDuringCollectionCancelsRemainingWorkAndSkipsForceStop() {
    val scheduler = FakeWatchdogScheduler()
    val recordedCommands = mutableListOf<List<String>>()
    val emitted = mutableListOf<String>()
    lateinit var controller: DeviceTestWatchdogController
    var triggeredDuringPs: Boolean? = null

    val runner = DeviceCommandRunner { command, _, onLine ->
      recordedCommands += command
      val joined = command.joinToString(" ")
      when {
        joined.endsWith("devices -l") -> {
          onLine("emulator-5554 device")
          CommandOutcome.Completed(0)
        }
        joined.contains("ps -A") -> {
          triggeredDuringPs = controller.finishAndConsumeTriggered(":sharedUI:connectedAndroidDeviceTest")
          CommandOutcome.Cancelled
        }
        else -> CommandOutcome.Completed(0)
      }
    }

    controller = DeviceTestWatchdogController(scheduler = scheduler, runner = runner)
    controller.arm(
      taskPath = ":sharedUI:connectedAndroidDeviceTest",
      config = WatchdogTaskConfig(
        timeoutSeconds = 600L,
        adbExecutable = "/fake/adb",
        preferredSerial = null,
        targetPackages = listOf("dev.marzahn.gloriana.ui.test"),
      ),
      emit = emitted::add,
    )

    scheduler.triggerNext()

    assertEquals(false, triggeredDuringPs)
    assertTrue(scheduler.interruptRequested.get())
    assertEquals(2, recordedCommands.size)
    assertFalse(recordedCommands.any { it.joinToString(" ").contains("am force-stop") })
  }

  @Test
  fun processRunnerDestroysSubprocessOnThreadCancellationAndStopsCallbacksBeforeReturn() {
    val started = CountDownLatch(1)
    val returned = AtomicBoolean(false)
    val callbackAfterReturn = AtomicBoolean(false)
    val outcomeRef = AtomicReference<CommandOutcome?>()
    val worker = Thread {
      val outcome = ProcessDeviceCommandRunner.run(
        command = listOf("sh", "-c", "echo READY; while true; do echo TICK; done"),
        timeoutMs = 30_000L,
      ) { line ->
        if (returned.get()) {
          callbackAfterReturn.set(true)
        }
        if (line == "READY") {
          started.countDown()
        }
      }
      returned.set(true)
      outcomeRef.set(outcome)
    }.apply { start() }

    assertTrue(started.await(5, TimeUnit.SECONDS))
    worker.interrupt()
    worker.join(5_000L)

    assertEquals(CommandOutcome.Cancelled, outcomeRef.get())
    assertFalse(callbackAfterReturn.get())
  }

  @Test
  fun deviceTestsPluginReusesConfigurationCacheAndRunsFailureReporter(@TempDir tempDir: File) {
    val projectDir = File(tempDir, "watchdog-fixture").apply { mkdirs() }
    File(projectDir, "settings.gradle.kts").writeText("""rootProject.name = "watchdog-fixture"""")
    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("gloriana.device-tests")
      }

      val resultsDir = layout.buildDirectory.dir("outputs/androidTest-results/connected/androidMain")
      val mode = providers.gradleProperty("fixtureMode").orElse("pass")

      abstract class FixtureDeviceTestTask : DefaultTask() {
        @get:Internal
        abstract val outDir: DirectoryProperty

        @get:Internal
        abstract val runMode: Property<String>

        @TaskAction
        fun runTests() {
          val dir = outDir.get().asFile
          dir.deleteRecursively()
          dir.mkdirs()
          when (runMode.get()) {
            "pass" -> {
              dir.resolve("TEST-ok.xml").writeText(
                "<testsuites><testsuite><testcase name=\"ok\" classname=\"dev.marzahn.gloriana.ui.OkTest\"/></testsuite></testsuites>",
              )
            }
            "fail" -> {
              dir.resolve("TEST-partial.xml").writeText(
                "<testsuites><testsuite><testcase name=\"earlierFail\" classname=\"dev.marzahn.gloriana.ui.FailTest\"><failure>java.lang.AssertionError: boom\n\tat dev.marzahn.gloriana.ui.FailTest.earlierFail(FailTest.kt:12)</failure></testcase></testsuite></testsuites>",
              )
              throw GradleException("FIXTURE_DEVICE_TEST_FAILED")
            }
          }
        }
      }

      tasks.register<FixtureDeviceTestTask>("connectedAndroidDeviceTest") {
        outDir.set(resultsDir)
        runMode.set(mode)
      }
      """.trimIndent(),
    )

    val firstPass = runFixture(projectDir, "pass").build()
    assertEquals(TaskOutcome.SUCCESS, firstPass.task(":connectedAndroidDeviceTest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, firstPass.task(":reportDeviceTestFailures")?.outcome)
    assertFalse(firstPass.output.contains("Device test watchdog:"))

    val secondPass = runFixture(projectDir, "pass").build()
    assertTrue(secondPass.output.contains("Reusing configuration cache."))
    assertEquals(TaskOutcome.SUCCESS, secondPass.task(":reportDeviceTestFailures")?.outcome)

    val failRun = runFixture(projectDir, "fail").buildAndFail()
    assertEquals(TaskOutcome.FAILED, failRun.task(":connectedAndroidDeviceTest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, failRun.task(":reportDeviceTestFailures")?.outcome)
    assertTrue(
      failRun.output.contains(
        "Device test failure: dev.marzahn.gloriana.ui.FailTest#earlierFail (java.lang.AssertionError) at FailTest.kt:12",
      ),
    )
  }

  private fun runFixture(projectDir: File, mode: String): GradleRunner =
    GradleRunner.create()
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withArguments(
        "connectedAndroidDeviceTest",
        "-PfixtureMode=$mode",
        "-P$WATCHDOG_SECONDS_PROPERTY=600",
        "-P$WATCHDOG_ADB_PROPERTY=/fake/adb",
        "--configuration-cache",
      )

  private fun List<String>.endsWith(first: String, second: String): Boolean =
    size >= 2 && this[size - 2] == first && this[size - 1] == second
}
