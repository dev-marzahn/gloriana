import org.gradle.api.Action
import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.kotlin.dsl.register
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import org.xml.sax.ErrorHandler
import org.xml.sax.SAXParseException
import java.io.File
import java.nio.file.Files
import java.time.Instant
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

private const val PROJECT_PACKAGE_PREFIX = "dev.marzahn.gloriana."
private const val INVALID_CLASS = "<invalid-class>"
private const val INVALID_METHOD = "<invalid-method>"
private const val UNKNOWN_FAILURE = "UnknownFailure"

private const val QUALIFIED_EXCEPTION_PATTERN =
  """(?:[a-z][a-z0-9_]*\.)+[A-Z][A-Za-z0-9_$]*(?:Exception|Error|Throwable|Failure)"""

private val CLASS_IDENTIFIER = Regex("""^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_$]*)*$""")
private val METHOD_IDENTIFIER = Regex("""^[A-Za-z_][A-Za-z0-9_]*$""")
private val QUALIFIED_EXCEPTION_TYPE = Regex("^$QUALIFIED_EXCEPTION_PATTERN$")
private val EXCEPTION_HEADER = Regex("""^($QUALIFIED_EXCEPTION_PATTERN)(?::$|:\s.*)?$""")
private val CAUSE_OR_SUPPRESSED_HEADER = Regex(
  """^(?:\t*Suppressed: |Caused by: )($QUALIFIED_EXCEPTION_PATTERN)(?::$|:\s.*)?$""",
)
private val STACK_TRACE_FRAME = Regex("""^\tat (?:[A-Za-z0-9_.$]+/)?[A-Za-z0-9_.$<>]+\([^)]*\)$""")
private val STACK_TRACE_MORE = Regex("""^\t\.\.\. [0-9]+ more$""")
private val PROJECT_STACK_FRAME = Regex(
  """^\tat ${Regex.escape(PROJECT_PACKAGE_PREFIX)}[A-Za-z0-9_.$<>]+\(([A-Za-z0-9_]+\.(?:kt|java)):([0-9]+)\)$""",
)

private object SilentXmlErrorHandler : ErrorHandler {
  override fun warning(exception: SAXParseException) = Unit

  override fun error(exception: SAXParseException) {
    throw exception
  }

  override fun fatalError(exception: SAXParseException) {
    throw exception
  }
}

internal data class SanitizedDeviceTestFailure(
  val className: String,
  val methodName: String,
  val exceptionType: String,
  val location: String?,
) {
  fun format(): String = buildString {
    append("Device test failure: ")
    append(className)
    append('#')
    append(methodName)
    append(" (")
    append(exceptionType)
    append(')')
    if (location != null) {
      append(" at ")
      append(location)
    }
  }
}

internal data class DeviceTestReportSummary(
  val failures: List<SanitizedDeviceTestFailure>,
  val unreadableReportErrors: List<String>,
)

internal object DeviceTestFailureReportParser {
  fun parseDirectory(
    resultsDir: File,
    modifiedAtOrAfter: Instant,
  ): DeviceTestReportSummary {
    if (!resultsDir.isDirectory) {
      return DeviceTestReportSummary(emptyList(), emptyList())
    }
    val reportFiles = resultsDir.listFiles { file ->
      file.isFile && file.name.startsWith("TEST-") && file.name.endsWith(".xml")
    }
      ?.filter { isFreshReport(it, modifiedAtOrAfter) }
      ?.sortedBy { it.name }
      .orEmpty()

    val failures = mutableListOf<SanitizedDeviceTestFailure>()
    val unreadableErrors = mutableListOf<String>()
    for (reportFile in reportFiles) {
      try {
        failures += parseReportFile(reportFile)
      } catch (e: Exception) {
        unreadableErrors += e::class.java.simpleName.ifEmpty { UNKNOWN_FAILURE }
      }
    }
    return DeviceTestReportSummary(failures, unreadableErrors)
  }

  private fun isFreshReport(file: File, modifiedAtOrAfter: Instant): Boolean =
    !Files.getLastModifiedTime(file.toPath()).toInstant().isBefore(modifiedAtOrAfter)

  private fun parseReportFile(file: File): List<SanitizedDeviceTestFailure> {
    val factory = DocumentBuilderFactory.newInstance().apply {
      setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
      setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
      isXIncludeAware = false
      isExpandEntityReferences = false
    }
    val builder = factory.newDocumentBuilder().apply {
      setErrorHandler(SilentXmlErrorHandler)
    }
    val document = builder.parse(file)
    val testCases = document.getElementsByTagName("testcase")
    val failures = mutableListOf<SanitizedDeviceTestFailure>()
    for (element in testCases.elements()) {
      val failureNode = firstFailureElement(element) ?: continue
      failures += SanitizedDeviceTestFailure(
        className = sanitizeClassName(element.getAttribute("classname")),
        methodName = sanitizeMethodName(element.getAttribute("name")),
        exceptionType = extractExceptionType(failureNode),
        location = extractFirstProjectLocation(failureNode.textContent.orEmpty()),
      )
    }
    return failures
  }

  private fun firstFailureElement(testCase: Element): Element? =
    testCase.getElementsByTagName("failure").elements().firstOrNull()
      ?: testCase.getElementsByTagName("error").elements().firstOrNull()

