import java.io.File

internal object PitestConfig {
  const val TARGETS_ENV = "MUTATION_TARGETS"
  const val TESTS_ENV = "MUTATION_TESTS"
  const val MATRIX_ENV = "MUTATION_MATRIX"
  private const val FILTER_JAR_RESOURCE = "META-INF/gloriana-pitest-filter.path"

  val targetTests: Set<String> = setOf(
    "dev.marzahn.gloriana.*Test",
    "dev.marzahn.gloriana.*Test\$*",
  )

  val avoidCallsTo: Set<String> = setOf(
    "kotlin.jvm.internal",
    "kotlin.ResultKt",
    "kotlin.coroutines",
    "kotlin.io.CloseableKt",
    "kotlin.jdk7.AutoCloseableKt",
    "kotlinx.coroutines",
    "java.util.logging",
    "org.slf4j",
  )

  val excludedMethods: Set<String> = setOf(
    "component*",
    "copy",
    "copy\$default",
    "equals",
    "hashCode",
    "toString",
  )

  val excludedClasses: Set<String> = setOf(
    "*\$WhenMappings",
    "*\$\$serializer",
  )

  val excludedGroups: Set<String> = setOf(
    "jcef-live",
  )

  fun parseTargets(raw: String?): Set<String> =
    raw.orEmpty()
      .split(',')
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .toSet()

  fun resolveTargetTests(raw: String?): Set<String> =
    parseTargets(raw).ifEmpty { targetTests }

  fun isTruthy(raw: String?): Boolean =
    raw?.trim()?.let { it.equals("true", ignoreCase = true) || it == "1" } == true

  fun filterJar(): File {
    val resource = requireNotNull(PitestConfig::class.java.classLoader.getResource(FILTER_JAR_RESOURCE)) {
      "Missing $FILTER_JAR_RESOURCE resource"
    }
    val jarFile = File(resource.readText().trim())
    require(jarFile.isFile) { "Missing PIT filter jar at ${jarFile.absolutePath}" }
    return jarFile
  }
}
