private const val MAX_LOGCAT_LINES = 200
private const val MAX_PROCESS_DUMP_LINES = 120
private const val MAX_ACTIVITY_DUMP_LINES = 80
private const val MAX_PS_LINES = 40
private const val MAX_ANR_LINES = 150

private const val QUALIFIED_EXCEPTION_PATTERN =
  """(?:[a-z][a-z0-9_]*\.)+[A-Z][A-Za-z0-9_$]*(?:Exception|Error|Throwable|Failure)"""

private val ADB_DEVICE_LINE = Regex(
  """^([A-Za-z0-9.:_-]+)\s+(device|offline|unauthorized|recovery|sideload|bootloader|authorizing)(?:\s+(.*))?$""",
)
private val ADB_MODEL_TOKEN = Regex("""\bmodel:([A-Za-z0-9._-]+)""")

private val SAFE_PROCESS_NAME = Regex("""^[A-Za-z0-9._:/-]+$""")
private val SAFE_PID = Regex("""^\d+$""")
private val SAFE_PS_STATE = Regex("""^[RSDZTtWXI]$""")
private val PS_DIAGNOSTIC_NAMES = setOf(
  "app_process",
  "app_process32",
  "app_process64",
  "dex2oat",
  "installd",
  "instrument",
)

private val PROCESS_RECORD_HEADER = Regex(
  """ProcessRecord\{[0-9a-fA-F]+\s+(\d+):([A-Za-z0-9._:]+)/[A-Za-z0-9_]+\}""",
)
private val INSTRUMENTATION_ENTRY = Regex(
  """Instrumentation #(\d+):.*?([A-Za-z0-9._]+/[A-Za-z0-9._$]+)""",
)
private val INSTRUMENTATION_TARGETS = Regex("""mTargetProcesses=\[([A-Za-z0-9._,\s]+)]""")
private val INSTRUMENTATION_FINISHED = Regex("""\bmFinished=(true|false)\b""")
private val ACTIVE_INSTRUMENTATION_REF = Regex(
  """instr=ActiveInstrumentation\{[0-9a-fA-F]+\s+\{([A-Za-z0-9._]+/[A-Za-z0-9._$]+)\}\s+(\d+)\s+procs\}""",
)
private val PROC_STATE_FIELD = Regex("""\b(curProcState|repProcState)=(-?\d+)\b""")
private val PROC_BOOL_FIELD = Regex("""\b(notResponding|crashing|killed|killedByAm)=(true|false)\b""")

private val DISPLAY_HEADER = Regex("""^Display #(\d+)\b""")
private val ACTIVITY_RECORD_LINE = Regex(
  """^(Run #\d+|mResumedActivity|mFocusedActivity|mLastPausedActivity|topResumedActivity):\s+ActivityRecord\{[0-9a-fA-F]+\s+u\d+\s+([A-Za-z0-9._]+/[A-Za-z0-9._$]+)\s+(t\d+)\b""",
)
private val ACTIVITY_STATE_FIELD = Regex("""\bstate=([A-Z_]+)\b""")