  private fun sanitizeClassName(raw: String?): String {
    val candidate = raw?.trim().orEmpty()
    return if (CLASS_IDENTIFIER.matches(candidate)) candidate else INVALID_CLASS
  }

  private fun sanitizeMethodName(raw: String?): String {
    val stripped = raw?.trim().orEmpty()
      .substringBefore('[')
      .substringBefore('(')
      .trim()
    return if (METHOD_IDENTIFIER.matches(stripped)) stripped else INVALID_METHOD
  }

  private fun extractExceptionType(failureElement: Element): String {
    val typeAttr = failureElement.getAttribute("type").trim()
    if (typeAttr.isNotEmpty()) {
      return if (QUALIFIED_EXCEPTION_TYPE.matches(typeAttr)) typeAttr else UNKNOWN_FAILURE
    }
    val firstLine = trimmedNonBlankLines(failureElement.textContent.orEmpty()).firstOrNull()?.trim().orEmpty()
    return EXCEPTION_HEADER.matchEntire(firstLine)?.groupValues?.get(1) ?: UNKNOWN_FAILURE
  }

  private fun extractFirstProjectLocation(trace: String): String? {
    val lines = trimmedNonBlankLines(trace)
    val header = lines.firstOrNull()?.trim().orEmpty()
    if (!EXCEPTION_HEADER.matches(header)) {
      return null
    }
    return splitTraceSections(lines.drop(1))
      .asSequence()
      .flatMap { section -> trailingTraceFrames(section).asSequence() }
      .mapNotNull { PROJECT_STACK_FRAME.matchEntire(it) }
      .map { match -> "${match.groupValues[1]}:${match.groupValues[2]}" }
      .firstOrNull()
  }

  private fun trimmedNonBlankLines(text: String): List<String> =
    text.lineSequence()
      .map { it.trimEnd() }
      .toList()
      .dropWhile { it.isBlank() }
      .dropLastWhile { it.isBlank() }

  private fun splitTraceSections(lines: List<String>): List<List<String>> {
    val sections = mutableListOf(mutableListOf<String>())
    for (line in lines) {
      if (CAUSE_OR_SUPPRESSED_HEADER.matches(line)) {
        sections += mutableListOf<String>()
      } else {
        sections.last() += line
      }
    }
    return sections
  }

  private fun trailingTraceFrames(sectionLines: List<String>): List<String> =
    sectionLines
      .dropLastWhile { it.isBlank() }
      .takeLastWhile { STACK_TRACE_FRAME.matches(it) || STACK_TRACE_MORE.matches(it) }

  private fun NodeList.elements(): Sequence<Element> =
    (0 until length).asSequence().mapNotNull { item(it) as? Element }
}

internal class RecordDeviceTestRunStartAction(
  private val markerFile: Provider<RegularFile>,
) : Action<Task> {
  override fun execute(task: Task) {
    val file = markerFile.get().asFile
    file.parentFile.mkdirs()
    file.writeText(System.nanoTime().toString())
  }
}

@UntrackedTask(because = "Logs sanitized failure summaries from device test XML reports")
abstract class ReportDeviceTestFailuresTask : DefaultTask() {
  @get:Internal
  abstract val resultsDir: DirectoryProperty

  @get:Internal
  abstract val runStartMarker: RegularFileProperty

  @TaskAction
  fun report() {
    val runStartedAt = runCatching { consumeRunStartMarker() }
      .getOrElse { error ->
        logUnreadable(error)
        return
      } ?: return

    val summary = runCatching {
      DeviceTestFailureReportParser.parseDirectory(
        resultsDir = resultsDir.get().asFile,
        modifiedAtOrAfter = runStartedAt,
      )
    }.getOrElse { error ->
      logUnreadable(error)
      return
    }

    for (failure in summary.failures) {
      logger.lifecycle(failure.format())
    }
    for (errorType in summary.unreadableReportErrors) {
      logger.lifecycle("Device test report unreadable ($errorType)")
    }
  }

  private fun consumeRunStartMarker(): Instant? {
    val marker = runStartMarker.get().asFile
    if (!marker.isFile) {
      return null
    }
    return try {
      Files.getLastModifiedTime(marker.toPath()).toInstant()
    } finally {
      runCatching { marker.delete() }
    }
  }

  private fun logUnreadable(error: Throwable) {
    val errorType = error::class.java.simpleName.ifEmpty { UNKNOWN_FAILURE }
    logger.lifecycle("Device test report unreadable ($errorType)")
  }
}

internal fun Project.configureDeviceTestFailureReport(
  taskName: String,
  resultsDir: Provider<Directory>,
) {
  val runMarkerFile = layout.buildDirectory.file("tmp/reportDeviceTestFailures/run-start.marker")
  val reportDeviceTestFailures = tasks.register<ReportDeviceTestFailuresTask>("reportDeviceTestFailures") {
    this.resultsDir.set(resultsDir)
    runStartMarker.set(runMarkerFile)
  }
  tasks.matching { it.name == taskName }.configureEach {
    doFirst(RecordDeviceTestRunStartAction(runMarkerFile))
    finalizedBy(reportDeviceTestFailures)
  }
}
