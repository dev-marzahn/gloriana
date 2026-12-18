import org.gradle.api.Project
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.register

internal object TestTiers {
  const val HEAVY_TAG = "heavy"
  const val JCEF_LIVE_TAG = "jcef-live"
  const val FAST_TEST_TASK = "fastTest"
  const val HEAVY_TEST_TASK = "heavyTest"
  const val FAST_CHECK_TASK = "fastCheck"
}

internal enum class TestTier(
  val taskName: String,
  val description: String,
  val includedTags: Set<String>,
  val excludedTags: Set<String>,
) {
  FAST(
    taskName = TestTiers.FAST_TEST_TASK,
    description = "Runs the fast-tier JVM tests (excludes heavy and live-browser tests).",
    includedTags = emptySet(),
    excludedTags = setOf(TestTiers.HEAVY_TAG, TestTiers.JCEF_LIVE_TAG),
  ),
  HEAVY(
    taskName = TestTiers.HEAVY_TEST_TASK,
    description = "Runs the heavy-tier JVM tests.",
    includedTags = setOf(TestTiers.HEAVY_TAG),
    excludedTags = setOf(TestTiers.JCEF_LIVE_TAG),
  ),
}

internal fun Project.registerTieredTests(
  sourceClassesDirs: Any,
  sourceClasspath: Any,
  extraFastCheckDeps: List<Any> = emptyList(),
) {
  val fastTest = registerTierTest(TestTier.FAST, sourceClassesDirs, sourceClasspath)
  registerTierTest(TestTier.HEAVY, sourceClassesDirs, sourceClasspath)
  registerFastCheckTask(fastTest, extraFastCheckDeps)
}

internal fun Project.registerTierTest(
  tier: TestTier,
  sourceClassesDirs: Any,
  sourceClasspath: Any,
): TaskProvider<Test> =
  tasks.register<Test>(tier.taskName) {
    group = "verification"
    description = tier.description
    testClassesDirs = files(sourceClassesDirs)
    classpath = files(sourceClasspath)
    useJUnitPlatform {
      if (tier.includedTags.isNotEmpty()) includeTags(*tier.includedTags.toTypedArray())
      if (tier.excludedTags.isNotEmpty()) excludeTags(*tier.excludedTags.toTypedArray())
    }
    filter {
      isFailOnNoMatchingTests = false
    }
  }

internal fun Project.registerFastCheckTask(
  fastTest: TaskProvider<*>,
  extraDeps: List<Any> = emptyList(),
) = tasks.register(TestTiers.FAST_CHECK_TASK) {
  group = "verification"
  description = "Compiles every target and runs lint, detekt and fast-tier tests."
  dependsOn(fastTest)
  dependsOn(extraDeps)
}