private val LOGCAT_THREADTIME_LINE = Regex(
  """^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d{3})\s+(\d+)\s+(\d+)\s+([VDIWEFA])\s+([^:\s][^:]*?)\s*:\s*(.*)$""",
)
private val TEST_RUNNER_RUN_STARTED = Regex("""^run started:\s+(\d+)\s+tests$""")
private val TEST_RUNNER_RUN_FINISHED = Regex(
  """^run finished:\s+(\d+)\s+tests,\s+(\d+)\s+failed,\s+(\d+)\s+ignored$""",
)
private val TEST_RUNNER_CASE = Regex(
  """^(started|finished|passed|ignored|failed):\s+([A-Za-z0-9_$<>]+)\(([A-Za-z0-9_.$]+)\)$""",
)
private val EXCEPTION_HEADER = Regex("""^($QUALIFIED_EXCEPTION_PATTERN)(?::$|:\s.*)?$""")
private val CAUSED_BY_HEADER = Regex("""^Caused by:\s+($QUALIFIED_EXCEPTION_PATTERN)(?::$|:\s.*)?$""")
private val STACK_FRAME = Regex(
  """^at\s+([A-Za-z0-9_.$<>]+)\(([A-Za-z0-9_.]+\.(?:kt|java):\d+|Native Method|Unknown Source)\)$""",
)
private val AM_START_PROC = Regex(
  """^Start proc (\d+):([A-Za-z0-9._:]+)/[A-Za-z0-9_]+ for ([A-Za-z0-9_-]+)\s+([A-Za-z0-9._/$]+)""",
)
private val AM_ANR = Regex("""^ANR in ([A-Za-z0-9._]+)""")
private val AM_DIED = Regex("""^Process ([A-Za-z0-9._:]+) \(pid (\d+)\) has died""")
private val AM_FORCE_STOP = Regex("""^Force stopping ([A-Za-z0-9._]+)""")
private val AM_KILLING = Regex("""^Killing (\d+):([A-Za-z0-9._:]+)/""")
private val AM_DISPLAYED = Regex("""^Displayed ([A-Za-z0-9._/$]+):\s+\+([0-9a-z]+)""")
private val AM_START_ACTIVITY = Regex("""^START u(\d+)\b.*\bcmp=([A-Za-z0-9._/$]+)""")
private val FATAL_EXCEPTION = Regex("""^FATAL EXCEPTION:\s+([A-Za-z0-9_.-]+)""")
private val FATAL_PROCESS = Regex("""^Process:\s+([A-Za-z0-9._:]+),\s+PID:\s+(\d+)""")
private val FATAL_SIGNAL = Regex("""^Fatal signal (\d+) \(([A-Z0-9_]+)\)""")
private val INPUT_ANR = Regex("""^Application is not responding:\s+([A-Za-z0-9._/$]+)""")
private val CHOREOGRAPHER_SKIPPED = Regex("""^Skipped (\d+) frames!""")
private val WEBVIEW_LOADING = Regex("""^Loading ([A-Za-z0-9._]+) version ([A-Za-z0-9._-]+)""")
private val DEXOPT_PACKAGE = Regex("""^Running dexopt on ([A-Za-z0-9._]+)""")
private val BLOCKING_GC = Regex("""^Waiting for a blocking GC ([A-Za-z0-9_]+)""")
private val WROTE_STACK_TRACES = Regex("""^Wrote stack traces to '([A-Za-z0-9._/-]+)'""")

private val ANR_PID_HEADER = Regex("""^----- pid (\d+) at (\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}) -----$""")
private val ANR_CMD_LINE = Regex("""^Cmd line:\s+([A-Za-z0-9._:/-]+)$""")
private val ANR_THREADS_HEADER = Regex("""^DALVIK THREADS \((\d+)\):$""")
private val ANR_THREAD_LINE = Regex("""^"([A-Za-z0-9_ .:#/-]{1,64})"\s+.*\btid=(\d+)\s+([A-Za-z]+)$""")
private val ANR_STATE_LINE = Regex("""^\|\s+state=([A-Za-z?]+)\b""")
private val ANR_NATIVE_FRAME = Regex(
  """^native:\s+#(\d+)\s+pc\s+([0-9a-fA-F]+)\s+([A-Za-z0-9._/+-]+)(?:\s+\(([A-Za-z0-9_.$+~<>:]+)\))?""",
)
private val ANR_LOCK_LINE = Regex(
  """^-\s+(waiting to lock|locked|waiting on)\s+<0x([0-9a-fA-F]+)>\s+\(a ([A-Za-z0-9_.$]+)\)""",
)

private val RUNNER_TAGS = setOf(
  "AndroidJUnitRunner",
  "MonitoringInstr",
  "AndroidTestOrchestrator",
  "InstrumentationResultPrinter",
  "TestEventClient",
)

private val ACTIVITY_MANAGER_TAGS = setOf("ActivityManager", "ActivityTaskManager")
private val CRASH_TAGS = setOf("AndroidRuntime", "DEBUG", "libc", "tombstoned")
private val RUNTIME_SYSTEM_TAGS = setOf(
  "InputDispatcher",
  "WindowManager",
  "Choreographer",
  "art",
  "dalvikvm",
  "WebViewFactory",
  "PackageManager",
  "OpenGLRenderer",
  "EGL_emulation",
  "SurfaceFlinger",
  "chromium",
)

internal interface DiagnosticsLineParser {
  fun accept(rawLine: String)
  fun lines(): List<String>
}

internal data class AdbDeviceEntry(
  val serial: String,
  val state: String,
  val model: String?,
) {
  fun format(): String = if (model != null) "$serial $state model=$model" else "$serial $state"
}

internal class AdbDevicesParser : DiagnosticsLineParser {
  private val entries = mutableListOf<AdbDeviceEntry>()

