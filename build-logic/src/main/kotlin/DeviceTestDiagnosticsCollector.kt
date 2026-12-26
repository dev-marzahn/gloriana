internal const val DEFAULT_COLLECTION_DEADLINE_MS = 35_000L
internal const val DEFAULT_STOP_DEADLINE_MS = 10_000L

private const val DEFAULT_COMMAND_TIMEOUT_MS = 10_000L
private const val QUICK_COMMAND_TIMEOUT_MS = 5_000L
private const val LOGCAT_TAIL_SOURCE_LINES = 5_000

private data class ShellSectionSpec(
  val sectionName: String,
  val shellCommand: String,
  val capMs: Long,
  val parser: () -> DiagnosticsLineParser,
)

internal fun interface MonotonicClock {
  fun nowMillis(): Long
}

internal object SystemMonotonicClock : MonotonicClock {
  override fun nowMillis(): Long = System.nanoTime() / 1_000_000L
}

internal class DeviceTestDiagnosticsCollector(
  private val runner: DeviceCommandRunner,
  private val adbExecutable: String,
  private val preferredSerial: String?,
  private val targetPackages: List<String>,
  private val clock: MonotonicClock = SystemMonotonicClock,
  private val collectionDeadlineMs: Long = DEFAULT_COLLECTION_DEADLINE_MS,
  private val stopDeadlineMs: Long = DEFAULT_STOP_DEADLINE_MS,
) {
  fun collectAndStopTargets(
    taskPath: String,
    timeoutSeconds: Long,
    isCancelled: () -> Boolean = { false },
    onBeforeForceStop: () -> Boolean = { true },
    emit: (String) -> Unit,
  ): Boolean {
    emit("Device test watchdog: $taskPath exceeded ${timeoutSeconds}s; collecting diagnostics")
    val diagnosticsDeadline = clock.nowMillis() + collectionDeadlineMs

    val devicesParser = AdbDevicesParser()
    val devicesOutcome = runBounded(
      command = listOf(adbExecutable, "devices", "-l"),
      capMs = QUICK_COMMAND_TIMEOUT_MS,
      deadlineMs = diagnosticsDeadline,
      isCancelled = isCancelled,
      onLine = devicesParser::accept,
    )
    emitSection("adb devices", devicesParser.lines(), devicesOutcome, emit)
    if (isCancelled() || devicesOutcome is CommandOutcome.Cancelled) {
      return false
    }

    val serial = resolveTargetSerial(devicesParser.onlineSerials(), devicesOutcome, emit) ?: return false

    val packagePrefixes = targetPackages
      .map { pkg -> pkg.removeSuffix(".test") }
      .distinct()
      .ifEmpty { listOf("dev.marzahn.gloriana") }

    val sections = listOf(
      ShellSectionSpec(
        sectionName = "device processes",
        shellCommand = "ps -A || ps",
        capMs = QUICK_COMMAND_TIMEOUT_MS,
        parser = { ProcessListParser(packagePrefixes) },
      ),
      ShellSectionSpec(
        sectionName = "dumpsys activity processes",
        shellCommand = "dumpsys activity processes",
        capMs = DEFAULT_COMMAND_TIMEOUT_MS,
        parser = { ActivityProcessesParser(packagePrefixes) },
      ),
      ShellSectionSpec(
        sectionName = "dumpsys activity activities",
        shellCommand = "dumpsys activity activities",
        capMs = DEFAULT_COMMAND_TIMEOUT_MS,
        parser = ::ActivityStateParser,
      ),
      ShellSectionSpec(
        sectionName = "logcat (filtered)",
        shellCommand = "logcat -d -t $LOGCAT_TAIL_SOURCE_LINES -v threadtime",
        capMs = DEFAULT_COMMAND_TIMEOUT_MS,
        parser = ::LogcatTailParser,
      ),
    )
    for (section in sections) {
      collectShellSection(serial, section, diagnosticsDeadline, isCancelled, emit)
    }

    collectAnrSection(serial, diagnosticsDeadline, isCancelled, emit)

    if (isCancelled() || !onBeforeForceStop()) {
      return false
    }

    val stopDeadline = clock.nowMillis() + stopDeadlineMs
    val stopResults = targetPackages.map { pkg ->
      val outcome = runBounded(
        command = listOf(adbExecutable, "-s", serial, "shell", "am force-stop $pkg"),
        capMs = QUICK_COMMAND_TIMEOUT_MS,
        deadlineMs = stopDeadline,
        isCancelled = isCancelled,
        onLine = {},
      )
      "$pkg=${formatCompactOutcome(outcome)}"
    }
    emit("Device test watchdog: force-stop results (${stopResults.joinToString()}); waiting for $taskPath to finish")
    return true
  }

  private fun resolveTargetSerial(
    onlineSerials: List<String>,
    devicesOutcome: CommandOutcome,
    emit: (String) -> Unit,
  ): String? {
    val explicit = preferredSerial?.trim()?.takeIf(String::isNotEmpty)
    if (explicit != null) {
      val listingSucceeded = devicesOutcome == CommandOutcome.Completed(0)
      if (listingSucceeded && explicit !in onlineSerials) {
        emit(
          "Device test watchdog: ANDROID_SERIAL=$explicit is not online (${onlineSerials.joinToString()}); skipping device shell dumps and force-stop",
        )
        return null
      }
      return explicit
    }

    return when (onlineSerials.size) {
      0 -> {
        emit("Device test watchdog: no online device found; skipping device shell dumps and force-stop")
        null
      }
      1 -> onlineSerials.single()
      else -> {
        emit(
          "Device test watchdog: multiple online devices (${onlineSerials.joinToString()}) with ANDROID_SERIAL unset; skipping device shell dumps and force-stop",
        )
        null
      }
    }
  }

  private fun collectShellSection(
    serial: String,
    section: ShellSectionSpec,
    deadlineMs: Long,
    isCancelled: () -> Boolean,
    emit: (String) -> Unit,
  ) {
    if (isCancelled()) {
      return
    }
    if (deadlineMs - clock.nowMillis() <= 0L) {
      emitSection(section.sectionName, listOf("(skipped: collection deadline reached)"), CommandOutcome.TimedOut, emit)
      return
    }
    val parser = section.parser()
    val outcome = runBounded(
      command = listOf(adbExecutable, "-s", serial, "shell", section.shellCommand),
      capMs = section.capMs,
      deadlineMs = deadlineMs,
      isCancelled = isCancelled,
      onLine = parser::accept,
    )
    emitSection(section.sectionName, parser.lines(), outcome, emit)
  }

  private fun collectAnrSection(
    serial: String,
    deadlineMs: Long,
    isCancelled: () -> Boolean,
    emit: (String) -> Unit,
  ) {
    if (isCancelled()) {
      return
    }
    if (deadlineMs - clock.nowMillis() <= 0L) {
      emitSection("anr trace", listOf("(skipped: collection deadline reached)"), CommandOutcome.TimedOut, emit)
      return
    }
    var newestAnr: String? = null
    val listingOutcome = runBounded(
      command = listOf(adbExecutable, "-s", serial, "shell", "ls -1t /data/anr"),
      capMs = QUICK_COMMAND_TIMEOUT_MS,
      deadlineMs = deadlineMs,
      isCancelled = isCancelled,
    ) { rawLine ->
      if (newestAnr == null) {
        val candidate = rawLine.trim()
        if (VALID_ANR_FILENAME.matches(candidate)) {
          newestAnr = candidate
        }
      }
    }

    when (listingOutcome) {
      is CommandOutcome.Completed -> {
        if (listingOutcome.exitCode != 0) {
          emitSection("anr trace", listOf("(unavailable: exit ${listingOutcome.exitCode})"), listingOutcome, emit)
          return
        }
        val fileName = newestAnr
        if (fileName == null) {
          emitSection("anr trace", listOf("(empty directory)"), listingOutcome, emit)
          return
        }
        collectShellSection(
          serial = serial,
          section = ShellSectionSpec(
            sectionName = "anr trace ($fileName)",
            shellCommand = "head -n 400 /data/anr/$fileName",
            capMs = QUICK_COMMAND_TIMEOUT_MS,
            parser = ::AnrTraceParser,
          ),
          deadlineMs = deadlineMs,
          isCancelled = isCancelled,
          emit = emit,
        )
      }
      else -> emitSection("anr trace", emptyList(), listingOutcome, emit)
    }
  }

  private fun runBounded(
    command: List<String>,
    capMs: Long,
    deadlineMs: Long,
    isCancelled: () -> Boolean,
    onLine: (String) -> Unit,
  ): CommandOutcome {
    if (isCancelled()) {
      return CommandOutcome.Cancelled
    }
    val remaining = deadlineMs - clock.nowMillis()
    if (remaining <= 0L) {
      return CommandOutcome.TimedOut
    }
    return runner.run(command, minOf(capMs, remaining), onLine)
  }

  private fun emitSection(
    name: String,
    content: List<String>,
    outcome: CommandOutcome,
    emit: (String) -> Unit,
  ) {
    val suffix = when (outcome) {
      is CommandOutcome.Completed -> if (outcome.exitCode == 0) "" else " (exit ${outcome.exitCode})"
      CommandOutcome.TimedOut -> " (timed out)"
      CommandOutcome.Cancelled -> " (cancelled)"
      is CommandOutcome.StartFailed -> " (start failed: ${outcome.errorType})"
    }
    emit("--- Device test watchdog: $name$suffix ---")
    if (content.isEmpty()) {
      emit("(none)")
    } else {
      for (line in content) {
        emit(line)
      }
    }
  }

  private fun formatCompactOutcome(outcome: CommandOutcome): String = when (outcome) {
    is CommandOutcome.Completed -> if (outcome.exitCode == 0) "ok" else "exit(${outcome.exitCode})"
    CommandOutcome.TimedOut -> "timed-out"
    CommandOutcome.Cancelled -> "cancelled"
    is CommandOutcome.StartFailed -> "start-failed(${outcome.errorType})"
  }

  private companion object {
    val VALID_ANR_FILENAME = Regex("""^[A-Za-z0-9._-]+$""")
  }
}