  override fun accept(rawLine: String) {
    val trimmed = rawLine.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("List of devices") || trimmed.startsWith("*")) {
      return
    }
    val match = ADB_DEVICE_LINE.matchEntire(trimmed) ?: return
    val serial = match.groupValues[1]
    val state = match.groupValues[2]
    val rest = match.groupValues[3]
    val model = ADB_MODEL_TOKEN.find(rest)?.groupValues?.get(1)
    entries += AdbDeviceEntry(serial = serial, state = state, model = model)
  }

  fun onlineSerials(): List<String> = entries.filter { it.state == "device" }.map { it.serial }

  override fun lines(): List<String> = entries.map(AdbDeviceEntry::format)
}

internal class ProcessListParser(
  private val packagePrefixes: List<String>,
  private val maxLines: Int = MAX_PS_LINES,
) : DiagnosticsLineParser {
  private val entries = mutableListOf<String>()

  override fun accept(rawLine: String) {
    if (entries.size >= maxLines) {
      return
    }
    val tokens = rawLine.trim().split(Regex("\\s+"))
    if (tokens.size < 4) {
      return
    }
    val pid = tokens[1]
    val ppid = tokens[2]
    if (!SAFE_PID.matches(pid) || !SAFE_PID.matches(ppid)) {
      return
    }
    val name = tokens.last()
    if (!SAFE_PROCESS_NAME.matches(name)) {
      return
    }
    val matchesTarget = packagePrefixes.any { prefix -> name.contains(prefix) } ||
      PS_DIAGNOSTIC_NAMES.any { diagnostic -> name == diagnostic || name.endsWith("/$diagnostic") }
    if (!matchesTarget) {
      return
    }
    val state = tokens.drop(3).dropLast(1).firstOrNull { SAFE_PS_STATE.matches(it) } ?: "?"
    entries += "pid=$pid ppid=$ppid state=$state name=$name"
  }

  override fun lines(): List<String> = entries.toList()
}

internal class ActivityProcessesParser(
  private val packagePrefixes: List<String>,
  private val maxLines: Int = MAX_PROCESS_DUMP_LINES,
) : DiagnosticsLineParser {
  private enum class Section {
    NONE,
    INSTRUMENTATION,
    MATCHING_PROCESS,
  }

  private val entries = mutableListOf<String>()
  private var section = Section.NONE

  override fun accept(rawLine: String) {
    if (entries.size >= maxLines) {
      return
    }
    val trimmed = rawLine.trim()
    if (trimmed.isEmpty()) {
      if (section == Section.INSTRUMENTATION) {
        section = Section.NONE
      }
      return
    }
    if (trimmed.startsWith("Active Instrumentation:")) {
      section = Section.INSTRUMENTATION
      entries += "Active Instrumentation:"
      return
    }
    if (trimmed.startsWith("*APP*") || trimmed.startsWith("*PERS*")) {
      val header = PROCESS_RECORD_HEADER.find(trimmed)
      if (header != null && packagePrefixes.any { prefix -> header.groupValues[2].contains(prefix) }) {
        section = Section.MATCHING_PROCESS
        entries += "process=${header.groupValues[2]} pid=${header.groupValues[1]}"
      } else {
        section = Section.NONE
      }
      return
    }

    when (section) {
      Section.INSTRUMENTATION -> parseInstrumentationLine(rawLine, trimmed)
      Section.MATCHING_PROCESS -> parseProcessFieldLine(trimmed)
      Section.NONE -> Unit
    }
  }

  override fun lines(): List<String> = entries.toList()

  private fun parseInstrumentationLine(rawLine: String, trimmed: String) {
    if (!rawLine.startsWith("  ") && !rawLine.startsWith("\t")) {
      section = Section.NONE
      return
    }
    INSTRUMENTATION_ENTRY.find(trimmed)?.let { match ->
      entries += "  Instrumentation #${match.groupValues[1]}: ${match.groupValues[2]}"
      return
    }
    INSTRUMENTATION_TARGETS.find(trimmed)?.let { match ->
      val targets = match.groupValues[1].split(',').map(String::trim).filter(String::isNotEmpty)
      if (targets.isNotEmpty()) {
        entries += "  targets=[${targets.joinToString()}]"
      }
      return
    }
    INSTRUMENTATION_FINISHED.find(trimmed)?.let { match ->
      entries += "  mFinished=${match.groupValues[1]}"
    }
  }

  private fun parseProcessFieldLine(trimmed: String) {
    ACTIVE_INSTRUMENTATION_REF.find(trimmed)?.let { match ->
      entries += "  instr=${match.groupValues[1]} procs=${match.groupValues[2]}"
      return
    }
    val fields = mutableListOf<String>()
    for (match in PROC_STATE_FIELD.findAll(trimmed)) {
      fields += "${match.groupValues[1]}=${match.groupValues[2]}"
    }
    for (match in PROC_BOOL_FIELD.findAll(trimmed)) {
      fields += "${match.groupValues[1]}=${match.groupValues[2]}"
    }
    if (fields.isNotEmpty()) {
      entries += "  ${fields.joinToString(" ")}"
    }
  }
}

internal class ActivityStateParser(
  private val maxLines: Int = MAX_ACTIVITY_DUMP_LINES,
) : DiagnosticsLineParser {
  private val entries = mutableListOf<String>()

  override fun accept(rawLine: String) {
    if (entries.size >= maxLines) {
      return
    }
    val trimmed = rawLine.trim()
    DISPLAY_HEADER.find(trimmed)?.let { match ->
      entries += "Display #${match.groupValues[1]}"
      return
    }
    ACTIVITY_RECORD_LINE.find(trimmed)?.let { match ->
      entries += "${match.groupValues[1]}: ${match.groupValues[2]} ${match.groupValues[3]}"
      return
    }
    if (trimmed.startsWith("state=")) {
      ACTIVITY_STATE_FIELD.find(trimmed)?.let { match ->
        entries += "  state=${match.groupValues[1]}"
      }
    }
  }

  override fun lines(): List<String> = entries.toList()
}

internal class LogcatTailParser(
  private val maxLines: Int = MAX_LOGCAT_LINES,
) : DiagnosticsLineParser {
  private val ring = ArrayDeque<String>(maxLines.coerceAtLeast(1))

  override fun accept(rawLine: String) {
    if (maxLines <= 0) {
      return
    }
    val formatted = parseLogcatLine(rawLine) ?: return
    if (ring.size == maxLines) {
      ring.removeFirst()
    }
    ring.addLast(formatted)
  }

  override fun lines(): List<String> = ring.toList()

  private fun parseLogcatLine(rawLine: String): String? {
    val match = LOGCAT_THREADTIME_LINE.matchEntire(rawLine.trimEnd()) ?: return null
    val timestamp = match.groupValues[1]
    val pid = match.groupValues[2]
    val tid = match.groupValues[3]
    val level = match.groupValues[4]
    val tag = match.groupValues[5].trim()
    val message = match.groupValues[6].trim()

    val parsedMessage = when {
      tag == "TestRunner" -> parseTestRunnerMessage(message)
      tag in RUNNER_TAGS -> parseRunnerLifecycleMessage(message)
      tag in ACTIVITY_MANAGER_TAGS -> parseActivityManagerMessage(message)
      tag in CRASH_TAGS -> parseCrashMessage(message)
      tag in RUNTIME_SYSTEM_TAGS || tag.startsWith("cr_") || tag.startsWith("PackageManager.") ->
        parseRuntimeSystemMessage(message)
      else -> null
    } ?: return null

    return "$timestamp $pid $tid $level $tag: $parsedMessage"
  }

  private fun parseTestRunnerMessage(message: String): String? {
    TEST_RUNNER_RUN_STARTED.matchEntire(message)?.let { return "run started: ${it.groupValues[1]} tests" }
    TEST_RUNNER_RUN_FINISHED.matchEntire(message)?.let {
      return "run finished: ${it.groupValues[1]} tests, ${it.groupValues[2]} failed, ${it.groupValues[3]} ignored"
    }
    TEST_RUNNER_CASE.matchEntire(message)?.let {
      return "${it.groupValues[1]}: ${it.groupValues[2]}(${it.groupValues[3]})"
    }
    return parseExceptionOrFrame(message)
  }

  private fun parseRunnerLifecycleMessage(message: String): String? = when {
    message == "onStart is called." -> "onStart is called."
    message.startsWith("onCreate") -> "onCreate"
    message.startsWith("Waiting for debugger") -> "Waiting for debugger"
    message.startsWith("Finishing instrumentation") -> "Finishing instrumentation"
    message.startsWith("Calling finish") -> "Calling finish"
    message.contains("timeout", ignoreCase = true) || message.contains("timed out", ignoreCase = true) -> "timeout"
    else -> parseExceptionOrFrame(message)
  }

  private fun parseActivityManagerMessage(message: String): String? {
    AM_START_PROC.find(message)?.let {
      return "Start proc ${it.groupValues[1]}:${it.groupValues[2]} for ${it.groupValues[3]} ${it.groupValues[4]}"
    }
    AM_ANR.find(message)?.let { return "ANR in ${it.groupValues[1]}" }
    AM_DIED.find(message)?.let { return "Process ${it.groupValues[1]} (pid ${it.groupValues[2]}) has died" }
    AM_FORCE_STOP.find(message)?.let { return "Force stopping ${it.groupValues[1]}" }
    AM_KILLING.find(message)?.let { return "Killing ${it.groupValues[1]}:${it.groupValues[2]}" }
    AM_DISPLAYED.find(message)?.let { return "Displayed ${it.groupValues[1]}: +${it.groupValues[2]}" }
    AM_START_ACTIVITY.find(message)?.let { return "START u${it.groupValues[1]} cmp=${it.groupValues[2]}" }
    return null
  }

  private fun parseCrashMessage(message: String): String? {
    FATAL_EXCEPTION.find(message)?.let { return "FATAL EXCEPTION: ${it.groupValues[1]}" }
    FATAL_PROCESS.find(message)?.let { return "Process: ${it.groupValues[1]}, PID: ${it.groupValues[2]}" }
    FATAL_SIGNAL.find(message)?.let { return "Fatal signal ${it.groupValues[1]} (${it.groupValues[2]})" }
    return parseExceptionOrFrame(message)
  }

  private fun parseRuntimeSystemMessage(message: String): String? {
    INPUT_ANR.find(message)?.let { return "ANR: ${it.groupValues[1]}" }
    CHOREOGRAPHER_SKIPPED.find(message)?.let { return "Skipped ${it.groupValues[1]} frames" }
    WEBVIEW_LOADING.find(message)?.let { return "Loading ${it.groupValues[1]} version ${it.groupValues[2]}" }
    DEXOPT_PACKAGE.find(message)?.let { return "Running dexopt on ${it.groupValues[1]}" }
    BLOCKING_GC.find(message)?.let { return "Waiting for a blocking GC ${it.groupValues[1]}" }
    WROTE_STACK_TRACES.find(message)?.let { return "Wrote stack traces to ${it.groupValues[1]}" }
    FATAL_SIGNAL.find(message)?.let { return "Fatal signal ${it.groupValues[1]} (${it.groupValues[2]})" }
    return null
  }

  private fun parseExceptionOrFrame(message: String): String? {
    EXCEPTION_HEADER.matchEntire(message)?.let { return it.groupValues[1] }
    CAUSED_BY_HEADER.matchEntire(message)?.let { return "Caused by: ${it.groupValues[1]}" }
    STACK_FRAME.matchEntire(message)?.let { return "at ${it.groupValues[1]}(${it.groupValues[2]})" }
    return null
  }
}

internal class AnrTraceParser(
  private val maxLines: Int = MAX_ANR_LINES,
) : DiagnosticsLineParser {
  private val entries = mutableListOf<String>()

  override fun accept(rawLine: String) {
    if (entries.size >= maxLines) {
      return
    }
    val trimmed = rawLine.trim()
    val parsed = parseLine(trimmed) ?: return
    entries += parsed
  }

  override fun lines(): List<String> = entries.toList()

  private fun parseLine(trimmed: String): String? {
    ANR_PID_HEADER.matchEntire(trimmed)?.let { return "----- pid ${it.groupValues[1]} at ${it.groupValues[2]} -----" }
    ANR_CMD_LINE.matchEntire(trimmed)?.let { return "Cmd line: ${it.groupValues[1]}" }
    ANR_THREADS_HEADER.matchEntire(trimmed)?.let { return "DALVIK THREADS (${it.groupValues[1]}):" }
    ANR_THREAD_LINE.matchEntire(trimmed)?.let {
      return "\"${it.groupValues[1]}\" tid=${it.groupValues[2]} ${it.groupValues[3]}"
    }
    ANR_STATE_LINE.find(trimmed)?.let { return "  | state=${it.groupValues[1]}" }
    STACK_FRAME.matchEntire(trimmed)?.let { return "  at ${it.groupValues[1]}(${it.groupValues[2]})" }
    ANR_NATIVE_FRAME.find(trimmed)?.let {
      val symbol = it.groupValues[4].takeIf(String::isNotEmpty)?.let { name -> " ($name)" }.orEmpty()
      return "  native: #${it.groupValues[1]} pc ${it.groupValues[2]} ${it.groupValues[3]}$symbol"
    }
    ANR_LOCK_LINE.find(trimmed)?.let {
      return "  - ${it.groupValues[1]} <0x${it.groupValues[2]}> (a ${it.groupValues[3]})"
    }
    return null
  }
}
